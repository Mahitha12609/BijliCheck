package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.records.SavedRecords
import bijlicheck.vision.text.openPhoto
import bijlicheck.vision.text.readText
import bijlicheck.vision.truth.ApplianceLabel
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Place
import bijlicheck.vision.truth.Take
import bijlicheck.vision.truth.TestEntry
import bijlicheck.vision.truth.Verdict
import bijlicheck.vision.truth.checkOff
import bijlicheck.vision.truth.judge
import bijlicheck.vision.truth.mostPower
import bijlicheck.vision.truth.readApplianceLabel
import bijlicheck.vision.truth.showRange
import bijlicheck.vision.truth.testRecord
import bijlicheck.vision.truth.testTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

private enum class Step { START, FILM_OFF, CHECK_OFF, APPLIANCE, LABEL, FILM_LOAD, CHECK_LOAD, RESULT, CREEP_FILM, CREEP_CHECK, CREEP2_FILM, CREEP2_CHECK }

/** Films the meter light with everything off, then with one known appliance, and compares the two. */
@Composable
fun TruthTest(store: CaptureStore, tabs: @Composable () -> Unit, say: (Int) -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.START) }
    var entry by rememberSaveable { mutableStateOf(TestEntry()) }
    var place by rememberSaveable { mutableStateOf<Place?>(null) }
    var creep by rememberSaveable { mutableStateOf<Take?>(null) }
    var creep2 by rememberSaveable { mutableStateOf<Take?>(null) }

    LaunchedEffect(Unit) {
        val meter = withContext(Dispatchers.IO) { store.lastMeter() } ?: return@LaunchedEffect
        if (entry.pulses.isEmpty()) entry = entry.copy(serial = meter.serial, pulses = meter.impPerKwh.toString())
    }
    fun filmLoad() {
        entry.load?.let { File(it.video).delete() }
        entry = entry.copy(load = null)
        step = Step.FILM_LOAD
    }
    fun save() {
        val files = listOfNotNull(entry.off?.video, entry.label.takeIf { entry.load != null }, entry.load?.video).map(::File)
        try {
            store.keepTest(files, testRecord(entry, place), testTime(entry))
            if (entry.load == null) entry.label?.let { File(it).delete() }
            say(R.string.saved)
            entry = TestEntry(entry.serial, entry.pulses)
            place = null
            step = Step.START
        } catch (_: IOException) {
            say(R.string.error_capture)
        }
    }
    fun saveCreep() {
        val taken = creep2 ?: creep ?: return
        val saveEntry = TestEntry(entry.serial, entry.pulses, off = taken, mainSwitch = creep2 != null)
        try {
            store.keepTest(
                listOfNotNull(creep?.video, creep2?.video).map(::File),
                testRecord(saveEntry, place), testTime(saveEntry)
            )
            say(R.string.saved)
            creep = null
            creep2 = null
            place = null
            step = Step.START
        } catch (_: IOException) {
            say(R.string.error_capture)
        }
    }
    fun back() {
        when (step) {
            Step.START, Step.FILM_OFF, Step.CREEP_FILM -> step = Step.START
            Step.CHECK_OFF -> {
                entry.off?.let { File(it.video).delete() }
                entry = entry.copy(off = null)
                step = Step.FILM_OFF
            }
            Step.CREEP_CHECK -> {
                creep?.let { File(it.video).delete() }
                creep = null
                step = Step.CREEP_FILM
            }
            Step.CREEP2_FILM -> step = Step.CREEP_CHECK
            Step.CREEP2_CHECK -> {
                creep2?.let { File(it.video).delete() }
                creep2 = null
                step = Step.CREEP2_FILM
            }
            Step.APPLIANCE -> step = Step.CHECK_OFF
            Step.LABEL, Step.FILM_LOAD, Step.RESULT -> step = Step.APPLIANCE
            Step.CHECK_LOAD -> filmLoad()
        }
    }
    BackHandler(step != Step.START, ::back)

    when (step) {
        Step.START -> TestStart(entry, { entry = it }, tabs, { step = Step.FILM_OFF }, { step = Step.CREEP_FILM })

        Step.FILM_OFF -> Viewfinder(Mode.LED, R.string.hint_led, { StepName(R.string.step_off) }, store, {
            entry = entry.copy(off = Take(it.path, null, it.gallery, it.at))
            step = Step.CHECK_OFF
        }, say)

        Step.CHECK_OFF -> entry.off?.let { off ->
            VideoReview(File(off.video), off.gallery, off.count, { entry = entry.copy(off = entry.off?.copy(count = it)) }) { counting, video ->
                OffCheck(counting, entry, { entry = entry.copy(off = off.copy(day = it)) }, ::back, { step = Step.APPLIANCE }, ::save, video)
            }
        }

        Step.APPLIANCE -> {
            entry.label?.let { label ->
                LaunchedEffect(label) {
                    if (entry.read != null) return@LaunchedEffect
                    val read = try {
                        readApplianceLabel(readText(openPhoto(File(label))).text)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        ApplianceLabel() // The user can still type it in.
                    }
                    entry = entry.copy(
                        read = read,
                        watts = read.watts?.let(::showRange) ?: entry.watts,
                        volts = read.volts?.let(::showRange) ?: entry.volts
                    )
                }
            }
            // After a look at the result, the same film can be judged again with corrected details.
            ApplianceForm(entry, { entry = it }, { step = Step.LABEL }, ::filmLoad, ::back) {
                step = if (entry.load == null) Step.FILM_LOAD else Step.RESULT
            }
        }

        Step.LABEL -> Viewfinder(Mode.APPLIANCE, R.string.hint_appliance, { StepName(R.string.step_label) }, store, {
            entry.label?.let { old -> File(old).delete() }
            entry = entry.copy(label = it.path, read = null)
            step = Step.APPLIANCE
        }, say)

        Step.FILM_LOAD -> Viewfinder(Mode.LED, R.string.hint_load, { StepName(R.string.step_load) }, store, {
            // Most likely filmed on the same day, if the file does not say.
            val day = if (it.at == null) entry.off?.date()?.let(::showDate).orEmpty() else ""
            entry = entry.copy(load = Take(it.path, null, it.gallery, it.at, day))
            step = Step.CHECK_LOAD
        }, say)

        Step.CHECK_LOAD -> entry.load?.let { load ->
            VideoReview(File(load.video), load.gallery, load.count, { entry = entry.copy(load = entry.load?.copy(count = it)) }) { counting, video ->
                LoadCheck(counting, entry, { entry = entry.copy(load = load.copy(day = it)) }, ::back, { step = Step.RESULT }, video)
            }
        }

        Step.RESULT -> TestOutcome(entry, place, { place = it }, ::back, ::save, store.records)

        // Creep test, two stages: main switch ON first, then OFF if the meter still blinks.
        Step.CREEP_FILM -> Viewfinder(Mode.LED, R.string.creep_hint_on, { StepName(R.string.creep_title) }, store, {
            creep = Take(it.path, null, it.gallery, it.at)
            step = Step.CREEP_CHECK
        }, say, maxSeconds = 120)

        Step.CREEP_CHECK -> creep?.let { taken ->
            VideoReview(File(taken.video), taken.gallery, taken.count, { creep = creep?.copy(count = it) }) { counting, video ->
                CreepCheck(counting, taken, { creep = creep?.copy(day = it) }, ::back, ::saveCreep, {
                    creep = null
                    creep2 = null
                    place = null
                    step = Step.START
                }, false, { step = Step.CREEP2_FILM }, place, { place = it }, entry.impPerKwh, video)
            }
        }

        // Second stage: the main switch is off now; any blink is the meter itself.
        Step.CREEP2_FILM -> Viewfinder(Mode.LED, R.string.creep_hint_off, { StepName(R.string.creep_title_off) }, store, {
            creep2 = Take(it.path, null, it.gallery, it.at)
            step = Step.CREEP2_CHECK
        }, say, maxSeconds = 120)

        Step.CREEP2_CHECK -> creep2?.let { taken ->
            VideoReview(File(taken.video), taken.gallery, taken.count, { creep2 = creep2?.copy(count = it) }) { counting, video ->
                CreepCheck(counting, taken, { creep2 = creep2?.copy(day = it) }, ::back, ::saveCreep, {
                    creep = null
                    creep2 = null
                    place = null
                    step = Step.START
                }, true, {}, place, { place = it }, entry.impPerKwh, video)
            }
        }
    }
}

