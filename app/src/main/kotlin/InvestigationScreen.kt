package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalConfiguration
import bijlicheck.billing.xray.Language
import bijlicheck.vision.records.AppliancePreset
import bijlicheck.vision.bill.Line
import bijlicheck.vision.truth.Verdict
import bijlicheck.vision.truth.Off
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.meter.parseReading
import bijlicheck.vision.records.Cause
import bijlicheck.vision.records.Confidence
import bijlicheck.vision.records.InvestigationFinding
import bijlicheck.vision.records.InvestigationResult
import bijlicheck.vision.records.NextAction
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.voice.SpeakButton
import bijlicheck.vision.records.investigate
import bijlicheck.vision.records.investigateLocalized
import bijlicheck.vision.records.meterKey
import bijlicheck.vision.records.ownReadings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.math.RoundingMode
import java.time.Instant

private enum class InvStep { CURRENT_BILL, PRIOR_BILL, READINGS, CHANGES, DIAGNOSIS, ACTION }

/** Short step title with progress dots, in place of "Step n of 6". */
@Composable
private fun StepTitle(step: InvStep) {
    val id = when (step) {
        InvStep.CURRENT_BILL -> R.string.inv_step_current
        InvStep.PRIOR_BILL -> R.string.inv_step_prior
        InvStep.READINGS -> R.string.inv_step_readings
        InvStep.CHANGES -> R.string.inv_step_changes
        InvStep.DIAGNOSIS -> R.string.inv_step_diagnosis
        InvStep.ACTION -> R.string.inv_step_action
    }
    Column {
        BasicText(stringResource(id), style = Look.Title)
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp)) {
            repeat(InvStep.entries.size) { each ->
                Box(Modifier.size(8.dp).background(if (each <= step.ordinal) Look.Ink else Look.Rule))
            }
        }
    }
}

