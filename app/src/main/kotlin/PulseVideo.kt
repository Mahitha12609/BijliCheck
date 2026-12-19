package bijlicheck.vision.pulse

import android.graphics.ImageFormat
import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** [cells] to a side cover the [searched] part of the frame's shorter side. */
private class Grid(val cells: Int, val searched: Double, val redSearched: Double)

/** The guide marks cover about half of this. */
private val MIDDLE = Grid(36, 0.45, 0.5)

/** Gallery films had no marks to aim with. The cells are as small, so the light stands out just as well. */
private val WIDE = Grid(72, 0.9, 0.96)
private const val RED_CELLS = 36
private const val WAIT_US = 10_000L
private const val STALLED_NS = 5_000_000_000L

/**
 * Decodes [video] on the phone. [wide] searches nearly the whole width, not just the middle.
 * [onProgress] gets 0 to 1 from a background thread. Throws if it cannot be read.
 */
suspend fun readBrightness(video: File, wide: Boolean = false, onProgress: (Float) -> Unit = {}): Brightness =
    withContext(Dispatchers.Default) {
        val grid = if (wide) WIDE else MIDDLE
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(video.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")
            } ?: throw IOException("No video track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatYUV420Flexible)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val times = mutableListOf<Long>()
            val frames = mutableListOf<ByteArray>()
            val reds = mutableListOf<ByteArray>()
            var columns = 0
            val info = MediaCodec.BufferInfo()
            var allSent = false
            var lastOutput = System.nanoTime()
            while (true) {
                ensureActive()
                if (!allSent) {
                    val input = decoder.dequeueInputBuffer(0)
                    if (input >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(input)!!, 0)
                        allSent = size < 0
                        if (allSent) {
                            decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            decoder.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val output = decoder.dequeueOutputBuffer(info, WAIT_US)
                if (output < 0) {
                    if (System.nanoTime() - lastOutput > STALLED_NS) throw IOException("Decoder stalled")
                    continue
                }
                lastOutput = System.nanoTime()
                if (info.size > 0) {
                    val image = decoder.getOutputImage(output) ?: throw IOException("Unsupported video format")
                    image.use {
                        frames += cells(it, grid)
                        val (across, red) = redness(it, grid)
                        columns = across
                        reds += red
                    }
                    times += info.presentationTimeUs
                    if (length > 0) onProgress((info.presentationTimeUs.toFloat() / length).coerceIn(0f, 1f))
                }
                decoder.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            val red = if (reds.isEmpty()) null else Redness(columns, reds[0].size / columns, reds)
            Brightness(grid.cells, times.toLongArray(), frames, red)
        } finally {
            codec?.release()
            extractor.release()
        }
    }

/** Averages the middle of the frame into cells. Redness is added because most meter lights are red. */
private fun cells(image: Image, grid: Grid): ByteArray {
    // Some HDR films come out with two bytes to a value, which would be read as noise.
    if (image.format != ImageFormat.YUV_420_888) throw IOException("Unsupported picture format ${image.format}")
    val crop: Rect = image.cropRect
    val side = grid.cells
    val shorter = minOf(crop.width(), crop.height())
    val size = (shorter * grid.searched / side).toInt().coerceAtLeast(2) / 2 * 2
    if (size * side > shorter) throw IOException("Video too small")
    val left = (crop.centerX() - size * side / 2) / 2 * 2
    val top = (crop.centerY() - size * side / 2) / 2 * 2
    val light = sums(image.planes[0], left, top, size, side)
    val red = sums(image.planes[2], left / 2, top / 2, size / 2, side)
    return ByteArray(side * side) {
        val redness = red[it] / (size * size / 4) - 128
        (light[it] / (size * size) + redness.coerceAtLeast(0)).coerceAtMost(255).toByte()
    }
}

/** The number of columns, and the redness of every cell. Covers the same part of the height as of the width. */
private fun redness(image: Image, grid: Grid): Pair<Int, ByteArray> {
    val plane = image.planes[2]
    val crop = image.cropRect
    // The colour planes have half the size of the picture.
    val width = (crop.width() / 2 * grid.redSearched).toInt()
    val height = (crop.height() / 2 * grid.redSearched).toInt()
    val size = (minOf(width, height) / RED_CELLS).coerceAtLeast(2)
    val columns = width / size
    val rows = height / size
    val left = crop.centerX() / 2 - columns * size / 2
    val top = crop.centerY() / 2 - rows * size / 2
    val step = plane.pixelStride
    val line = ByteArray((columns * size - 1) * step + 1)
    val sums = IntArray(columns * rows)
    val buffer = plane.buffer.duplicate()
    for (y in 0 until rows * size) {
        buffer.position((top + y) * plane.rowStride + left * step)
        buffer.get(line)
        val row = y / size * columns
        for (x in 0 until columns * size) sums[row + x / size] += line[x * step].toInt() and 255
    }
    return columns to ByteArray(sums.size) { (sums[it] / (size * size)).toByte() }
}

private fun sums(plane: Image.Plane, left: Int, top: Int, size: Int, side: Int): IntArray {
    val sums = IntArray(side * side)
    val step = plane.pixelStride
    val row = ByteArray((size * side - 1) * step + 1)
    val buffer = plane.buffer.duplicate()
    for (y in 0 until size * side) {
        buffer.position((top + y) * plane.rowStride + left * step)
        buffer.get(row)
        val line = y / size * side
        for (x in 0 until size * side) sums[line + x / size] += row[x * step].toInt() and 255
    }
    return sums
}
