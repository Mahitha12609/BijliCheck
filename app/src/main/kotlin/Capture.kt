package bijlicheck.vision.camera

import androidx.camera.video.VideoRecordEvent.Finalize
import bijlicheck.vision.bill.OwnReading
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties

enum class Mode(val prefix: String, val extension: String) {
    PHOTO("meter", "jpg"),
    BILL("bill", "jpg"),
    APPLIANCE("appliance", "jpg"),
    LED("led", "mp4")
}

/** A meter as the user confirmed it from its photo. */
data class SavedMeter(val serial: String?, val impPerKwh: Int)

/** New captures wait in [pending] until the user reviews them. Kept ones move to [saved]. */
class CaptureStore(private val pending: File, private val saved: File) {

    /** The file name carries the UTC capture time and doubles as the evidence ID. */
    fun newFile(mode: Mode, at: Instant = Instant.now()): File {
        Files.createDirectories(pending.toPath())
        return File(pending, "${mode.prefix}-${STAMP.format(at)}.${mode.extension}")
    }

    /**
     * Never overwrites an existing capture. Throws IOException if saving fails, leaving the pending file.
     * [record] is stored beside the capture under the same name.
     */
    fun keep(file: File, record: Properties? = null): File {
        Files.createDirectories(saved.toPath())
        val target = File(saved, file.name)
        if (target.exists()) throw FileAlreadyExistsException(target.path)
        val notes = File(saved, "${file.nameWithoutExtension}.properties")
        try {
            record?.let { notes.bufferedWriter().use { out -> it.store(out, null) } }
            return Files.move(file.toPath(), target.toPath()).toFile()
        } catch (e: IOException) {
            notes.delete()
            throw e
        }
    }

    /**
     * Keeps the films and photo of one test with a single record. If saving fails part way, calling this again
     * carries on with the files that are still waiting.
     */
    fun keepTest(files: List<File>, record: Properties, at: Instant = Instant.now()) {
        Files.createDirectories(saved.toPath())
        for (file in files) {
            val target = File(saved, file.name)
            if (file.exists() || !target.exists()) Files.move(file.toPath(), target.toPath())
        }
        // Written last, so a record never names a file that is missing.
        val notes = File(saved, "test-${STAMP.format(at)}.properties")
        try {
            notes.bufferedWriter().use { record.store(it, null) }
        } catch (e: IOException) {
            notes.delete()
            throw e
        }
    }

    /** The meter the user photographed last, if they confirmed its pulse rate. */
    fun lastMeter(): SavedMeter? = meterRecords().sortedByDescending { it.name }.firstNotNullOfOrNull { file ->
        try {
            val record = load(file)
            record.getProperty("confirmed.impPerKwh")?.toIntOrNull()?.let { SavedMeter(record.getProperty("confirmed.serial"), it) }
        } catch (_: IOException) {
            null
        }
    }

    private fun meterRecords() = saved.listFiles().orEmpty()
        .filter { it.name.startsWith("${Mode.PHOTO.prefix}-") && it.extension == "properties" }

    private fun load(file: File) = Properties().apply { file.bufferedReader().use { load(it) } }

    /** Readings the user confirmed on saved meter photos, dated by when each photo was taken. */
    fun readings(): List<OwnReading> = meterRecords()
        .mapNotNull { file ->
            try {
                val record = load(file)
                val taken = LocalDateTime.parse(file.nameWithoutExtension.substringAfter('-'), STAMP).atZone(ZoneOffset.UTC)
                OwnReading(
                    record.getProperty("confirmed.serial") ?: return@mapNotNull null,
                    taken.withZoneSameInstant(INDIA).toLocalDate(),
                    record.getProperty("confirmed.kwh")?.toBigDecimalOrNull() ?: return@mapNotNull null
                )
            } catch (_: IOException) {
                null
            } catch (_: DateTimeException) {
                null
            }
        }

    private companion object {
        val INDIA: ZoneId = ZoneId.of("Asia/Kolkata")
        val STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'").withZone(ZoneOffset.UTC)
    }
}

/**
 * Fastest supported range, then the one with the highest floor. A high floor stops the camera
 * from slowing down in a dark meter box, which could miss short LED pulses.
 */
fun ledFrameRate(supported: Iterable<IntRange>): IntRange? =
    supported.maxWithOrNull(compareBy({ it.last }, { it.first }))

/** CameraX reports reaching our own time limit as an error, but that video is complete. */
fun isComplete(finalizeError: Int): Boolean =
    finalizeError == Finalize.ERROR_NONE || finalizeError == Finalize.ERROR_DURATION_LIMIT_REACHED