@Composable
fun InvestigationEntry(store: CaptureStore, sample: Boolean, onClose: () -> Unit, say: (Int) -> Unit) {
    val hindi = LocalConfiguration.current.locales[0].language == "hi"
    val heater = stringResource(R.string.sample_heater)
    val example = remember { if (sample) sampleHousehold() else null }
    var step by rememberSaveable { mutableStateOf(InvStep.CURRENT_BILL) }
    var currentId by rememberSaveable { mutableStateOf(example?.bills?.first()?.id) }
    var priorId by rememberSaveable { mutableStateOf(example?.bills?.last()?.id) }
    var confirmed by rememberSaveable { mutableStateOf(sample) }
    var selected by rememberSaveable { mutableStateOf<List<String>>(example?.readings.orEmpty().map { it.id }) }
    val scope = rememberCoroutineScope()
    var writing by remember { mutableStateOf(false) }
    var answers by rememberSaveable { mutableStateOf(if (sample) sampleAnswers(heater) else ChangeAnswers()) }
    var capturing by rememberSaveable { mutableStateOf(false) }
    var letter by rememberSaveable { mutableStateOf(false) }
    var refresh by rememberSaveable { mutableIntStateOf(0) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf(example) }
    val records = store.records
    val today = Instant.now().indiaDate()

    fun chooseCurrent(id: String?) {
        if (currentId == id) return
        currentId = id
        priorId = null
        confirmed = false
        selected = arrayListOf()
        answers = ChangeAnswers()
    }

    LaunchedEffect(refresh) {
        if (sample) return@LaunchedEffect
        val data = withContext(Dispatchers.IO) {
            Saved(records.readings() + records.manualReadings(), records.bills(), records.tests(), records.letters())
        }
        snapshot = data
        val current = data.bills.find { it.id == currentId }
        pending?.let { id ->
            when (step) {
                InvStep.CURRENT_BILL -> chooseCurrent(data.bills.find { it.id == id }?.id)
                InvStep.PRIOR_BILL -> {
                    priorId = data.bills.find { it.id == id && current?.accepts(it) == true }?.id
                    confirmed = false
                    if (priorId == null) say(R.string.inv_prior_rejected)
                }
                InvStep.READINGS -> {
                    val reading = data.readings.find { it.id == id }
                    if (reading != null && current?.entry?.meterKey != null && reading.serial.meterKey() == current.entry.meterKey)
                        selected = ArrayList(selected + id)
                    else say(R.string.inv_reading_rejected)
                }
                else -> Unit
            }
            pending = null
        }
        if (current == null && step != InvStep.CURRENT_BILL) {
            step = InvStep.CURRENT_BILL
            letter = false
            chooseCurrent(null)
        }
    }

    fun back() {
        if (step == InvStep.CURRENT_BILL) onClose()
        else step = InvStep.entries[step.ordinal - 1]
    }
    BackHandler { if (!writing) back() }
    val data = snapshot
    if (data == null || pending != null || writing) {
        Page({}) { Hint(stringResource(R.string.inv_computing)) }
        return
    }
    val current = data.bills.find { it.id == currentId }
    val prior = data.bills.find { it.id == priorId && current?.accepts(it) == true }
    if (capturing && !sample) {
        CaptureEvidence(store, step, say, { capturing = false }) { id ->
            pending = id
            capturing = false
            refresh++
        }
        return
    }
    val input = current?.let { guidedInput(data, it, prior, confirmed, selected.toSet(), null, answers, today) }
    var preset by remember(currentId) { mutableStateOf<AppliancePreset?>(null) }
    LaunchedEffect(currentId, refresh) {
        if (!sample && current != null) preset = withContext(Dispatchers.IO) { records.preset(current.entry) }
    }
    if (letter && !sample && input != null && input.hasComplaintEvidence()) {
        // A typed observation has no photograph and must not be described as one.
        Letters(records, data.copy(bills = listOf(input.current),
            readings = input.complaintPhotos(), tests = input.tests),
            null, { refresh++ }, say) { letter = false }
        return
    }
    val viewModel = remember { InvestigationViewModel() }
    val result = viewModel.result
    val computing = viewModel.loading
    val error = viewModel.error
    val showResult = step == InvStep.DIAGNOSIS || step == InvStep.ACTION
    LaunchedEffect(input, showResult) {
        if (input != null && showResult) viewModel.run(input, if (hindi) Language.HINDI else Language.ENGLISH)
        else viewModel.reset()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (sample) BasicText(stringResource(R.string.sample_banner),
            Modifier.fillMaxWidth().background(Look.Lcd).padding(12.dp), Look.Label)
        val capture: (() -> Unit)? = if (sample) null else ({ capturing = true })
        if (current == null || step == InvStep.CURRENT_BILL) {
            // With no earlier bill saved, the bill's own previous reading stands in, so that step is skipped.
            val noSavedPrior = data.bills.none { current?.accepts(it) == true }
            val skipPrior = noSavedPrior && current?.entry?.text?.get(BillField.OPENING)?.isNotBlank() == true
            CurrentBillStep(data, current, { chooseCurrent(it?.id) }, { step = if (skipPrior) InvStep.READINGS else InvStep.PRIOR_BILL }, ::back, capture)
            return@Column
        }
        when (step) {
            InvStep.CURRENT_BILL -> Unit
            InvStep.PRIOR_BILL -> PriorBillStep(data, current, prior, {
                priorId = it?.id
                confirmed = sample
            }, { step = InvStep.READINGS }, ::back, capture, confirmed, { confirmed = it })
            InvStep.READINGS -> ReadingStep(data, current, selected.toSet(), { selected = ArrayList(it) },
                { typed ->
                    val now = Instant.now()
                    val reading = typed.forBill(current, now.indiaDate())
                    if (reading == null) say(R.string.inv_reading_rejected)
                    else {
                        // Only select the record once the write succeeds.
                        writing = true
                        scope.launch {
                            try {
                                val id = withContext(Dispatchers.IO) { records.keepManual(reading, now) }
                                if (currentId == current.id && step == InvStep.READINGS) {
                                    pending = id
                                    refresh++
                                }
                                say(R.string.saved)
                            } catch (_: IOException) {
                                say(R.string.error_capture)
                            } finally {
                                writing = false
                            }
                        }
                    }
                }, capture, { step = InvStep.CHANGES }, ::back)
            InvStep.CHANGES -> ChangesStep(answers, { answers = it }, { step = InvStep.DIAGNOSIS },
                ::back, current.duration(), preset, !sample && current.entry.meterKey != null) { value ->
                writing = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { records.updatePreset(current.entry, value) }
                        preset = value
                        if (value == null) answers = ChangeAnswers()
                        say(if (value == null) R.string.preset_removed else R.string.saved)
                    } catch (_: IOException) {
                        say(R.string.error_capture)
                    } finally { writing = false }
                }
            }
            InvStep.DIAGNOSIS -> DiagnosisStep(result, computing, error,
                { input?.let { viewModel.run(it, if (hindi) Language.HINDI else Language.ENGLISH) } },
                { step = InvStep.ACTION }, ::back, answers,
                input?.tests.orEmpty().count { it.verdict == Verdict.NORMAL && it.off == Off.QUIET })
            InvStep.ACTION -> {
                val available = !sample && input?.hasComplaintEvidence() == true
                ActionStep(result, onClose, ::back, available) { letter = true }
            }
        }
    }
}

