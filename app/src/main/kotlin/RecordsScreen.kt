package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.billing.usage.Gap
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.records.HomeAppliance
import bijlicheck.vision.records.HomeUsage
import bijlicheck.vision.records.MeterReading
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.SavedLetter
import bijlicheck.vision.records.ReplacementRecord
import bijlicheck.vision.records.SavedRecords
import bijlicheck.vision.records.SavedTest
import bijlicheck.vision.records.Savings
import bijlicheck.vision.records.SavingBasis
import bijlicheck.vision.records.homeUsage
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.records.savings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import bijlicheck.vision.records.CopilotScreen
import java.time.format.DateTimeFormatter

/** Everything saved on the phone that these screens use. */
data class Saved(
    val readings: List<MeterReading> = emptyList(),
    val bills: List<SavedBill> = emptyList(),
    val tests: List<SavedTest> = emptyList(),
    val letters: List<SavedLetter> = emptyList(),
    val appliances: List<HomeAppliance> = emptyList(),
    val manual: List<MeterReading> = emptyList(),
    val replacements: List<ReplacementRecord> = emptyList()
)

internal enum class Screen { LIST, USAGE, SAVINGS, LETTER }

@Composable
internal fun Records(
    store: CaptureStore, tabs: @Composable () -> Unit, say: (Int) -> Unit,
    initial: Screen = Screen.LIST, onInvestigate: () -> Unit = {}
) {
    val records = store.records
    var screen by rememberSaveable { mutableStateOf(initial) }
    var letter by rememberSaveable { mutableStateOf<String?>(null) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    var prepaid by rememberSaveable { mutableStateOf(false) }
    var copilot by rememberSaveable { mutableStateOf(false) }
    var changes by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf<Saved?>(null) }
    LaunchedEffect(changes) {
        saved = withContext(Dispatchers.IO) {
            Saved(records.readings(), records.bills(), records.tests(), records.letters(), records.appliances(), records.manualReadings(), records.replacements())
        }
    }
    fun change(action: () -> Unit) {
        try {
            action()
            changes++
        } catch (_: IOException) {
            say(R.string.error_capture)
        }
    }
    if (replacing) {
        ReplacementEntry(store, say) { replacing = false }
        return
    }
    if (prepaid) {
        PrepaidEntry(store, say) { prepaid = false }
        return
    }
    if (copilot) {
        CopilotScreen(records, say) { copilot = false }
        return
    }
    BackHandler(screen != Screen.LIST) { screen = Screen.LIST }

    val now = remember(changes) { Instant.now() }
    val all = saved ?: return Page({}, { Tabs(tabs) }) {}
    val bill = all.bills.firstOrNull()?.entry
    when (screen) {
        Screen.LIST -> RecordList(
            all, now, tabs, { screen = Screen.USAGE }, { screen = Screen.SAVINGS }, onInvestigate,
            { replacing = true }, { prepaid = true }, { copilot = true }
        ) {
            letter = it
            screen = Screen.LETTER
        }
        Screen.USAGE -> UsagePage(remember(all) { homeUsage(all.readings, bill, now) }, { screen = Screen.LIST }, { replacing = true }) { reading ->
            change { records.leaveOut(reading.id, !reading.leftOut) }
        }
        Screen.SAVINGS -> SavingsPage(
            all.appliances, remember(all) { savings(all.appliances, all.readings, bill, now) }, { screen = Screen.LIST }
        ) { appliances -> change { records.keepAppliances(appliances) } }
        Screen.LETTER -> Letters(records, all, letter, { changes++ }, say) { screen = Screen.LIST }
    }
}

@Composable
internal fun Tabs(tabs: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 20.dp)) { tabs() }
    Rule()
}