/** The result of one creep stage. Stage 1: main switch ON, blinks mean power is still flowing.
 *  Stage 2: main switch OFF, any blink is the meter itself. */
@Composable
private fun CreepCheck(
    counting: Counting,
    take: Take,
    onDay: (String) -> Unit,
    onRetake: () -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit,
    stageTwo: Boolean,
    onStageTwo: () -> Unit,
    place: Place?,
    onPlace: (Place) -> Unit,
    impPerKwh: Int?,
    video: @Composable () -> Unit
) {
    val off = if (counting.done) checkOff(counting.count) else null
    val undated = take.undated
    val quiet = off == Off.QUIET
    val blinking = off == Off.BLINKING
    val title = when {
        off == null -> R.string.counting_title
        off == Off.UNREADABLE -> R.string.count_failed_title
        off == Off.TOO_SHORT -> R.string.short_title
        off == Off.SHAKY -> R.string.shaky_title
        quiet && stageTwo -> R.string.creep2_quiet_title
        blinking && stageTwo -> R.string.creep2_blinking_title
        blinking -> R.string.creep1_blinking_title
        else -> R.string.creep_quiet_title
    }
    val note = when {
        off == null -> stringResource(R.string.counting_note)
        off == Off.UNREADABLE -> stringResource(R.string.count_failed_note)
        off == Off.TOO_SHORT -> stringResource(R.string.off_short_note)
        off == Off.SHAKY -> stringResource(R.string.shaky_note)
        quiet && stageTwo -> stringResource(R.string.creep2_quiet_note)
        blinking && stageTwo -> stringResource(R.string.creep2_blinking_note)
        blinking -> stringResource(R.string.creep1_blinking_note)
        else -> stringResource(
            R.string.creep_quiet_note, if (counting.count != null && impPerKwh != null) mostPower(counting.count, impPerKwh).roundToInt() else 0
        )
    }
    val primary = when {
        quiet -> stringResource(R.string.creep_done)
        blinking && !stageTwo -> stringResource(R.string.creep_stage_two)
        blinking -> stringResource(R.string.creep_save)
        else -> stringResource(R.string.creep_retest)
    }
    val primaryAction: () -> Unit = when {
        quiet -> onDone
        blinking && !stageTwo -> onStageTwo
        blinking -> onSave
        else -> onRetake
    }
    BlinkCheck(
        counting, title, note, blinking, primary,
        // Quiet or a blink that is clear means a conclusion; everything unclear films again.
        (quiet || blinking) && !undated && counting.done,
        primaryAction, onRetake, take.gallery,
        extra = {
            FilmDay(take, onDay)
            if (blinking) {
                PlaceLine(place, onPlace)
                if (!stageTwo) TextButton(stringResource(R.string.creep_save), onSave)
            }
        },
        video = video
    )
}