@Composable
private fun CaptureEvidence(
    store: CaptureStore, step: InvStep, say: (Int) -> Unit, cancel: () -> Unit, saved: (String) -> Unit
) {
    var shot by rememberSaveable { mutableStateOf<Shot?>(null) }
    val photo = shot
    val meter = step == InvStep.READINGS
    BackHandler { cancel() }
    if (photo == null) {
        Viewfinder(if (meter) Mode.PHOTO else Mode.BILL, if (meter) R.string.hint_photo else R.string.hint_bill,
            { enabled -> if (enabled) TextButton(stringResource(R.string.back), cancel) },
            store, { shot = it }, say)
        return
    }
    fun retake() {
        File(photo.path).delete()
        shot = null
    }
    fun keep(record: java.util.Properties, at: Instant?) {
        try {
            if (photo.gallery) record.setProperty("photo.from", "gallery")
            val file = store.keep(File(photo.path), record, at)
            say(R.string.saved)
            saved(file.nameWithoutExtension)
        } catch (_: java.nio.file.FileAlreadyExistsException) {
            say(R.string.already_saved)
        } catch (_: java.io.IOException) {
            say(R.string.error_capture)
        }
    }
    if (meter) PhotoReview(photo, ::keep, ::retake)
    else BillReview(photo, { ownReadings(store.records.readings()) }, store, { keep(it, null) }, ::retake,
        { /* saving has already advanced the case */ }, { /* the meter test lives on the home tabs */ }, say)
}

// ── Step 1: Current Bill ──

