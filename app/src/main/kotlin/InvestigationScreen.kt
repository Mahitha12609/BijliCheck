package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.Note
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.meter.MeterDetails
import bijlicheck.vision.meter.MeterLabel
import bijlicheck.vision.meter.Subject
import bijlicheck.vision.meter.meterRecord
import bijlicheck.vision.meter.parseReading
import bijlicheck.vision.meter.recogniseMeter
import bijlicheck.vision.records.BillPeriod
import bijlicheck.vision.records.Cause
import bijlicheck.vision.records.Confidence
import bijlicheck.vision.records.InvestigationFinding
import bijlicheck.vision.records.InvestigationInput
import bijlicheck.vision.records.InvestigationResult
import bijlicheck.vision.records.MeterReading
import bijlicheck.vision.records.NextAction
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.SavedRecords
import bijlicheck.vision.records.SavedTest
import bijlicheck.vision.records.UsageChange
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.records.investigate
import bijlicheck.vision.records.meterKey
import bijlicheck.vision.records.ownReadings
import bijlicheck.vision.text.openPhoto
import bijlicheck.vision.text.readText
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.Properties
import kotlin.coroutines.cancellation.CancellationException

// ── Step tracking ──

private enum class InvStep { CURRENT_BILL, PRIOR_BILL, READINGS, CHANGES, DIAGNOSIS, ACTION }

private typealias Answer = Boolean?

private data class ChangeAnswers(
    val morePeople: Answer = null,
    val newAppliance: Answer = null,
    val applianceName: String = "",
    val moreHours: Answer = null,
    val nothingChanged: Boolean = false,
    val unsure: Boolean = false
) {
    val untouched get() = morePeople == null && newAppliance == null && moreHours == null && !nothingChanged && !unsure
}

// ── Entry composable ──

@Composable
fun InvestigationEntry(
    store: CaptureStore,
    tabs: @Composable () -> Unit,
    onClose: () -> Unit,
    say: (Int) -> Unit
) {
    var step by rememberSaveable { mutableStateOf(InvStep.CURRENT_BILL) }
    var currentBill by rememberSaveable { mutableStateOf<SavedBill?>(null) }
    var priorBill by rememberSaveable { mutableStateOf<SavedBill?>(null) }
    var readingIds by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var changes by rememberSaveable { mutableStateOf(ChangeAnswers()) }
    var result by rememberSaveable { mutableStateOf<InvestigationResult?>(null) }
    var allSaved by remember { mutableStateOf<Saved?>(null) }
    var computing by rememberSaveable { mutableStateOf(false) }

    val records = store.records
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        allSaved = withContext(Dispatchers.IO) {
            Saved(records.readings(), records.bills(), records.tests(), records.letters(), records.appliances())
        }
    }

    fun runInvestigation() {
        val cur = currentBill ?: return
        val all = allSaved ?: return
        val readings = all.readings.filter { it.id in readingIds && !it.leftOut }
        val prior = priorBill?.let { listOf(it) } ?: emptyList()
        val usageChanges = buildList {
            if (changes.newAppliance == true && changes.applianceName.isNotBlank()) {
                add(UsageChange(changes.applianceName.trim(), BigDecimal(1000), BigDecimal.ZERO, BigDecimal(2), 30))
            }
            if (changes.moreHours == true) {
                add(UsageChange("General use", BigDecimal(500), BigDecimal(4), BigDecimal(6), 30))
            }
        }
        computing = true
        scope.launch(Dispatchers.Default) {
            val computed = investigate(InvestigationInput(cur, prior, readings, all.tests, usageChanges))
            withContext(Dispatchers.Main) {
                result = computed
                computing = false
            }
        }
    }

    fun back() {
        when (step) {
            InvStep.CURRENT_BILL -> onClose()
            InvStep.PRIOR_BILL -> step = InvStep.CURRENT_BILL
            InvStep.READINGS -> step = InvStep.PRIOR_BILL
            InvStep.CHANGES -> { step = InvStep.READINGS; result = null }
            InvStep.DIAGNOSIS -> step = InvStep.CHANGES
            InvStep.ACTION -> step = InvStep.DIAGNOSIS
        }
    }
    BackHandler(onBack = ::back)

    when (step) {
        InvStep.CURRENT_BILL -> CurrentBillStep(
            allSaved, currentBill, { currentBill = it }, { step = InvStep.PRIOR_BILL }, ::back, tabs
        )
        InvStep.PRIOR_BILL -> PriorBillStep(
            allSaved, currentBill, priorBill, { priorBill = it },
            { step = InvStep.READINGS; if (priorBill == null) runInvestigation() },
            ::back
        )
        InvStep.READINGS -> ReadingStep(
            allSaved, currentBill, readingIds, { readingIds = it },
            store, { step = InvStep.CHANGES }, ::back, say
        )
        InvStep.CHANGES -> ChangesStep(changes, { changes = it }, {
            step = InvStep.DIAGNOSIS
            if (result == null && !computing) runInvestigation()
            else if (computing) { /* result will update via state */ }
        }, ::back)
        InvStep.DIAGNOSIS -> DiagnosisStep(
            result, computing, { step = InvStep.ACTION }, ::back, currentBill
        )
        InvStep.ACTION -> ActionStep(result, currentBill, {
            step = InvStep.CURRENT_BILL
            currentBill = null; priorBill = null; readingIds = emptySet()
            changes = ChangeAnswers(); result = null
        }, ::back)
    }
}

