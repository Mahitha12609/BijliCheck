package bijlicheck.vision.camera

import android.content.Context
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import bijlicheck.app.R
import bijlicheck.vision.bill.parseDate
import bijlicheck.vision.records.INDIA
import bijlicheck.vision.records.indiaDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.Serializable
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException

/** A capture waiting to be reviewed. [at] is null if a gallery file does not say when it was made. */
data class Shot(val path: String, val gallery: Boolean = false, val at: Instant? = null) : Serializable

private const val LONGEST_FILM_SECONDS = 125
private val EARLIEST: LocalDate = LocalDate.of(2015, 1, 1)
private val PHOTO_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
private val FILM_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

private class Refused(@StringRes val reason: Int) : IOException()

/** Phones with a wrong clock and edited files can carry impossible dates. Those count as not known. */
private fun Instant.ifPossible(now: Instant) =
    takeIf { it <= now.plus(Duration.ofMinutes(10)) && it.indiaDate() >= EARLIEST }

/** [taken] is in the phone's local time, which is taken as India's unless the photo names its [offset]. */
fun photoTime(taken: String?, offset: String?, now: Instant): Instant? = try {
    val zone = offset?.trim()?.takeIf { it.isNotEmpty() }?.let(ZoneId::of) ?: INDIA
    taken?.let { LocalDateTime.parse(it.trim(), PHOTO_TIME).atZone(zone).toInstant().ifPossible(now) }
} catch (_: DateTimeException) {
    null
}

/** Films carry UTC time, such as 20261219T045110.000Z. */
fun filmTime(made: String?, now: Instant): Instant? = try {
    made?.let { LocalDateTime.parse(it.substringBefore('.').removeSuffix("Z"), FILM_TIME).toInstant(ZoneOffset.UTC).ifPossible(now) }
} catch (_: DateTimeException) {
    null
}

/** A day the user typed, if it can be right. */
fun pastDay(typed: String, now: Instant): LocalDate? =
    parseDate(typed.trim())?.takeIf { it in EARLIEST..now.indiaDate() }

/** Only the day is known, so the time of day is the present one. It also keeps two files of one day apart. */
fun onDay(day: LocalDate, now: Instant): Instant = day.atTime(now.atZone(INDIA).toLocalTime()).atZone(INDIA).toInstant()

/** Slow motion and time-lapse stretch or squeeze the time between blinks. [filmedFps] is the camera's own speed. */
fun wrongSpeed(filmedFps: Float, frames: Int, seconds: Double): Boolean {
    val shown = frames / seconds
    return filmedFps >= 100 && filmedFps > 1.5 * shown || filmedFps > 0 && filmedFps < 15 && shown > 1.5 * filmedFps
}

internal fun copyGallery(input: java.io.InputStream, out: java.io.OutputStream,
                         limit: Long = 200L * 1024 * 1024, checkActive: () -> Unit = {}) {
    val buffer = ByteArray(1 shl 16)
    var remaining = limit
    while (true) {
        checkActive()
        val size = input.read(buffer)
        if (size < 0) return
        if (size > remaining) throw Refused(R.string.gallery_too_large)
        out.write(buffer, 0, size)
        remaining -= size
    }
}

/** Copies a gallery file in for review. The original stays where it is. */
suspend fun bringIn(context: Context, from: Uri, mode: Mode, store: CaptureStore): Shot = withContext(Dispatchers.IO) {
    val film = mode == Mode.LED
    val now = Instant.now()
    // Checked before copying, as a long film can fill the phone.
    val filmed = if (film) filmDetails(context, from) else null
    val file = store.newFile(mode, now)
    try {
        val input = context.contentResolver.openInputStream(from) ?: throw IOException("Gallery gave no file")
        input.use {
            file.outputStream().use { out ->
                copyGallery(input, out) { ensureActive() }
            }
        }
        val at = if (filmed != null) {
            if (filmed.fps >= 100 || filmed.fps > 0 && filmed.fps < 15) {
                if (wrongSpeed(filmed.fps, frames(file), filmed.seconds)) throw Refused(R.string.film_speed)
            }
            filmTime(filmed.made, now)
        } else {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, size)
            if (size.outWidth <= 0) throw Refused(R.string.gallery_unreadable)
            val details = ExifInterface(file.path)
            photoTime(details.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), details.getAttribute("OffsetTimeOriginal"), now)
        }
        Shot(file.path, true, at)
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}

private class FilmDetails(val seconds: Double, val made: String?, val fps: Float)

private fun filmDetails(context: Context, film: Uri): FilmDetails {
    val reader = MediaMetadataRetriever()
    try {
        try {
            reader.setDataSource(context, film)
        } catch (_: RuntimeException) {
            throw Refused(R.string.gallery_unreadable)
        }
        val length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        if (length == null || length <= 0) throw Refused(R.string.gallery_unreadable)
        if (length > LONGEST_FILM_SECONDS * 1000L) throw Refused(R.string.film_long)
        return FilmDetails(
            length / 1000.0, reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE),
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 0f
        )
    } finally {
        reader.release()
    }
}

private fun frames(film: File): Int {
    val reader = MediaExtractor()
    try {
        reader.setDataSource(film.path)
        val track = (0 until reader.trackCount).firstOrNull {
            reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")
        } ?: throw Refused(R.string.gallery_unreadable)
        reader.selectTrack(track)
        var frames = 0
        while (reader.sampleTime >= 0) {
            frames++
            reader.advance()
        }
        return frames
    } finally {
        reader.release()
    }
}

internal class Gallery(val busy: Boolean, val open: () -> Unit)

/** Opens Android's own picker, which hands over only the file the user taps. No storage permission is needed. */
@Composable
internal fun rememberGallery(mode: Mode, store: CaptureStore, onChosen: (Shot) -> Unit, onError: (Int) -> Unit): Gallery {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { chosen ->
        if (chosen == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                onChosen(bringIn(context, chosen, mode, store))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Refused) {
                onError(e.reason)
            } catch (_: Exception) {
                onError(R.string.gallery_failed)
            } finally {
                busy = false
            }
        }
    }
    val kind = if (mode == Mode.LED) PickVisualMedia.VideoOnly else PickVisualMedia.ImageOnly
    return Gallery(busy) { if (!busy) picker.launch(PickVisualMediaRequest(kind)) }
}
