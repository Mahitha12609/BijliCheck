package bijlicheck.vision.camera

import androidx.camera.video.VideoRecordEvent.Finalize
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class Mode(val prefix: String, val extension: String) {
    PHOTO("meter", "jpg"),
    LED("led", "mp4")
}

/** New captures wait in [pending] until the user reviews them. Kept ones move to [saved]. */
class CaptureStore(private val pending: File, private val saved: File) {

    /** The file name carries the UTC capture time and doubles as the evidence ID. */
    fun newFile(mode: Mode, at: Instant = Instant.now()): File {
        Files.createDirectories(pending.toPath())
        return File(pending, "${mode.prefix}-${STAMP.format(at)}.${mode.extension}")
    }

    /** Never overwrites an existing capture. Throws IOException if the move fails. */
    fun keep(file: File): File {
        Files.createDirectories(saved.toPath())
        return Files.move(file.toPath(), File(saved, file.name).toPath()).toFile()
    }

    private companion object {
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
