package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.meter.parseReading
import bijlicheck.vision.records.INDIA
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.time.LocalDate
import java.util.Properties

private enum class Kind { OLD, SEALS }

/**
 * Records one meter swap: the old meter's final reading and photo, the new meter's start,
 * the seals photo, the date, and whether the user was told beforehand.
 */
@Composable
fun ReplacementEntry(store: CaptureStore, say: (Int) -> Unit, onClose: () -> Unit) {
    var oldSerial by rememberSaveable { mutableStateOf("") }
    var oldReading by rememberSaveable { mutableStateOf("") }
    var newSerial by rememberSaveable { mutableStateOf("") }
    var newReading by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    var informed by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var oldPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var sealsPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var taking by rememberSaveable { mutableStateOf<Kind?>(null) }
    var reviewing by rememberSaveable { mutableStateOf<Shot?>(null) }
    var tried by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        when {
            reviewing != null -> reviewing = null
            taking != null -> taking = null
            else -> onClose()
        }
    }

    val shot = reviewing
    val which = taking
    if (shot != null) {
        PhotoReview(shot, { record, at ->
            try {
                val kept = store.keep(File(shot.path), record, at)
                if (which == Kind.OLD) {
                    oldPhoto = kept.name
                    if (oldSerial.isBlank()) oldSerial = record.getProperty("confirmed.serial") ?: ""
                    if (oldReading.isBlank()) oldReading = record.getProperty("confirmed.kwh") ?: ""
                } else {
                    sealsPhoto = kept.name
                }
                say(R.string.saved)
            } catch (_: FileAlreadyExistsException) {
                say(R.string.already_saved)
            } catch (_: IOException) {
                say(R.string.error_capture)
            }
            reviewing = null
            taking = null
        }, {
            File(shot.path).delete()
            reviewing = null
        })
        return
    }
    if (which != null) {
        Viewfinder(
            Mode.PHOTO,
            if (which == Kind.OLD) R.string.replacement_old_hint else R.string.replacement_seals_hint,
            { enabled -> if (enabled) TextButton(stringResource(R.string.back), { taking = null }) },
            store, { reviewing = it }, say
        )
        return
    }

    val oldWrong = oldReading.isNotBlank() && parseReading(oldReading) == null
    val newWrong = newReading.isNotBlank() && parseReading(newReading) == null
    val dayAt = pastDay(day, java.time.Instant.now())
    val dayWrong = day.isNotBlank() && dayAt == null
    val today = LocalDate.now(INDIA)
    val oldValue = parseReading(oldReading)
    val newValue = parseReading(newReading)
    // A swap date in the future or a new reading below the old one cannot be right.
    val orderWrong = (dayAt != null && dayAt.isAfter(today)) ||
        (oldValue != null && newValue != null && newValue < oldValue)
    val valid = oldSerial.isNotBlank() && !oldWrong && !newWrong && newSerial.isNotBlank() &&
        !dayWrong && dayAt != null && informed != null && !orderWrong

    Page(
        bottom = {
            Actions(stringResource(R.string.replacement_save), true, onClose, stringResource(R.string.back)) {
                tried = true
                if (valid) {
                    try {
                        store.records.keepReplacement(
                            oldSerial.trim().ifEmpty { null }, parseReading(oldReading),
                            newSerial.trim().ifEmpty { null }, parseReading(newReading),
                            informed, dayAt, oldPhoto, sealsPhoto
                        )
                        say(R.string.saved)
                        onClose()
                    } catch (_: IOException) {
                        say(R.string.error_capture)
                    }
                }
            }
        }
    ) {
        BasicText(stringResource(R.string.replacement_title), style = Look.Title)
        BasicText(stringResource(R.string.replacement_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        // Old meter: photo first, its number and final reading are OCR-filled and stay editable.
        TextButton(
            stringResource(if (oldPhoto == null) R.string.replacement_photo_old else R.string.replacement_photo_old_again),
            { taking = Kind.OLD }
        )
        Needed(
            R.string.replacement_old_serial, oldSerial, { oldSerial = it }, KeyboardType.Text, false, tried,
            R.string.on_meter, R.string.still_needed
        )
        Needed(
            R.string.replacement_old_reading, oldReading, { oldReading = it }, KeyboardType.Decimal,
            oldWrong, tried, R.string.reading, R.string.reading_check
        )
        // New meter: starting reading and serial, as printed on the replacement meter.
        Needed(
            R.string.replacement_new_serial, newSerial, { newSerial = it }, KeyboardType.Text, false, tried,
            R.string.on_meter, R.string.still_needed
        )
        Needed(
            R.string.replacement_new_reading, newReading, { newReading = it }, KeyboardType.Decimal,
            newWrong, tried, R.string.reading, R.string.reading_check
        )
        if (orderWrong && tried) Problem(R.string.replacement_order_wrong)
        DayEntry(R.string.replacement_day, R.string.replacement_day_note, day) { day = it }
        Rule()
        Choice(
            R.string.replacement_informed,
            listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no),
                null to stringResource(R.string.inv_not_sure)),
            informed, tried && informed == null
        ) { informed = it }
        TextButton(
            stringResource(if (sealsPhoto == null) R.string.replacement_seals else R.string.replacement_seals_again),
            { taking = Kind.SEALS }
        )
        if (sealsPhoto != null) Hint(stringResource(R.string.replacement_seals_kept))
        Hint(stringResource(R.string.replacement_why))
    }
}
