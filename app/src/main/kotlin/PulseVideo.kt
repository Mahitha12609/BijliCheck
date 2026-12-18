package bijlicheck.vision.pulse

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

private const val GRID = 36

/** Part of the frame's shorter side to search. The guide marks cover about half of this. */
private const val SEARCHED = 0.45
private const val WAIT_US = 10_000L
private const val STALLED_NS = 5_000_000_000L

/** Decodes [video] on the phone. [onProgress] gets 0 to 1 from a background thread. Throws if it cannot be read. */
suspend fun readBrightness(video: File, onProgress: (Float) -> Unit = {}): Brightness =
    withContext(Dispatchers.Default) {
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
                    frames += image.use(::cells)
                    times += info.presentationTimeUs
                    if (length > 0) onProgress((info.presentationTimeUs.toFloat() / length).coerceIn(0f, 1f))
                }
                decoder.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            Brightness(GRID, times.toLongArray(), frames)
        } finally {
            codec?.release()
            extractor.release()
        }
    }

/** Averages the middle of the frame into cells. Redness is added because most meter lights are red. */
private fun cells(image: Image): ByteArray {
    val crop: Rect = image.cropRect
    val size = (minOf(crop.width(), crop.height()) * SEARCHED / GRID).toInt().coerceAtLeast(2) / 2 * 2
    val left = (crop.centerX() - size * GRID / 2) / 2 * 2
    val top = (crop.centerY() - size * GRID / 2) / 2 * 2
    val light = sums(image.planes[0], left, top, size)
    val red = sums(image.planes[2], left / 2, top / 2, size / 2)
    return ByteArray(GRID * GRID) {
        val redness = red[it] / (size * size / 4) - 128
        (light[it] / (size * size) + redness.coerceAtLeast(0)).coerceAtMost(255).toByte()
    }
}

private fun sums(plane: Image.Plane, left: Int, top: Int, size: Int): IntArray {
    val sums = IntArray(GRID * GRID)
    val step = plane.pixelStride
    val row = ByteArray((size * GRID - 1) * step + 1)
    val buffer = plane.buffer.duplicate()
    for (y in 0 until size * GRID) {
        buffer.position((top + y) * plane.rowStride + left * step)
        buffer.get(row)
        val line = y / size * GRID
        for (x in 0 until size * GRID) sums[line + x / size] += row[x * step].toInt() and 255
    }
    return sums
}