@Composable
internal fun RecordList(
    all: Saved, now: Instant, tabs: @Composable () -> Unit, onUsage: () -> Unit, onSavings: () -> Unit, onInvestigate: () -> Unit,
    onReplacement: () -> Unit, onPrepaid: () -> Unit, onCopilot: () -> Unit, onLetter: (String?) -> Unit
) {
    Page({}, { Tabs(tabs) }) {
        BasicText(stringResource(R.string.records_title), style = Look.Title)
        BasicText(stringResource(R.string.records_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        LinkRow(stringResource(R.string.inv_records_link), stringResource(R.string.inv_records_desc), onInvestigate)
        LinkRow(stringResource(R.string.usage_title), stringResource(R.string.usage_about), onUsage)
        LinkRow(stringResource(R.string.savings_title), stringResource(R.string.savings_about), onSavings)
        LinkRow(stringResource(R.string.letter_title), stringResource(R.string.letter_about)) { onLetter(null) }
        LinkRow(stringResource(R.string.replacement_link), stringResource(R.string.replacement_about), onReplacement)
        LinkRow(stringResource(R.string.prepaid_link), stringResource(R.string.prepaid_about), onPrepaid)
        LinkRow(stringResource(R.string.copilot_link), stringResource(R.string.copilot_about), onCopilot)
        if (all.replacements.isEmpty()) Hint(stringResource(R.string.replacement_none)) else {
            Heading(R.string.replacement_heading)
            for (r in all.replacements) {
                BasicText(
                    stringResource(R.string.replacement_line, showDate(r.at.indiaDate()), r.oldSerial ?: "—", r.newSerial ?: "—"),
                    Modifier.padding(vertical = 6.dp), Look.Body
                )
                Fact(stringResource(R.string.replacement_readings), "${r.oldReading ?: "—"} → ${r.newReading ?: "—"}")
                if (r.informed != true) Hint(stringResource(R.string.replacement_uninformed))
            }
        }
        if (all.manual.isNotEmpty()) {
            Heading(R.string.typed)
            Hint(stringResource(R.string.manual_history))
            for (reading in all.manual.sortedByDescending { it.at }) {
                Fact("${reading.serial} · ${shortDate(reading.at.indiaDate())}", "${reading.kwh} kWh")
            }
        }
        if (all.letters.isEmpty()) return@Page
        Heading(R.string.letters_heading)
        for (letter in all.letters) {
            val tracking = letter.tracking
            val submitted = tracking.submitted
            val due = tracking.due(now.indiaDate())
            LinkRow(
                letter.subject,
                when {
                    tracking.closed -> stringResource(R.string.letter_solved)
                    due -> stringResource(R.string.letter_due, tracking.reference.orEmpty())
                    submitted != null -> stringResource(R.string.letter_sent, showDate(submitted), tracking.reference.orEmpty())
                    else -> stringResource(R.string.letter_unsent, showDate(letter.at.indiaDate()))
                },
                alarm = due
            ) { onLetter(letter.id) }
        }
    }
}

@Composable
internal fun LinkRow(title: String, note: String, onClick: () -> Unit) = LinkRow(title, note, false, onClick)

@Composable
private fun LinkRow(title: String, note: String, alarm: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp)) {
        BasicText(title, style = Look.Label.copy(textDecoration = TextDecoration.Underline))
        BasicText(note, Modifier.padding(top = 3.dp), Look.Note.copy(color = if (alarm) Look.Lamp else Look.Faded))
    }
    Rule()
}

internal fun BigDecimal.short(places: Int = 1): String {
    val number = setScale(places, RoundingMode.HALF_UP).stripTrailingZeros()
    return (if (number.scale() < 0) number.setScale(0) else number).toPlainString()
}

@Composable
private fun shortDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("d MMM", LocalConfiguration.current.locales[0]))