@Composable
internal fun StepName(@StringRes text: Int) =
    Box(Modifier.heightIn(min = 52.dp), Alignment.CenterStart) { BasicText(stringResource(text), style = Look.Label) }

@Composable
internal fun Page(
    bottom: @Composable () -> Unit,
    top: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        top()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 22.dp),
            content = content
        )
        Rule()
        bottom()
    }
}

@Composable
internal fun Problem(@StringRes text: Int) =
    BasicText(stringResource(text), Modifier.padding(vertical = 8.dp), Look.Note.copy(color = Look.Lamp))

@Composable
internal fun Hint(text: String) = BasicText(text, Modifier.padding(top = 10.dp), Look.Note)

/** A line that turns red when it is [needed] and still blank. */
@Composable
internal fun Needed(
    @StringRes name: Int, value: String, onChange: (String) -> Unit, keyboard: KeyboardType,
    wrong: Boolean, needed: Boolean, @StringRes example: Int, @StringRes problem: Int
) {
    val missing = needed && value.isBlank()
    Entry(
        stringResource(name), value, onChange, keyboard, wrong,
        stringResource(if (missing) R.string.needed else example), if (missing) Look.Lamp else Look.Faded
    )
    if (wrong) Problem(problem)
}

@Composable
private fun PulseRate(entry: TestEntry, tried: Boolean, onChange: (TestEntry) -> Unit) {
    Needed(
        // A number typed here may be for another meter than the one last photographed.
        R.string.pulses, entry.pulses, { onChange(entry.copy(pulses = it, serial = null)) }, KeyboardType.Number,
        entry.pulses.isNotBlank() && entry.impPerKwh == null, tried, R.string.on_meter, R.string.pulses_wrong
    )
}

