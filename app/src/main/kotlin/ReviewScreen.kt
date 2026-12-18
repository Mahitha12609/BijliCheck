package bijlicheck.vision.camera

import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.meter.MeterDetails
import bijlicheck.vision.meter.MeterLabel
import bijlicheck.vision.meter.Subject
import bijlicheck.vision.meter.meterRecord
import bijlicheck.vision.meter.parsePulseRate
import bijlicheck.vision.meter.recogniseMeter
import coil.compose.AsyncImage
import java.io.File
import java.util.Properties
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun PhotoReview(photo: File, onKeep: (Properties) -> Unit, onRetake: () -> Unit) {
    BackHandler(onBack = onRetake)
    val context = LocalContext.current
    var label by remember(photo) { mutableStateOf<MeterLabel?>(null) }
    LaunchedEffect(photo) {
        label = try {
            recogniseMeter(context, photo)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            MeterLabel(Subject.UNCLEAR) // The user can still fill in the details by hand.
        }
    }
    MeterCheck(label, onKeep, onRetake) {
        AsyncImage(photo, stringResource(R.string.photo_review), Modifier.fillMaxSize())
    }
}

/** [label] is null while the photo is still being read. */
@Composable
internal fun MeterCheck(
    label: MeterLabel?,
    onKeep: (Properties) -> Unit,
    onRetake: () -> Unit,
    photo: @Composable () -> Unit
) {
    var filled by rememberSaveable { mutableStateOf(false) }
    var serial by rememberSaveable { mutableStateOf("") }
    var pulses by rememberSaveable { mutableStateOf("") }
    var phases by rememberSaveable { mutableStateOf<Int?>(null) }
    var make by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(label) {
        // Only once, so rotating or returning to the app does not undo the user's corrections.
        if (label != null && !filled) {
            serial = label.details.serial.orEmpty()
            pulses = label.details.impPerKwh?.toString().orEmpty()
            phases = label.details.phases
            make = label.details.make.orEmpty()
            filled = true
        }
    }
    val pulsesWrong = pulses.isNotBlank() && parsePulseRate(pulses) == null

    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(250.dp).background(Look.Ink), Alignment.Center) { photo() }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                val (title, note) = when (label?.subject) {
                    null -> R.string.reading_title to R.string.reading_note
                    Subject.METER -> R.string.meter_title to R.string.meter_note
                    Subject.BILL -> R.string.bill_title to R.string.bill_note
                    Subject.UNCLEAR -> R.string.unclear_title to R.string.unclear_note
                }
                BasicText(stringResource(title), style = Look.Title)
                BasicText(stringResource(note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
                if (filled) {
                    Rule()
                    Entry(stringResource(R.string.meter_number), serial, { serial = it })
                    Entry(stringResource(R.string.pulses), pulses, { pulses = it }, KeyboardType.Number, pulsesWrong)
                    if (pulsesWrong) {
                        BasicText(
                            stringResource(R.string.pulses_wrong), Modifier.padding(vertical = 8.dp),
                            Look.Note.copy(color = Look.Lamp)
                        )
                    }
                    Phases(phases) { phases = it }
                    Entry(stringResource(R.string.make), make, { make = it })
                }
            }
        }
        Rule()
        Actions(stringResource(R.string.save_meter), filled && !pulsesWrong, onRetake) {
            onKeep(
                meterRecord(
                    label,
                    MeterDetails(
                        serial.trim().uppercase().ifEmpty { null }, parsePulseRate(pulses), phases,
                        make.trim().ifEmpty { null }
                    )
                )
            )
        }
    }
}

@Composable
private fun Entry(
    name: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    wrong: Boolean = false
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        BasicText(name, Modifier.weight(0.8f), Look.Body)
        BasicTextField(
            value, onChange,
            Modifier.weight(1f).semantics { contentDescription = name },
            textStyle = Look.Digits.copy(
                color = if (wrong) Look.Lamp else Look.Ink, textAlign = TextAlign.End
            ),
            singleLine = true,
            cursorBrush = SolidColor(Look.Ink),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, keyboardType = keyboard),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.CenterEnd) {
                    if (value.isEmpty()) BasicText(stringResource(R.string.not_read), style = Look.Note)
                    field()
                }
            }
        )
    }
    Rule()
}

@Composable
private fun Phases(value: Int?, onChange: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(stringResource(R.string.supply), Modifier.weight(1f), Look.Body)
        for ((count, text) in listOf(1 to R.string.one_phase, 3 to R.string.three_phase)) {
            val chosen = value == count
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .background(if (chosen) Look.Lcd else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onChange(if (chosen) null else count) }
                    .semantics { selected = chosen }
                    .padding(horizontal = 14.dp),
                Alignment.Center
            ) { BasicText(stringResource(text), style = if (chosen) Look.Label else Look.Body) }
        }
    }
    Rule()
}

@Composable
private fun Actions(keep: String, enabled: Boolean, onRetake: () -> Unit, onKeep: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically
    ) {
        TextButton(stringResource(R.string.retake), onRetake)
        BlockButton(keep, onKeep, enabled = enabled)
    }
}

@Composable
fun VideoReview(video: File, onKeep: () -> Unit, onRetake: () -> Unit) {
    BackHandler(onBack = onRetake)
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().background(Look.Ink), Alignment.Center) {
            AndroidView(factory = {
                VideoView(it).apply {
                    setOnPreparedListener { player ->
                        player.isLooping = true
                        start()
                    }
                    setVideoPath(video.path)
                }
            })
        }
        BasicText(stringResource(R.string.video_check), Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp), Look.Body)
        Actions(stringResource(R.string.save_video), true, onRetake, onKeep)
    }
}