@Composable
internal fun UsagePage(usage: HomeUsage, onBack: () -> Unit, onReplacement: () -> Unit, onLeaveOut: (MeterReading) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    Page({ Row(Modifier.padding(20.dp, 12.dp)) { TextButton(stringResource(R.string.back), onBack) } }) {
        BasicText(stringResource(R.string.usage_title), style = Look.Title)
        val perDay = usage.perDay
        BasicText(
            stringResource(
                when {
                    usage.doubtful -> R.string.usage_doubtful
                    perDay == null -> R.string.usage_start
                    else -> R.string.usage_note
                }
            ),
            Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body.copy(color = if (usage.doubtful) Look.Lamp else Look.Ink)
        )
        if (perDay != null) {
            Rule()
            Fact(stringResource(R.string.units_a_day), perDay.short(), large = true)
            usage.weekChange?.let {
                val percent = it.abs().short(0)
                Fact(
                    stringResource(R.string.week_change),
                    if (it.signum() >= 0) stringResource(R.string.percent_more, percent) else stringResource(R.string.percent_less, percent)
                )
            }
        }
        usage.ahead?.let { ahead ->
            val ends = ahead.ends
            Fact(
                if (ends != null) stringResource(R.string.ahead_until, shortDate(ends)) else stringResource(R.string.ahead_month),
                stringResource(R.string.units, ahead.units.short(0))
            )
            if (ahead.low != null && ahead.high != null && ahead.low.short(0) != ahead.high.short(0)) {
                Fact(stringResource(R.string.ahead_range), "${ahead.low.short(0)}-${ahead.high.short(0)}")
            }
            ahead.money?.let { Fact(stringResource(R.string.before_tax), "₹" + it.short(0)) }
            usage.slab?.let { (units, date) -> Hint(stringResource(R.string.slab_alert, units, shortDate(date))) }
            Hint(stringResource(R.string.ahead_note))
        }
        if (usage.months.isNotEmpty()) {
            Heading(R.string.months_heading)
            for ((month, units) in usage.months) {
                val name = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", LocalConfiguration.current.locales[0]))
                Fact(name, stringResource(R.string.units, units.short(0)))
            }
        }
        if (usage.rows.isEmpty()) return@Page
        Heading(R.string.photos_heading)
        BasicText(stringResource(R.string.photos_note), Modifier.padding(vertical = 8.dp), Look.Note)
        TextButton(stringResource(R.string.replacement_link), onReplacement)
        Rule()
        for (row in usage.rows) {
            val reading = row.reading
            Column(Modifier.fillMaxWidth().clickable { chosen = if (chosen == reading.id) null else reading.id }.padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    BasicText(shortDate(reading.at.indiaDate()), style = Look.Body)
                    BasicText(
                        reading.kwh.toPlainString(),
                        style = Look.Digits.copy(textDecoration = if (reading.leftOut) TextDecoration.LineThrough else null)
                    )
                }
                val units = row.units
                val days = row.days
                val (note, problem) = when {
                    reading.leftOut -> stringResource(R.string.left_out) to false
                    row.gap == Gap.COUNTER_DECREASE -> stringResource(R.string.gap_lower) to true
                    row.gap != null -> stringResource(R.string.gap_other) to true
                    units != null && days != null -> stringResource(R.string.since_photo, units.short(), days.short()) to false
                    else -> stringResource(R.string.first_photo) to false
                }
                BasicText(note, style = Look.Note.copy(color = if (problem) Look.Lamp else Look.Faded))
                if (chosen == reading.id) {
                    TextButton(stringResource(if (reading.leftOut) R.string.use_again else R.string.leave_out), {
                        chosen = null
                        onLeaveOut(reading)
                    })
                }
            }
            Rule()
        }
    }
}

