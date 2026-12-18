package bijlicheck.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bijlicheck.vision.meter.MeterDetails
import bijlicheck.vision.meter.MeterLabel
import bijlicheck.vision.meter.Subject
import bijlicheck.vision.meter.recogniseMeter
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.pulse.countPulses
import bijlicheck.vision.pulse.readBrightness
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Runs the phone's own video codecs and text model on made-up material with known answers. */
@RunWith(AndroidJUnit4::class)
class VisionOnPhoneTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun temporary(name: String, test: (File) -> Unit) {
        val file = File(context.cacheDir, name)
        try {
            test(file)
        } finally {
            file.delete()
        }
    }

    @Test
    fun countsBlinksInARecordedVideo() = temporary("blinks.mp4") { file ->
        val starts = generateSequence(0.4) { it + 0.9 }.takeWhile { it < 19.8 }.toList()
        film(file, seconds = 20) { t -> starts.any { t >= it && t < it + 0.05 } }
        val began = System.nanoTime()
        val count = countPulses(runBlocking { readBrightness(file) })
        Log.i("BijliCheck", "$count in ${(System.nanoTime() - began) / 1_000_000} ms")
        assertEquals(starts.size, count.pulses)
        assertEquals(Timing.STEADY, count.timing)
        assertEquals(0.9, count.secondsPerPulse!!, 0.009)
    }

    @Test
    fun findsNoBlinksInAStillVideo() = temporary("still.mp4") { file ->
        film(file, seconds = 5) { false }
        assertEquals(Timing.NONE, countPulses(runBlocking { readBrightness(file) }).timing)
    }

    @Test
    fun reportsAnUnreadableVideo() = temporary("broken.mp4") { file ->
        file.writeText("not a video")
        assertThrows(IOException::class.java) { runBlocking { readBrightness(file) } }
    }

    @Test
    fun readsAPrintedLabel() = temporary("label.jpg") { file ->
        val lines = listOf(
            "GENUS", "AC STATIC WATTHOUR METER", "1 Phase 2 Wire  240V  50Hz  5-30A",
            "3200 imp/kWh   Cl 1.0   IS 16444", "Sr. No. 12345678"
        )
        val picture = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture).apply { drawColor(Color.rgb(225, 222, 210)) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f }
        lines.forEachIndexed { index, line -> canvas.drawText(line, 120f, 250f + index * 150, paint) }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        assertEquals(
            MeterLabel(Subject.METER, MeterDetails("12345678", 3200, 1, "Genus")),
            runBlocking { recogniseMeter(context, file) }
        )
    }

    /** Records 720p at 60 fps with a small red light, slightly off centre, that follows [lit]. */
    private fun film(file: File, seconds: Int, lit: (Double) -> Boolean) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var frame = 0
        val frames = seconds * FPS
        while (true) {
            if (frame <= frames) {
                val input = encoder.dequeueInputBuffer(0)
                if (input >= 0) {
                    val time = frame * 1_000_000L / FPS
                    if (frame == frames) {
                        encoder.queueInputBuffer(input, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        val on = lit(frame.toDouble() / FPS)
                        val image = encoder.getInputImage(input)!!
                        image.planes.forEachIndexed { index, plane ->
                            paint(plane.buffer, plane.rowStride, plane.pixelStride, index, on)
                        }
                        encoder.queueInputBuffer(input, 0, WIDTH * HEIGHT * 3 / 2, time, 0)
                    }
                    frame++
                }
            }
            val output = encoder.dequeueOutputBuffer(info, 5_000)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(encoder.outputFormat)
                muxer.start()
            }
            if (output < 0) continue
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                muxer.writeSampleData(track, encoder.getOutputBuffer(output)!!, info)
            }
            encoder.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        encoder.release()
        muxer.stop()
        muxer.release()
    }

    private fun paint(buffer: ByteBuffer, rowStride: Int, step: Int, plane: Int, on: Boolean) {
        val scale = if (plane == 0) 1 else 2
        val (dark, light) = listOf(70 to 190, 128 to 100, 128 to 200)[plane]
        // Whole rows are safe even when the two colour planes share memory, as both are 128 here.
        val row = ByteArray((WIDTH / scale - 1) * step + 1) { dark.toByte() }
        for (y in 0 until HEIGHT / scale) {
            buffer.position(y * rowStride)
            buffer.put(row)
        }
        if (!on) return
        val centreX = (WIDTH / 2 + 40) / scale
        val centreY = (HEIGHT / 2 - 30) / scale
        val radius = 10 / scale
        for (y in -radius..radius) for (x in -radius..radius) {
            if (x * x + y * y <= radius * radius) {
                buffer.put((centreY + y) * rowStride + (centreX + x) * step, light.toByte())
            }
        }
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val FPS = 60
    }
}
