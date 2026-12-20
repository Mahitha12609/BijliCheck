package bijlicheck.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bijlicheck.billing.xray.Language
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.bill.readBillPage
import bijlicheck.vision.text.readBillText
import bijlicheck.vision.camera.CaptureStore
import bijlicheck.vision.camera.Mode
import bijlicheck.vision.camera.bringIn
import bijlicheck.vision.camera.picture
import bijlicheck.vision.meter.MeterDetails
import bijlicheck.vision.meter.MeterLabel
import bijlicheck.vision.meter.Subject
import bijlicheck.vision.meter.recogniseMeter
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.pulse.countPulses
import bijlicheck.vision.pulse.readBrightness
import bijlicheck.vision.records.Proof
import bijlicheck.vision.records.draft
import bijlicheck.vision.text.openPhoto
import bijlicheck.vision.text.readText
import bijlicheck.vision.truth.ApplianceLabel
import bijlicheck.vision.truth.Take
import bijlicheck.vision.truth.TestEntry
import bijlicheck.vision.truth.Verdict
import bijlicheck.vision.truth.judge
import bijlicheck.vision.truth.readApplianceLabel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
            runBlocking { recogniseMeter(file) }
        )
    }

    private fun photo(file: File, width: Int, height: Int, draw: (Canvas, Paint) -> Unit) {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture).apply { drawColor(Color.rgb(225, 222, 210)) }
        draw(canvas, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    @Test
    fun readsTheKwhDisplay() {
        val lit = listOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")
        for ((value, unit, expected) in listOf(
            Triple("004827.3", "kWh", "4827.3"), Triple("12345.6", "kWh", "12345.6"), Triple("90817", "kWh", "90817"),
            Triple("00231.4", "V", null)
        )) for (slant in listOf(0f, -0.1f)) temporary("display.jpg") { file ->
            photo(file, 3000, 2200) { canvas, paint ->
                paint.textSize = 80f
                canvas.drawText("GENUS", 200f, 200f, paint)
                canvas.drawText("3200 imp/kWh   Cl 1.0   IS 16444", 200f, 1700f, paint)
                canvas.drawText("Sr. No. 12345678", 200f, 1900f, paint)
                paint.color = Color.rgb(165, 178, 140)
                canvas.drawRect(400f, 450f, 2700f, 1250f, paint)
                paint.color = Color.rgb(35, 42, 35)
                paint.textSize = 110f
                canvas.drawText(unit, 2430f, 1000f, paint)
                canvas.translate(520f, 600f)
                canvas.skew(slant, 0f)
                var x = 0f
                val (w, h, t, g) = listOf(180f, 400f, 36f, 10f)
                fun bar(x0: Float, y0: Float, x1: Float, y1: Float) = canvas.drawRect(x + x0, y0, x + x1, y1, paint)
                for (character in value) {
                    if (character == '.') {
                        bar(-46f, h - t, -12f, h)
                        x += 20f
                        continue
                    }
                    for (segment in lit[character.digitToInt()]) when (segment) {
                        'a' -> bar(g, 0f, w - g, t)
                        'd' -> bar(g, h - t, w - g, h)
                        'g' -> bar(g, (h - t) / 2, w - g, (h + t) / 2)
                        'f' -> bar(0f, g, t, h / 2 - g)
                        'b' -> bar(w - t, g, w, h / 2 - g)
                        'e' -> bar(0f, h / 2 + g, t, h - g)
                        'c' -> bar(w - t, h / 2 + g, w, h - g)
                    }
                    x += w + 60f
                }
            }
            val began = System.nanoTime()
            val label = runBlocking { recogniseMeter(file) }
            Log.i("BijliCheck", "$value $unit $slant read as ${label.details.kwh} in ${(System.nanoTime() - began) / 1_000_000} ms")
            assertEquals("$value $unit", expected?.toBigDecimal(), label.details.kwh)
            assertEquals("12345678", label.details.serial)
        }
    }

    /** The whole test: a quiet minute, an appliance label, and a minute of blinks from a meter counting 1300 W. */
    @Test
    fun testsAMeter() = temporary("quiet.mp4") { quiet ->
        temporary("label.jpg") { label ->
            temporary("load.mp4") { load ->
                film(quiet, seconds = 52) { false }
                val spacing = 3_600_000 / (3200 * 1300.0)
                film(load, seconds = 25) { t -> (t - 0.3).let { it > 0 && it % spacing < 0.05 } }
                photo(label, 2000, 1200) { canvas, paint ->
                    paint.textSize = 70f
                    canvas.drawText("ELECTRIC KETTLE  Model EK-12", 150f, 300f, paint)
                    canvas.drawText("230V~  50Hz  1000W", 150f, 480f, paint)
                }
                val (off, on, read) = runBlocking {
                    Triple(
                        countPulses(readBrightness(quiet)), countPulses(readBrightness(load)),
                        readApplianceLabel(readText(openPhoto(label)).text)
                    )
                }
                Log.i("BijliCheck", "$off $on $read")
                assertEquals(ApplianceLabel(1000..1000, 230..230), read)
                val result = judge(
                    TestEntry(null, "3200", true, Take("", off), "1000", "230", "230", load = Take("", on))
                )!!
                Log.i("BijliCheck", "$result")
                assertEquals(1300.0, result.metered.toDouble(), 13.0)
                assertEquals(Verdict.HIGH, result.verdict)
            }
        }
    }

    /** A busy photo is the worst case for PNG. The letter must still open and lay out on the phone. */
    @Test
    fun putsAPhotoInALetter() = temporary("busy.jpg") { file ->
        val random = java.util.Random(1)
        photo(file, 3000, 4000) { canvas, paint ->
            repeat(60_000) {
                paint.color = random.nextInt() or (255 shl 24)
                val x = random.nextInt(3000).toFloat()
                val y = random.nextInt(4000).toFloat()
                canvas.drawRect(x, y, x + 20, y + 20, paint)
            }
        }
        val began = System.nanoTime()
        val png = runBlocking { picture(file) }!!
        Log.i("BijliCheck", "${png.size} byte picture in ${(System.nanoTime() - began) / 1_000_000} ms")
        assertTrue(png.size <= 2_000_000)
        val html = draft(
            "ग्राहक सेवा", "मेरे बिजली बिल की जाँच करें", "1. ₹986.00", "", "", Language.HINDI, listOf(Proof("a.jpg", "फ़ोटो")), mapOf("a.jpg" to png)
        ).approve().html
        val loaded = CountDownLatch(1)
        var height = 0
        lateinit var page: WebView // Held until the end, or Android may clean it up before it has loaded.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            page = WebView(context).apply {
                layout(0, 0, 1000, 1500)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        // The view is not on screen, so its own postDelayed would never run.
                        Handler(Looper.getMainLooper()).postDelayed({ height = view.contentHeight; loaded.countDown() }, 1500)
                    }
                }
                loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        }
        assertTrue(loaded.await(20, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { page.destroy() }
        Log.i("BijliCheck", "letter is $height high")
        assertTrue(height > 400)
    }

    private fun bring(file: File, mode: Mode) = temporaryStore { store -> runBlocking { bringIn(context, Uri.fromFile(file), mode, store) } }

    private fun <T> temporaryStore(test: (CaptureStore) -> T): T {
        val folder = File(context.cacheDir, "gallery-test")
        try {
            return test(CaptureStore(File(folder, "pending"), File(folder, "saved")))
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Filmed without guide marks, so the light is far to one side. */
    @Test
    fun countsAGalleryFilm() = temporary("chosen.mp4") { file ->
        val starts = generateSequence(0.4) { it + 0.9 }.takeWhile { it < 19.8 }.toList()
        film(file, seconds = 20, right = 270, down = 240) { t -> starts.any { t >= it && t < it + 0.05 } }
        temporaryStore { store ->
            val shot = runBlocking { bringIn(context, Uri.fromFile(file), Mode.LED, store) }
            assertTrue(file.exists() && shot.gallery)
            assertEquals(file.length(), File(shot.path).length())
            Log.i("BijliCheck", "film made ${shot.at}")
            assertTrue(Duration.between(shot.at!!, Instant.now()).abs() < Duration.ofMinutes(5))
            val began = System.nanoTime()
            val count = countPulses(runBlocking { readBrightness(File(shot.path), wide = true) })
            Log.i("BijliCheck", "gallery $count in ${(System.nanoTime() - began) / 1_000_000} ms")
            assertEquals(starts.size, count.pulses)
            assertEquals(Timing.STEADY, count.timing)
            assertEquals(0.9, count.secondsPerPulse!!, 0.009)
            assertEquals(Timing.NONE, countPulses(runBlocking { readBrightness(File(shot.path)) }).timing)
        }
    }

    @Test
    fun datesAGalleryPhoto() = temporary("chosen.jpg") { file ->
        photo(file, 800, 600) { _, _ -> }
        val plain = bring(file, Mode.PHOTO)
        assertTrue(plain.gallery && plain.at == null)
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:11:05 10:00:00")
            saveAttributes()
        }
        assertEquals(Instant.parse("2026-11-05T04:30:00Z"), bring(file, Mode.PHOTO).at)
    }

    @Test
    fun refusesGalleryFilesItCannotRead() = temporary("chosen.bin") { file ->
        file.writeText("neither")
        for (mode in listOf(Mode.PHOTO, Mode.LED)) temporaryStore { store ->
            assertThrows(IOException::class.java) { runBlocking { bringIn(context, Uri.fromFile(file), mode, store) } }
            // Nothing half copied is left behind.
            assertTrue(File(context.cacheDir, "gallery-test").walk().none { it.isFile })
        }
    }

    @Test
    fun longReceiptPreservesTheOriginalAndReadsAcrossStrips() = temporary("thermal.jpg") { file ->
        photo(file, 860, 6200) { canvas, paint ->
            paint.textSize = 38f
            canvas.drawText("TGSPDCL", 80f, 100f, paint)
            canvas.drawText("Contracted Load 2.00 kW", 40f, 900f, paint)
            canvas.drawText("Date    Sts    Rdg(KWH)", 260f, 2610f, paint)
            canvas.drawText("Present   03/02/26  01   4185", 40f, 2700f, paint)
            canvas.drawText("Previous  03/01/26  01   4130", 40f, 2770f, paint)
            canvas.drawText("Units: 55   Days: 31", 40f, 2840f, paint)
            canvas.drawText("Total Due 240.00", 40f, 6120f, paint)
        }
        temporaryStore { store ->
            val shot = runBlocking { bringIn(context, Uri.fromFile(file), Mode.BILL, store) }
            val copied = File(shot.path)
            val parsed = runBlocking { readBillPage(readBillText(copied)) }
            assertTrue(file.readBytes().contentEquals(copied.readBytes()))
            assertEquals(Utility.TGSPDCL, parsed.utility)
            assertEquals("4185", parsed.values[BillField.CLOSING])
            assertEquals("4130", parsed.values[BillField.OPENING])
            assertEquals("240.00", parsed.values[BillField.PAYABLE])
        }
    }

    @Test
    fun readsABill() = temporary("bill.jpg") { file ->
        photo(file, 2200, 2600) { canvas, paint ->
            paint.textSize = 46f
            listOf(
                listOf("MAHAVITARAN" to 120f, "Maharashtra State Electricity Distribution Co. Ltd." to 600f),
                listOf("Consumer No: 170012345678" to 120f, "Bill Date: 03-10-2026" to 1300f),
                listOf("Meter No: 07612345678" to 120f, "Due Date: 20-10-2026" to 1300f),
                listOf("Sanctioned Load: 2 kW" to 120f, "Reading Status: Normal" to 1300f),
                listOf("Previous Reading Date: 01-09-2026" to 120f, "Current Reading Date: 01-10-2026" to 1200f),
                listOf("Current Reading" to 120f, "Previous Reading" to 700f, "MF" to 1300f, "Units Consumed" to 1600f),
                listOf("1150" to 200f, "1000" to 800f, "1.00" to 1290f, "150" to 1700f),
                listOf("Fixed Charges" to 120f, "130.00" to 1800f),
                listOf("Energy Charges" to 120f, "936.00" to 1800f),
                listOf("Wheeling Charges" to 120f, "150 @ 1.60" to 900f, "240.00" to 1800f),
                listOf("Electricity Duty 16%" to 120f, "208.96" to 1800f),
                listOf("Arrears" to 120f, "0.00" to 1840f),
                listOf("Amount Payable" to 120f, "Rs. 1,510.00" to 1680f)
            ).forEachIndexed { row, parts ->
                for ((text, x) in parts) canvas.drawText(text, x, 200f + row * 150, paint)
            }
        }
        val page = runBlocking { readBillPage(readText(openPhoto(file))) }
        Log.i("BijliCheck", page.toString())
        assertEquals(Utility.MSEDCL, page.utility)
        assertEquals(true, page.actualReading)
        assertEquals(
            mapOf(
                BillField.METER to "07612345678", BillField.LOAD to "2", BillField.FROM to "01-09-2026",
                BillField.TO to "01-10-2026", BillField.CLOSING to "1150", BillField.OPENING to "1000",
                BillField.MULTIPLIER to "1.00", BillField.UNITS to "150", BillField.FIXED to "130.00",
                BillField.ENERGY to "936.00", BillField.WHEELING to "240.00", BillField.TAXES to "208.96",
                BillField.ARREARS to "0.00", BillField.PAYABLE to "1510.00"
            ),
            page.values
        )
    }

    /** Records 720p at 60 fps with a small red light, [right] and [down] from the centre, that follows [lit]. */
    private fun film(file: File, seconds: Int, right: Int = 40, down: Int = -30, lit: (Double) -> Boolean) {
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
                            paint(plane.buffer, plane.rowStride, plane.pixelStride, index, on, right, down)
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

    private fun paint(buffer: ByteBuffer, rowStride: Int, step: Int, plane: Int, on: Boolean, right: Int, down: Int) {
        val scale = if (plane == 0) 1 else 2
        val (dark, light) = listOf(70 to 190, 128 to 100, 128 to 200)[plane]
        // Whole rows are safe even when the two colour planes share memory, as both are 128 here.
        val row = ByteArray((WIDTH / scale - 1) * step + 1) { dark.toByte() }
        for (y in 0 until HEIGHT / scale) {
            buffer.position(y * rowStride)
            buffer.put(row)
        }
        if (!on) return
        val centreX = (WIDTH / 2 + right) / scale
        val centreY = (HEIGHT / 2 + down) / scale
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