@Composable
private fun CurrentBillStep(
    all: Saved, current: SavedBill?,
    onChange: (SavedBill?) -> Unit, onNext: () -> Unit, onBack: () -> Unit,
    capture: (() -> Unit)?
) {
    val bills = if (capture == null) all.bills.take(1) else all.bills
    Page(
        bottom = {
            Actions(stringResource(R.string.inv_continue), current != null, onBack, stringResource(R.string.back), onNext)
        }
    ) {
        StepTitle(InvStep.CURRENT_BILL)
        if (capture != null) BlockButton(stringResource(R.string.import_bill), capture, Modifier.fillMaxWidth())
        BasicText(stringResource(R.string.inv_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        if (bills.isEmpty()) {
            BasicText(stringResource(R.string.inv_no_bills), Modifier.padding(vertical = 12.dp), Look.Body)
            Hint(stringResource(R.string.inv_no_bills_note))
        } else {
            Heading(R.string.inv_pick_bill)

            Rule()
            for (bill in bills) {
                val picked = bill.id == current?.id
                BillRow(bill, picked) { onChange(bill) }
            }
        }
        if (current != null) {
            Heading(R.string.inv_selected_bill)
            BillSummary(current)
            if (capture != null) TextButton(stringResource(R.string.inv_change_bill), onClick = { onChange(null) })
        }
    }
}

@Composable
private fun BillSummary(bill: SavedBill) {
    val entry = bill.entry
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        entry.date(BillField.TO)?.let { Fact(stringResource(R.string.bill_up_to), showDate(it)) }
        entry.date(BillField.FROM)?.let { Fact(stringResource(R.string.field_from), showDate(it)) }
        entry.number(BillField.UNITS)?.let {
            Fact(stringResource(R.string.field_units), "${it.stripTrailingZeros().toPlainString()} kWh")
        }
        entry.number(BillField.PAYABLE)?.let {
            Fact(stringResource(R.string.field_payable), "₹${it.stripTrailingZeros().toPlainString()}")
        }
        entry.text[BillField.METER]?.let { Fact(stringResource(R.string.meter_number), it) }
    }
}

@Composable
private fun BillRow(bill: SavedBill, picked: Boolean, onClick: () -> Unit) {
    val entry = bill.entry
    val amount = entry.number(BillField.PAYABLE)?.stripTrailingZeros()?.toPlainString().orEmpty()
    val units = entry.number(BillField.UNITS)?.stripTrailingZeros()?.toPlainString().orEmpty()
    val to = entry.date(BillField.TO)
    Column(
        Modifier.fillMaxWidth()
            .background(if (picked) Look.Lcd else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = picked }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        BasicText(
            if (to != null) stringResource(R.string.inv_bill_line, showDate(to), units, amount)
            else stringResource(R.string.inv_bill_line_no_date, units, amount),
            style = if (picked) Look.Label else Look.Body
        )
    }
    Rule()
}

// ── Step 2: Previous Bill ──

@Composable
private fun PriorBillStep(
    all: Saved, current: SavedBill, prior: SavedBill?,
    onChange: (SavedBill?) -> Unit, onNext: () -> Unit, onBack: () -> Unit, capture: (() -> Unit)?,
    confirmed: Boolean, confirm: (Boolean) -> Unit
) {
    val eligible = all.bills.filter(current::accepts)
    Page(bottom = {
        Actions(stringResource(R.string.inv_continue), prior == null || confirmed, onBack, stringResource(R.string.back), onNext)
    }) {
        StepTitle(InvStep.PRIOR_BILL)
        BasicText(stringResource(R.string.inv_prior_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        if (capture != null && current.entry.meterKey != null) TextButton(stringResource(R.string.import_prior), capture)
        val noneChosen = prior == null
        if (capture != null) Column(
            Modifier.fillMaxWidth()
                .background(if (noneChosen) Look.Lcd else Color.Transparent)
                .clickable(role = Role.RadioButton) { onChange(null) }
                .semantics { selected = noneChosen }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            BasicText(stringResource(R.string.inv_prior_none), style = if (noneChosen) Look.Label else Look.Body)
        }
        Rule()

        if (eligible.isEmpty()) {
            BasicText(stringResource(R.string.inv_prior_none_found), Modifier.padding(top = 10.dp), Look.Note)
        }

        for (bill in eligible) {
            val picked = bill.id == prior?.id
            BillRow(bill, picked) { onChange(bill) }
        }
        if (prior != null) {
            BillSummary(prior)
            if (capture != null) {
                Choice(R.string.same_account, listOf(true to stringResource(R.string.yes),
                    false to stringResource(R.string.no)), confirmed.takeIf { it }, false) {
                    if (it == true) confirm(true) else onChange(null)
                }
                Hint(stringResource(R.string.confirm_account_note))
            }
        }
    }
}

// ── Step 3: Meter Readings ──

@Composable
private fun ReadingStep(
    all: Saved, current: SavedBill, readingIds: Set<String>,
    onChange: (Set<String>) -> Unit, onTyped: (ManualObservation) -> Unit,
    capture: (() -> Unit)?, onNext: () -> Unit, onBack: () -> Unit
) {
    var manualEntry by rememberSaveable { mutableStateOf(false) }
    if (manualEntry) {
        ManualReadingEntry(current, { observation ->
            onTyped(observation)
            manualEntry = false
        }, { manualEntry = false })
        return
    }
    val readings = all.readings
        .filter { !it.leftOut && current.entry.meterKey != null && it.serial.meterKey() == current.entry.meterKey }
        .sortedByDescending { it.at }
    Page(bottom = {
        Actions(stringResource(R.string.inv_continue), true, onBack, stringResource(R.string.back), onNext)
    }) {
        StepTitle(InvStep.READINGS)
        BasicText(stringResource(R.string.inv_readings_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        if (current.entry.meterKey == null) {
            Hint(stringResource(R.string.inv_action_confirm))
            return@Page
        }
        Fact(stringResource(R.string.meter_number), current.entry.text.getValue(BillField.METER))
        if (capture != null) {
            TextButton(stringResource(R.string.inv_photo_reading), capture)
            TextButton(stringResource(R.string.inv_type_reading), { manualEntry = true })
        }
        if (readings.isEmpty()) {
            BasicText(stringResource(R.string.inv_no_readings), Modifier.padding(vertical = 12.dp), Look.Note)
        } else {
            Heading(R.string.inv_readings_saved)
            for (reading in readings) {
                val picked = reading.id in readingIds
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (picked) Look.Lcd else Color.Transparent)
                        .clickable(role = Role.Checkbox) {
                            onChange(if (picked) readingIds - reading.id else readingIds + reading.id)
                        }
                        .semantics { selected = picked }
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (reading.id.startsWith("typed-")) BasicText(stringResource(R.string.typed), style = Look.Note)
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        BasicText(showDate(reading.at.indiaDate()), style = if (picked) Look.Label else Look.Body)
                        BasicText("${reading.kwh.stripTrailingZeros().toPlainString()} kWh", style = Look.Digits)
                    }
                }
                Rule()
            }
        }

    }
}

@Composable
private fun ManualReadingEntry(current: SavedBill, onDone: (ManualObservation) -> Unit, onBack: () -> Unit) {
    var kwh by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    val serial = current.entry.text.getValue(BillField.METER)
    val date = pastDay(day, Instant.now())
    val valid = parseReading(kwh) != null && date != null
    BackHandler(onBack = onBack)
    Page(bottom = {
        Actions(stringResource(R.string.inv_add_reading), valid, onBack, stringResource(R.string.back)) {
            if (date != null) onDone(ManualObservation(kwh, date, serial))
        }
    }) {
        BasicText(stringResource(R.string.inv_type_reading), style = Look.Title)
        Fact(stringResource(R.string.meter_number), serial)
        Hint(stringResource(R.string.typed_note))
        Entry(stringResource(R.string.reading), kwh, { kwh = it }, KeyboardType.Decimal, kwh.isNotBlank() && parseReading(kwh) == null)
        if (kwh.isNotBlank() && parseReading(kwh) == null) Problem(R.string.reading_check)
        DayEntry(R.string.reading_date, R.string.typed_date_note, day) { day = it }
    }
}

// ── Step 4: Household Changes ──

@Composable
private fun ChangesStep(
    answers: ChangeAnswers, onChange: (ChangeAnswers) -> Unit,
    onNext: () -> Unit, onBack: () -> Unit, duration: Long,
    preset: AppliancePreset?, canRemember: Boolean, savePreset: (AppliancePreset?) -> Unit
) {
    Page(bottom = {
        Actions(stringResource(R.string.inv_see_diagnosis), !answers.estimating || !answers.hasNumbers || answers.change(duration) != null, onBack, stringResource(R.string.back), onNext)
    }) {
        StepTitle(InvStep.CHANGES)
        BasicText(stringResource(R.string.inv_changes_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        if (canRemember && preset != null) {
            Hint(stringResource(R.string.preset_info, preset.name, preset.watts.toPlainString(), preset.hours.toPlainString()))
            TextButton(stringResource(R.string.preset_use), { onChange(answers.usePreset(preset)) })
            TextButton(stringResource(R.string.preset_delete), { savePreset(null) })
            Rule()
        }
        // More people
        Choice(R.string.inv_change_people,
            listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no),
                null to stringResource(R.string.inv_not_sure)),
            answers.morePeople, false
        ) { onChange(answers.copy(morePeople = it, nothingChanged = false, unsure = false)) }

        // New appliance
        Choice(R.string.inv_change_appliance,
            listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no),
                null to stringResource(R.string.inv_not_sure)),
            answers.newAppliance, false
        ) { onChange(answers.copy(newAppliance = it, nothingChanged = false, unsure = false)) }
        Choice(R.string.inv_change_hours,
            listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no),
                null to stringResource(R.string.inv_not_sure)),
            answers.moreHours, false
        ) { onChange(answers.copy(moreHours = it, nothingChanged = false, unsure = false)) }

        Rule()

        // Quick options
        if (answers.estimating) {
            Hint(stringResource(R.string.change_help))
            Entry(stringResource(R.string.inv_appliance_what), answers.applianceName,
                { onChange(answers.copy(applianceName = it)) }, blank = stringResource(R.string.name_example))
            Entry(stringResource(R.string.watts), answers.watts, { onChange(answers.copy(watts = it)) },
                KeyboardType.Decimal, blank = stringResource(R.string.watts_example))
            if (answers.newAppliance != true) Entry(stringResource(R.string.previous_hours), answers.before,
                { onChange(answers.copy(before = it)) }, KeyboardType.Decimal, blank = "0–24")
            Entry(stringResource(R.string.hours_now), answers.after, { onChange(answers.copy(after = it)) },
                KeyboardType.Decimal, blank = "0–24")
            Entry(stringResource(R.string.changed_days), answers.days, { onChange(answers.copy(days = it)) },
                KeyboardType.Number, blank = "1–$duration")
            if (canRemember && answers.change(duration) != null) {
                Hint(stringResource(R.string.preset_note))
                TextButton(stringResource(if (preset == null) R.string.preset_save else R.string.preset_update), {
                    savePreset(AppliancePreset(answers.applianceName, requireNotNull(parseReading(answers.watts)),
                        requireNotNull(parseReading(answers.after))))
                })
            }
            if (answers.hasNumbers && answers.change(duration) == null) {
                BasicText(stringResource(R.string.change_invalid, duration), style = Look.Body.copy(color = Look.Lamp))
                TextButton(stringResource(R.string.skip_numbers), {
                    onChange(answers.copy(watts = "", before = "", after = "", days = ""))
                })
            }
        }
        if (!answers.nothingChanged && !answers.unsure) {
            TextButton(stringResource(R.string.inv_nothing_changed), onClick = {
                onChange(ChangeAnswers(nothingChanged = true, morePeople = false, newAppliance = false, moreHours = false))
            })
            TextButton(stringResource(R.string.inv_not_sure), onClick = { onChange(ChangeAnswers(unsure = true)) })
        }
        if (answers.nothingChanged) {
            BasicText(stringResource(R.string.inv_nothing_recorded), Modifier.padding(top = 10.dp), Look.Note)
        }
        if (answers.unsure) {
            BasicText(stringResource(R.string.inv_unsure_recorded), Modifier.padding(top = 10.dp), Look.Note)
        }
        if (answers != ChangeAnswers()) {
            TextButton(stringResource(R.string.inv_clear_changes), onClick = { onChange(ChangeAnswers()) })
        }
    }
}