// ── Step 1: Current Bill ──

@Composable
private fun CurrentBillStep(
    all: Saved?, current: SavedBill?,
    onChange: (SavedBill) -> Unit, onNext: () -> Unit, onBack: () -> Unit,
    tabs: @Composable () -> Unit
) {
    val bills = all?.bills.orEmpty()
    Page(
        top = { Tabs(tabs) },
        bottom = {
            Actions(stringResource(R.string.inv_continue), current != null, onBack, stringResource(R.string.back), onNext)
        }
    ) {
        BasicText(stringResource(R.string.inv_title), style = Look.Title)
        BasicText(stringResource(R.string.inv_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        if (bills.isEmpty()) {
            BasicText(stringResource(R.string.inv_no_bills), Modifier.padding(vertical = 12.dp), Look.Body)
            Hint(stringResource(R.string.inv_no_bills_note))
        } else {
            Heading(R.string.inv_step_current)
            BasicText(stringResource(R.string.inv_pick_bill), Modifier.padding(bottom = 8.dp), Look.Note)
            Rule()
            for (bill in bills) {
                val picked = bill.id == current?.id
                BillRow(bill, picked) { onChange(bill) }
            }
        }
        if (current != null) {
            Heading(R.string.inv_selected_bill)
            BillSummary(current)
            TextButton(stringResource(R.string.inv_change_bill), onClick = { onChange(current) })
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
            Fact(stringResource(R.string.field_payable), "₹${it.setScale(0, RoundingMode.HALF_UP).toPlainString()}")
        }
        entry.text[BillField.METER]?.let { Fact(stringResource(R.string.meter_number), it) }
    }
}

@Composable
private fun BillRow(bill: SavedBill, picked: Boolean, onClick: () -> Unit) {
    val entry = bill.entry
    val amount = entry.number(BillField.PAYABLE)?.setScale(0, RoundingMode.HALF_UP)?.toPlainString().orEmpty()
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
    all: Saved?, current: SavedBill?, prior: SavedBill?,
    onChange: (SavedBill?) -> Unit, onNext: () -> Unit, onBack: () -> Unit
) {
    val bills = all?.bills.orEmpty()
    val eligible = remember(current, bills) {
        if (current == null) emptyList()
        else bills.filter {
            it.id != current.id && it.entry.meterKey == current.entry.meterKey &&
                it.entry.utility == current.entry.utility
        }.mapNotNull { saved ->
            val from = current.entry.date(BillField.FROM) ?: return@mapNotNull null
            val to = saved.entry.date(BillField.TO) ?: return@mapNotNull null
            if (to <= from) saved else null
        }
    }

    Page(bottom = {
        Actions(stringResource(R.string.inv_continue), true, onBack, stringResource(R.string.back), onNext)
    }) {
        BasicText(stringResource(R.string.inv_step_prior), style = Look.Title)
        BasicText(stringResource(R.string.inv_prior_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        val noneChosen = prior == null
        Column(
            Modifier.fillMaxWidth()
                .background(if (noneChosen) Look.Lcd else Color.Transparent)
                .clickable(role = Role.RadioButton) { onChange(null) }
                .semantics { selected = noneChosen }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            BasicText(stringResource(R.string.inv_prior_none), style = if (noneChosen) Look.Label else Look.Body)
        }
        Rule()

        if (eligible.isEmpty() && current != null) {
            BasicText(stringResource(R.string.inv_prior_none_found), Modifier.padding(top = 10.dp), Look.Note)
        }

        for (bill in eligible) {
            val picked = bill.id == prior?.id
            BillRow(bill, picked) { onChange(bill) }
        }
    }
}

// ── Step 3: Meter Readings ──

@Composable
private fun ReadingStep(
    all: Saved?, current: SavedBill?, readingIds: Set<String>,
    onChange: (Set<String>) -> Unit, store: CaptureStore,
    onNext: () -> Unit, onBack: () -> Unit, say: (Int) -> Unit
) {
    var takingPhoto by rememberSaveable { mutableStateOf(false) }
    var reviewingPhoto by rememberSaveable { mutableStateOf<Shot?>(null) }
    var manualEntry by rememberSaveable { mutableStateOf(false) }

    if (takingPhoto) {
        val shot = reviewingPhoto
        if (shot == null) {
            Viewfinder(
                Mode.PHOTO, R.string.hint_photo,
                { enabled -> StepName(R.string.inv_step_readings) },
                store, { reviewingPhoto = it }, say
            )
        } else {
            QuickMeterSave(shot, store, { id ->
                onChange(readingIds + id)
                reviewingPhoto = null
                takingPhoto = false
            }, {
                File(shot.path).delete()
                reviewingPhoto = null
            }, say)
        }
        return
    }

    if (manualEntry) {
        ManualReadingEntry(current, { id ->
            onChange(readingIds + id)
            manualEntry = false
        }, { manualEntry = false })
        return
    }

    val readings = remember(all, current) {
        all?.readings.orEmpty().filter { !it.leftOut && it.serial != null &&
            current?.entry?.meterKey != null &&
            it.serial.meterKey() == current.entry.meterKey }
    }

    Page(bottom = {
        Actions(stringResource(R.string.inv_continue), true, onBack, stringResource(R.string.back), onNext)
    }) {
        BasicText(stringResource(R.string.inv_step_readings), style = Look.Title)
        BasicText(stringResource(R.string.inv_readings_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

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
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        BasicText(showDate(reading.at.indiaDate()), style = if (picked) Look.Label else Look.Body)
                        BasicText("${reading.kwh.stripTrailingZeros().toPlainString()} kWh", style = Look.Digits)
                    }
                }
                Rule()
            }
        }

        TextButton(stringResource(R.string.inv_photo_reading), onClick = { takingPhoto = true })
        TextButton(stringResource(R.string.inv_type_reading), onClick = { manualEntry = true })
    }
}

/** Takes a photo, saves it as a meter record, and returns the record ID. */
@Composable
private fun QuickMeterSave(
    shot: Shot, store: CaptureStore,
    onSaved: (String) -> Unit, onRetake: () -> Unit, say: (Int) -> Unit
) {
    val context = LocalContext.current
    val photo = File(shot.path)
    var label by remember(photo) { mutableStateOf<MeterLabel?>(null) }
    var kwh by rememberSaveable { mutableStateOf("") }
    var serial by rememberSaveable { mutableStateOf("") }
    var pulses by rememberSaveable { mutableStateOf("") }
    var filled by rememberSaveable { mutableStateOf(false) }
    val undated = shot.gallery && shot.at == null
    var day by rememberSaveable { mutableStateOf("") }
    val typedDay = pastDay(day, Instant.now())

    LaunchedEffect(photo) {
        label = try { recogniseMeter(photo) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { MeterLabel(Subject.UNCLEAR) }
    }
    LaunchedEffect(label) {
        if (label != null && !filled) {
            kwh = label!!.details.kwh?.toPlainString().orEmpty()
            serial = label!!.details.serial.orEmpty()
            pulses = label!!.details.impPerKwh?.toString().orEmpty()
            filled = true
        }
    }

    BackHandler(onBack = onRetake)
    val kwhOk = kwh.isBlank() || parseReading(kwh) != null
    val canSave = kwhOk && (!undated || typedDay != null)

    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
            BasicText(stringResource(R.string.meter_title), style = Look.Title)
            BasicText(stringResource(R.string.meter_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
            Rule()
            if (undated) DayEntry(R.string.photo_day, R.string.photo_day_note, day) { day = it }
            Entry(stringResource(R.string.reading), kwh, { kwh = it }, KeyboardType.Decimal,
                kwh.isNotBlank() && parseReading(kwh) == null)
        }
        Rule()
        Actions(stringResource(R.string.save_meter), canSave, onRetake, stringResource(again(shot.gallery))) {
            try {
                val record = meterRecord(label, MeterDetails(
                    serial.trim().uppercase().ifEmpty { null }, null, null, null, parseReading(kwh)
                ))
                if (shot.gallery) record.setProperty("photo.dateFrom", if (undated) "user" else "file")
                store.keep(photo, record, if (shot.gallery) shot.at ?: typedDay?.let { onDay(it, Instant.now()) } else null)
                say(R.string.saved)
                // Find the saved meter record ID
                val meterFiles = store.records.file("").parentFile?.listFiles()
                    .orEmpty().filter { it.name.startsWith("meter-") && it.extension == "properties" }
                    .maxByOrNull { it.lastModified() }
                onSaved(meterFiles?.nameWithoutExtension ?: "meter-${System.currentTimeMillis()}")
            } catch (_: Exception) { say(R.string.error_capture) }
        }
    }
}

@Composable
private fun ManualReadingEntry(current: SavedBill?, onDone: (String) -> Unit, onBack: () -> Unit) {
    var kwh by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val from = current?.entry?.date(BillField.FROM)
    val to = current?.entry?.date(BillField.TO)

    Page(bottom = {
        Actions(stringResource(R.string.inv_add_reading),
            kwh.isNotBlank() && parseReading(kwh) != null && day.isNotBlank(),
            onBack, stringResource(R.string.back)) {
            tried = true
            if (kwh.isNotBlank() && parseReading(kwh) != null && day.isNotBlank()) {
                onDone("manual-${System.currentTimeMillis()}")
            }
        }
    }) {
        BasicText(stringResource(R.string.inv_type_reading), style = Look.Title)
        BasicText(stringResource(R.string.inv_type_reading_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        Needed(R.string.reading, kwh, { kwh = it }, KeyboardType.Decimal,
            kwh.isNotBlank() && parseReading(kwh) == null, tried, R.string.reading_check, R.string.pulses_wrong)
        DayEntry(R.string.photo_day, R.string.photo_day_note, day) { day = it }
        if (from != null && to != null) {
            Hint(stringResource(R.string.inv_reading_dates, showDate(from), showDate(to)))
        }
    }
}

// ── Step 4: Household Changes ──

@Composable
private fun ChangesStep(
    answers: ChangeAnswers, onChange: (ChangeAnswers) -> Unit,
    onNext: () -> Unit, onBack: () -> Unit
) {
    Page(bottom = {
        Actions(stringResource(R.string.inv_see_diagnosis), true, onBack, stringResource(R.string.back), onNext)
    }) {
        BasicText(stringResource(R.string.inv_step_changes), style = Look.Title)
        BasicText(stringResource(R.string.inv_changes_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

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
        if (answers.newAppliance == true) {
            Entry(stringResource(R.string.inv_appliance_what), answers.applianceName,
                { onChange(answers.copy(applianceName = it)) }, KeyboardType.Text,
                blank = stringResource(R.string.name_example))
        }

        // More hours
        Choice(R.string.inv_change_hours,
            listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no),
                null to stringResource(R.string.inv_not_sure)),
            answers.moreHours, false
        ) { onChange(answers.copy(moreHours = it, nothingChanged = false, unsure = false)) }

        Rule()

        // Quick options
        if (!answers.nothingChanged && !answers.unsure) {
            TextButton(stringResource(R.string.inv_nothing_changed), onClick = {
                onChange(answers.copy(nothingChanged = true, unsure = false,
                    morePeople = false, newAppliance = false, moreHours = false))
            })
            TextButton(stringResource(R.string.inv_not_sure), onClick = {
                onChange(answers.copy(unsure = true, nothingChanged = false,
                    morePeople = null, newAppliance = null, moreHours = null))
            })
        }

        if (answers.nothingChanged) {
            BasicText(stringResource(R.string.inv_nothing_recorded), Modifier.padding(top = 10.dp), Look.Note)
        }
        if (answers.unsure) {
            BasicText(stringResource(R.string.inv_unsure_recorded), Modifier.padding(top = 10.dp), Look.Note)
        }
        if (!answers.untouched) {
            TextButton(stringResource(R.string.inv_clear_changes), onClick = { onChange(ChangeAnswers()) })
        }
    }
}

// ── Step 5: Diagnosis ──

@Composable
private fun DiagnosisStep(
    result: InvestigationResult?, computing: Boolean, onNext: () -> Unit, onBack: () -> Unit,
    current: SavedBill?
) {
    Page(bottom = {
        Actions(stringResource(R.string.inv_see_action), result != null && !computing,
            onBack, stringResource(R.string.back), onNext)
    }) {
        if (computing) {
            BasicText(stringResource(R.string.inv_computing), style = Look.Title)
            BasicText(stringResource(R.string.inv_computing_note), Modifier.padding(top = 4.dp), Look.Body)
            return@Page
        }
        if (result == null) {
            BasicText(stringResource(R.string.inv_no_result), style = Look.Title)
            BasicText(stringResource(R.string.inv_no_result_note), Modifier.padding(top = 4.dp), Look.Body)
            return@Page
        }

        BasicText(stringResource(R.string.inv_step_diagnosis), style = Look.Title)
        BasicText(stringResource(R.string.inv_diagnosis_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        // Days breakdown
        if (result.extraDaysKWh != null && result.current != null && result.previous != null) {
            val cur = result.current!!
            val prev = result.previous!!
            Heading(R.string.inv_days_breakdown)
            Fact(stringResource(R.string.inv_prior_period),
                "${prev.days} ${stringResource(R.string.inv_days)} (${showDate(prev.from)} – ${showDate(prev.to)})")
            Fact(stringResource(R.string.inv_current_period),
                "${cur.days} ${stringResource(R.string.inv_days)} (${showDate(cur.from)} – ${showDate(cur.to)})")
            Fact(stringResource(R.string.inv_prior_daily),
                "${prev.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
            Fact(stringResource(R.string.inv_current_daily),
                "${cur.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
            val extra = result.extraDaysKWh!!.setScale(1, RoundingMode.HALF_UP)
            if (extra.signum() > 0) {
                Fact(stringResource(R.string.inv_extra_days), "${extra.toPlainString()} kWh", large = true)
            }
            result.paceChangeKWh?.let { pace ->
                val p = pace.setScale(1, RoundingMode.HALF_UP)
                if (p.signum() > 0) {
                    Fact(stringResource(R.string.inv_pace_change), "${p.toPlainString()} kWh", large = true)
                }
            }
        } else if (result.current != null) {
            val cur = result.current!!
            Fact(stringResource(R.string.inv_current_period),
                "${cur.days} ${stringResource(R.string.inv_days)} (${showDate(cur.from)} – ${showDate(cur.to)})")
            Fact(stringResource(R.string.inv_current_daily),
                "${cur.dailyKWh.setScale(2, RoundingMode.HALF_UP)} kWh/${stringResource(R.string.inv_day)}")
        }

        // Findings
        Heading(R.string.inv_findings)
        if (result.findings.isEmpty()) {
            BasicText(stringResource(R.string.inv_no_findings), Modifier.padding(vertical = 10.dp), Look.Note)
        }
        for ((n, finding) in result.findings.withIndex()) {
            FindingCard(finding)
        }

        // Confidence
        val hasObserved = result.findings.any { it.confidence == Confidence.OBSERVED }
        val hasUnknown = result.findings.any { it.confidence == Confidence.UNKNOWN }
        val confText = when {
            hasObserved && !hasUnknown -> stringResource(R.string.confidence_high)
            hasObserved -> stringResource(R.string.confidence_moderate)
            hasUnknown -> stringResource(R.string.confidence_low)
            else -> stringResource(R.string.confidence_moderate)
        }
        BasicText(confText, Modifier.padding(top = 14.dp), Look.Note)
    }
}

@Composable
private fun FindingCard(finding: InvestigationFinding) {
    val color = when (finding.cause) {
        Cause.BILL_DISCREPANCY, Cause.METER_SCREENING -> Look.Lamp
        else -> Look.Ink
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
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
    result: InvestigationResult?, current: SavedBill?,
    onRestart: () -> Unit, onBack: () -> Unit
) {
    Page(bottom = {
        Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton(stringResource(R.string.back), onBack)
            BlockButton(stringResource(R.string.inv_new_investigation), onRestart)
        }
    }) {
        BasicText(stringResource(R.string.inv_step_action), style = Look.Title)
        BasicText(stringResource(R.string.inv_action_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        if (result == null || result.findings.isEmpty()) {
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
        }

        // Other findings
        if (result.findings.size > 1) {
            Heading(R.string.inv_action_other)
            for (finding in result.findings.drop(1)) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    BasicText(actionLabel(finding.action), style = Look.Label)
                    BasicText(finding.evidence, Modifier.padding(top = 2.dp), Look.Note)
                }
                Rule()
            }
        }

        Hint(stringResource(R.string.inv_review_before_complaint))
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

// ── Utility ──

private fun periodOf(bill: SavedBill): BillPeriod? {
    val from = bill.entry.date(BillField.FROM) ?: return null
    val to = bill.entry.date(BillField.TO) ?: return null
    val days = java.time.temporal.ChronoUnit.DAYS.between(from, to)
    val units = bill.entry.number(BillField.UNITS) ?: return null
    val payable = bill.entry.number(BillField.PAYABLE) ?: return null
    if (days <= 0 || units.signum() < 0 || payable.signum() < 0) return null
    return BillPeriod(bill.id, from, to, days, units,
        units.divide(days.toBigDecimal(), 10, RoundingMode.HALF_UP), payable)
}