@Composable
internal fun SavingsPage(
    appliances: List<HomeAppliance>, plan: Savings?, onBack: () -> Unit, onChange: (List<HomeAppliance>) -> Unit
) {
    // The place of the appliance being edited. One past the end adds a new one.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(editing != null) { editing = null }
    val place = editing
    if (place != null) {
        ApplianceEditor(appliances.getOrNull(place), { editing = null }) { edited ->
            onChange(appliances.take(place) + listOfNotNull(edited) + appliances.drop(place + 1))
            editing = null
        }
        return
    }
    Page({
        Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton(stringResource(R.string.back), onBack)
            BlockButton(stringResource(R.string.add_appliance), { editing = appliances.size })
        }
    }) {
        BasicText(stringResource(R.string.savings_title), style = Look.Title)
        BasicText(
            when {
                plan == null -> stringResource(R.string.savings_start)
                plan.tooMuch -> stringResource(R.string.savings_too_much)
                plan.basis == SavingBasis.REST_OF_MONTH -> stringResource(R.string.basis_rest, plan.days)
                plan.basis == SavingBasis.LAST_BILL -> stringResource(R.string.basis_bill)
                else -> stringResource(R.string.basis_units)
            },
            Modifier.padding(top = 4.dp, bottom = 16.dp),
            Look.Body.copy(color = if (plan?.tooMuch == true) Look.Lamp else Look.Ink)
        )
        if (plan == null) return@Page
        Rule()
        // A saving that comes to nothing is still shown, so the list never looks as if one were lost.
        val order = if (plan.tooMuch) appliances.indices.map { it to null } else plan.ranked.map { it.appliance!! to it }
        for ((n, saving) in order) {
            val it = appliances[n]
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = n }.padding(vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    BasicText(it.name, Modifier.weight(1f), Look.Label.copy(textDecoration = TextDecoration.Underline))
                    if (saving != null) BasicText(amount(saving.rupees, saving.units), style = Look.Digits)
                }
                BasicText(
                    stringResource(R.string.appliance_line, it.watts.short(0), it.hours.short(2), it.target.short(2)),
                    Modifier.padding(top = 3.dp), Look.Note
                )
            }
            Rule()
        }
        plan.together?.let { Fact(stringResource(R.string.together), amount(it.rupees, it.units)) }
        if (!plan.tooMuch) Hint(stringResource(if (plan.basis == SavingBasis.UNITS_ONLY) R.string.units_hint else R.string.savings_hint))
    }
}

@Composable
private fun amount(rupees: BigDecimal?, units: BigDecimal) =
    if (rupees != null) "₹" + rupees.setScale(0, RoundingMode.DOWN).toPlainString() else stringResource(R.string.units, units.short())

/** Null if any line is missing or cannot be right. */
internal fun appliance(name: String, watts: String, hours: String, target: String): HomeAppliance? {
    val power = wattsOf(watts) ?: return null
    val now = hoursOf(hours)?.takeIf { it.signum() > 0 } ?: return null
    val then = hoursOf(target)?.takeIf { it < now } ?: return null
    return if (name.isBlank()) null else HomeAppliance(name.trim(), power, now, then)
}

private fun wattsOf(text: String) = text.trim().toBigDecimalOrNull()?.takeIf { it in BigDecimal.ONE..BigDecimal(10_000) }
private fun hoursOf(text: String) = text.trim().toBigDecimalOrNull()?.takeIf { it in BigDecimal.ZERO..BigDecimal(24) }

/** [onDone] gets null when the user takes the appliance off the list. */
@Composable
internal fun ApplianceEditor(old: HomeAppliance?, onBack: () -> Unit, onDone: (HomeAppliance?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var watts by rememberSaveable { mutableStateOf(old?.watts?.toPlainString().orEmpty()) }
    var hours by rememberSaveable { mutableStateOf(old?.hours?.toPlainString().orEmpty()) }
    var target by rememberSaveable { mutableStateOf(old?.target?.toPlainString().orEmpty()) }
    var tried by rememberSaveable { mutableStateOf(false) }
    Page({
        Actions(stringResource(R.string.done), true, onBack, stringResource(R.string.back)) {
            tried = true
            appliance(name, watts, hours, target)?.let(onDone)
        }
    }) {
        BasicText(stringResource(R.string.appliance_heading), style = Look.Title)
        BasicText(stringResource(R.string.appliance_help), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()
        val now = hoursOf(hours)
        Needed(R.string.appliance_name, name, { name = it }, KeyboardType.Text, false, tried, R.string.name_example, R.string.needed)
        Needed(
            R.string.watts, watts, { watts = it }, KeyboardType.Decimal, watts.isNotBlank() && wattsOf(watts) == null, tried,
            R.string.watts_example, R.string.power_wrong
        )
        Needed(
            R.string.hours_now, hours, { hours = it }, KeyboardType.Decimal,
            hours.isNotBlank() && (now == null || now.signum() == 0), tried, R.string.hours_example, R.string.hours_wrong
        )
        Needed(
            R.string.hours_then, target, { target = it }, KeyboardType.Decimal,
            target.isNotBlank() && hoursOf(target).let { it == null || (now != null && it >= now) }, tried,
            R.string.then_example, R.string.then_wrong
        )
        if (old != null) TextButton(stringResource(R.string.remove), { onDone(null) })
    }
}