// ── Step 5: Diagnosis ──

@Composable
private fun DiagnosisStep(
    result: InvestigationResult?, computing: Boolean, error: String?,
    onRetry: () -> Unit, onNext: () -> Unit, onBack: () -> Unit,
    answers: ChangeAnswers, normalTests: Int
) {
    Page(bottom = {
        Actions(
            if (error != null) stringResource(R.string.inv_try_again) else stringResource(R.string.inv_see_action),
            result != null || error != null,
            onBack, stringResource(R.string.back),
            if (error != null) onRetry else onNext
        )
    }) {
        if (computing) {
            BasicText(stringResource(R.string.inv_computing), style = Look.Title)
            BasicText(stringResource(R.string.inv_computing_note), Modifier.padding(top = 4.dp), Look.Body)
            return@Page
        }
        if (error != null) {
            BasicText(stringResource(R.string.inv_error_title), style = Look.Title.copy(color = Look.Lamp))
            BasicText(error, Modifier.padding(top = 4.dp), Look.Body)
            BasicText(stringResource(R.string.inv_error_tap_retry), Modifier.padding(top = 16.dp), Look.Note)
            return@Page
        }
        if (result == null) {
            BasicText(stringResource(R.string.inv_no_result), style = Look.Title)
            BasicText(stringResource(R.string.inv_no_result_note), Modifier.padding(top = 4.dp), Look.Body)
            return@Page
        }

        StepTitle(InvStep.DIAGNOSIS)
        BasicText(stringResource(R.string.inv_diagnosis_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        // Days breakdown
        if (result.extraDaysKWh != null && result.current != null && result.previous != null) {
            val cur = result.current
            val prev = result.previous
            Heading(R.string.inv_days_breakdown)
            Fact(stringResource(R.string.inv_prior_period),
                "${prev.days} ${stringResource(R.string.inv_days)} (${showDate(prev.from)} – ${showDate(prev.to)})")
            Fact(stringResource(R.string.inv_current_period),
                "${cur.days} ${stringResource(R.string.inv_days)} (${showDate(cur.from)} – ${showDate(cur.to)})")
            Fact(stringResource(R.string.inv_prior_daily),
                "${prev.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
            Fact(stringResource(R.string.inv_current_daily),
                "${cur.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
            Fact(stringResource(R.string.total_change), "${(cur.kWh - prev.kWh).short(2)} kWh", true)
            Fact(stringResource(R.string.days_effect), "${result.extraDaysKWh.short(2)} kWh")
            result.paceChangeKWh?.let { Fact(stringResource(R.string.pace_effect), "${it.short(2)} kWh") }
        } else if (result.current != null) {
            val cur = result.current
            Fact(stringResource(R.string.inv_current_period),
                "${cur.days} ${stringResource(R.string.inv_days)} (${showDate(cur.from)} – ${showDate(cur.to)})")
            Fact(stringResource(R.string.inv_current_daily),
                "${cur.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
        }

        val matches = result.billCheck?.right?.filterIsInstance<Line.Own>().orEmpty()
        for (match in matches) {
            val reading = match.reading ?: continue
            Hint(stringResource(R.string.meter_comparison, showDate(reading.date),
                reading.kwh.toPlainString(), match.billed?.toPlainString().orEmpty()))
        }
        if (normalTests > 0) Hint(stringResource(R.string.normal_screening))
        // Findings
        Heading(R.string.inv_findings)
        for (finding in result.findings) FindingCard(finding)
        // The plain answer always ends with three ways to cut the bill.
        Heading(R.string.inv_tips_title)
        BasicText(stringResource(R.string.tip_one), Modifier.padding(vertical = 6.dp), Look.Body)
        BasicText(stringResource(R.string.tip_two), Modifier.padding(bottom = 6.dp), Look.Body)
        BasicText(stringResource(R.string.tip_three), Modifier.padding(bottom = 10.dp), Look.Body)
        Rule()
        if (answers.morePeople == true) Hint(stringResource(R.string.people_note))
        if (answers.estimating && !answers.hasNumbers) Hint(stringResource(R.string.no_estimate))
    }
}

@Composable
private fun FindingCard(finding: InvestigationFinding) {
    val color = when (finding.cause) {
        Cause.BILL_DISCREPANCY, Cause.METER_SCREENING -> Look.Lamp
        else -> Look.Ink
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        val certainty = when (finding.confidence) {
            Confidence.OBSERVED -> R.string.observed
            Confidence.POSSIBLE -> R.string.possible
            Confidence.UNKNOWN -> R.string.unknown_fact
        }
        BasicText(stringResource(certainty), style = Look.Note)
        BasicText(causeLabel(finding.cause), style = Look.Label.copy(color = color))
        BasicText(finding.evidence, Modifier.padding(top = 4.dp), Look.Body)
        if (finding.limitation.isNotBlank()) {
            BasicText(finding.limitation, Modifier.padding(top = 3.dp), Look.Note)
        }
    }
    Rule()
}

// ── Step 6: Next Action ──

@Composable
private fun ActionStep(
    result: InvestigationResult?, onRestart: () -> Unit, onBack: () -> Unit, canWrite: Boolean, write: () -> Unit
) {
    Page(bottom = {
        Actions(stringResource(R.string.home_return), true, onBack, stringResource(R.string.back), onRestart)
    }) {
        StepTitle(InvStep.ACTION)
        BasicText(stringResource(R.string.inv_action_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        if (result == null) {
            Hint(stringResource(R.string.inv_computing))
            return@Page
        }
        if (result.findings.isEmpty()) {
            BasicText(stringResource(R.string.inv_no_action), Modifier.padding(vertical = 12.dp), Look.Body)
            return@Page
        }

        // Primary action
        val primary = result.findings.firstOrNull()
        if (primary != null) {
            Heading(R.string.inv_action_primary)
            BasicText(actionLabel(result.nextAction), Modifier.padding(top = 4.dp),
                Look.Title.copy(color = Look.Ink, fontSize = 20.sp))
            BasicText(primary.evidence, Modifier.padding(top = 6.dp), Look.Body)
            if (primary.limitation.isNotBlank()) {
                BasicText(primary.limitation, Modifier.padding(top = 4.dp), Look.Note)
            }
            val spoken = mutableListOf<String>()
            spoken += actionLabel(result.nextAction)
            for (f in result.findings) spoken += f.evidence
            SpeakButton(spoken.joinToString(". "))
        }

        // Other findings
        if (result.nextAction == NextAction.COMPARE_DAILY_USE) Hint(stringResource(R.string.daily_trial))
        if (canWrite) {
            Hint(stringResource(R.string.inv_review_before_complaint))
            BlockButton(stringResource(R.string.letter_title), write, Modifier.fillMaxWidth())
        }
        if (result.findings.size > 1) {
            Heading(R.string.inv_action_other)
            for (finding in result.findings.drop(1)) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    BasicText(actionLabel(finding.action), style = Look.Label)
                    BasicText(finding.evidence, Modifier.padding(top = 2.dp), Look.Note)
                    BasicText(finding.limitation, Modifier.padding(top = 2.dp), Look.Note)
                }
                Rule()
            }
        }

    }
}

// ── Cause and action labels ──

@Composable
private fun causeLabel(cause: Cause): String {
    val id = when (cause) {
        Cause.CONSUMPTION -> R.string.inv_cause_consumption
        Cause.LONGER_PERIOD -> R.string.inv_cause_longer
        Cause.TARIFF_CHANGE -> R.string.inv_cause_tariff
        Cause.ARREARS -> R.string.inv_cause_arrears
        Cause.ADDITIONAL_CHARGES -> R.string.inv_cause_charges
        Cause.BILL_DISCREPANCY -> R.string.inv_cause_discrepancy
        Cause.METER_SCREENING -> R.string.inv_cause_meter
        Cause.HOUSEHOLD_CHANGE -> R.string.inv_cause_household
        Cause.INSUFFICIENT_EVIDENCE -> R.string.inv_cause_insufficient
        Cause.STABLE -> R.string.inv_cause_stable
    }
    return stringResource(id)
}

@Composable
private fun actionLabel(action: NextAction): String {
    val id = when (action) {
        NextAction.VERIFY_READING -> R.string.inv_action_verify
        NextAction.CHECK_RECEIPT -> R.string.inv_action_receipt
        NextAction.CHECK_TARIFF -> R.string.inv_action_tariff
        NextAction.REPEAT_TEST -> R.string.inv_action_repeat
        NextAction.COMPARE_DAILY_USE -> R.string.inv_action_compare
        NextAction.ADD_PREVIOUS_BILL -> R.string.inv_action_add_bill
        NextAction.CONFIRM_METER -> R.string.inv_action_confirm
        NextAction.COMPLETE_BILL -> R.string.inv_action_complete
        NextAction.REVIEW_CHARGES -> R.string.inv_action_review
        NextAction.MONITOR -> R.string.inv_action_monitor
    }
    return stringResource(id)
}