@Composable
internal fun TestStart(
    entry: TestEntry, onChange: (TestEntry) -> Unit, tabs: @Composable () -> Unit, onStart: () -> Unit, onCreep: () -> Unit
) {
    var tried by rememberSaveable { mutableStateOf(false) }
    Page(
        top = { Tabs(tabs) },
        bottom = {
            Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp), Arrangement.End) {
                BlockButton(stringResource(R.string.start_off), {
                    tried = true
                    if (entry.impPerKwh != null && entry.mainSwitch != null) onStart()
                })
            }
        }
    ) {
        BasicText(stringResource(R.string.test_title), style = Look.Title)
        BasicText(stringResource(R.string.test_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        // The quick creep test needs nothing but the light and the main switch.
        BlockButton(stringResource(R.string.creep_option), onCreep, Modifier.fillMaxWidth())
        BasicText(stringResource(R.string.creep_note), Modifier.padding(top = 10.dp, bottom = 4.dp), Look.Note)
        Rule()
        PulseRate(entry, tried, onChange)
        if (entry.serial != null) {
            BasicText(stringResource(R.string.from_meter, entry.serial), Modifier.padding(vertical = 8.dp), Look.Note)
            Rule()
        }
        Choice(
            R.string.switch_off,
            listOf(true to stringResource(R.string.main_switch), false to stringResource(R.string.each_one)), entry.mainSwitch, tried
        ) { onChange(entry.copy(mainSwitch = it)) }
        Hint(stringResource(if (entry.mainSwitch == false) R.string.each_one_note else R.string.main_switch_note))
        Hint(stringResource(R.string.test_safety))
        Hint(stringResource(R.string.test_gallery))
    }
}

@Composable
internal fun OffCheck(
    counting: Counting,
    entry: TestEntry,
    onDay: (String) -> Unit,
    onRetake: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    video: @Composable () -> Unit
) {
    val off = if (counting.done) checkOff(counting.count) else null
    val undated = entry.off?.undated == true
    val imp = entry.impPerKwh
    val title = when (off) {
        null -> R.string.counting_title
        Off.UNREADABLE -> R.string.count_failed_title
        Off.TOO_SHORT -> R.string.short_title
        Off.SHAKY -> R.string.shaky_title
        Off.QUIET -> R.string.off_quiet_title
        Off.BLINKING -> R.string.off_blinking_title
    }
    val note = when (off) {
        null -> stringResource(R.string.counting_note)
        Off.UNREADABLE -> stringResource(R.string.count_failed_note)
        Off.TOO_SHORT -> stringResource(R.string.off_short_note)
        Off.SHAKY -> stringResource(R.string.shaky_note)
        Off.QUIET -> stringResource(
            R.string.off_quiet_note, if (counting.count != null && imp != null) mostPower(counting.count, imp).roundToInt() else 0
        )
        Off.BLINKING -> stringResource(if (entry.mainSwitch == true) R.string.off_main_note else R.string.off_each_note)
    }
    BlinkCheck(
        counting, title, note, off != null && off != Off.QUIET, stringResource(R.string.next_appliance),
        (off == Off.QUIET || off == Off.BLINKING) && !undated, onNext, onRetake, entry.off?.gallery == true,
        extra = {
            FilmDay(entry.off, onDay)
            if (off == Off.BLINKING && !undated) TextButton(stringResource(R.string.save_stop), onStop)
        },
        video = video
    )
}

@Composable
internal fun ApplianceForm(
    entry: TestEntry,
    onChange: (TestEntry) -> Unit,
    onPhoto: () -> Unit,
    onFilmAgain: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    var tried by rememberSaveable { mutableStateOf(false) }
    val reading = entry.label != null && entry.read == null
    Page(bottom = {
        Actions(
            stringResource(if (entry.load == null) R.string.start_load else R.string.see_result), !reading, onBack,
            stringResource(R.string.back)
        ) {
            tried = true
            if (entry.ready) onNext()
        }
    }) {
        BasicText(stringResource(R.string.appliance_title), style = Look.Title)
        BasicText(stringResource(R.string.appliance_note), Modifier.padding(top = 4.dp), Look.Body)
        TextButton(
            stringResource(
                when {
                    reading -> R.string.reading_title
                    entry.label == null -> R.string.photo_label
                    else -> R.string.photo_label_again
                }
            ),
            { if (!reading) onPhoto() }
        )
        Rule()
        Needed(
            R.string.watts, entry.watts, { onChange(entry.copy(watts = it)) }, KeyboardType.Text,
            entry.wattsWrong, tried, R.string.watts_example, R.string.watts_wrong
        )
        Needed(
            R.string.volts, entry.volts, { onChange(entry.copy(volts = it)) }, KeyboardType.Text,
            entry.voltsWrong, false, R.string.not_on_bill, R.string.volts_wrong
        )
        Needed(
            R.string.supply_volts, entry.supply, { onChange(entry.copy(supply = it)) }, KeyboardType.Decimal,
            entry.supplyWrong, false, R.string.not_on_bill, R.string.supply_wrong
        )
        PulseRate(entry, tried, onChange)
        Hint(stringResource(R.string.supply_volts_note))
        if (entry.load != null) TextButton(stringResource(R.string.film_again), onFilmAgain)
    }
}

@Composable
internal fun TestOutcome(
    entry: TestEntry, place: Place?, onPlace: (Place) -> Unit, onBack: () -> Unit, onSave: () -> Unit, records: SavedRecords
) {
    val result = remember(entry) { judge(entry) }
    var requested by rememberSaveable { mutableStateOf(false) }
    Page(bottom = {
        Actions(stringResource(R.string.save_test), result != null, onBack, stringResource(R.string.change_details), onSave)
    }) {
        if (result == null) return@Page
        val (title, note) = when (result.verdict) {
            Verdict.NORMAL -> R.string.q2_accurate_title to R.string.q2_accurate_note
            Verdict.SLIGHTLY_HIGH, Verdict.SLIGHTLY_LOW -> R.string.q2_retest_title to R.string.q2_retest_note
            Verdict.HIGH -> R.string.q2_fast_title to R.string.q2_fast_note
            Verdict.LOW -> R.string.low_title to R.string.low_note
        }
        BasicText(
            stringResource(title), style = Look.Title.copy(color = if (result.verdict == Verdict.HIGH) Look.Lamp else Look.Ink)
        )
        BasicText(stringResource(note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        Fact(stringResource(R.string.metered), "${result.metered} W", large = true)
        Fact(stringResource(R.string.expected), "${result.low}-${result.high} W")
        Fact(stringResource(R.string.on_label), "${entry.power?.let(::showRange)} W")
        entry.off?.count?.let { Fact(stringResource(R.string.off_blinks), it.pulses.toString()) }
        Fact(stringResource(R.string.pulses), entry.pulses.trim())
        BasicText(
            stringResource(R.string.catches, result.catches) +
                if (entry.supply.isBlank()) " " + stringResource(R.string.catches_voltage) else "",
            Modifier.padding(top = 10.dp, bottom = 12.dp), Look.Note
        )
        PlaceLine(place, onPlace)
        if (result.verdict == Verdict.HIGH) {
            Rule()
            if (requested) Hint(stringResource(R.string.request_letter_saved))
            else {
                val subject = stringResource(R.string.q2_request_subject)
                val body = stringResource(
                    R.string.q2_request_text,
                    entry.serial ?: stringResource(R.string.meter_number),
                    "${result.metered}",
                    entry.power?.let(::showRange) ?: "…"
                )
                TextButton(stringResource(R.string.q2_request), {
                    try {
                        records.keepLetter(subject, body, body.replace("\n", "<br>"))
                        requested = true
                    } catch (_: IOException) {
                        // Saving failed; the user can still save the test itself.
                    }
                })
            }
        }
        Hint(stringResource(R.string.not_official))
    }
}

private enum class Looking { NO, YES, FAILED }

@Composable
private fun PlaceLine(place: Place?, onPlace: (Place) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var looking by remember { mutableStateOf(Looking.NO) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        looking = Looking.YES
        scope.launch {
            val found = findPlace(context)
            looking = if (found == null) Looking.FAILED else Looking.NO
            if (found != null) onPlace(found)
        }
    }
    Rule()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(stringResource(R.string.place), style = Look.Body)
        when {
            place != null -> BasicText(stringResource(R.string.place_added, place.metres), style = Look.Body)
            looking == Looking.YES -> BasicText(stringResource(R.string.place_looking), style = Look.Note)
            else -> TextButton(stringResource(R.string.place_add), { ask.launch(PLACE_PERMISSIONS) })
        }
    }
    Rule()
    if (looking == Looking.FAILED) Problem(R.string.place_failed)
    if (place == null) Hint(stringResource(R.string.place_note))
}
