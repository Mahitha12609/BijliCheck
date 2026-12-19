package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.billing.xray.Check
import bijlicheck.billing.xray.Finding
import bijlicheck.billing.xray.Language
import bijlicheck.billing.xray.Status
import bijlicheck.billing.xray.title
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillPage
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.Note
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.bill.Suggestion
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.bill.billRecord
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.bill.parseNumber
import bijlicheck.vision.bill.readBillPage
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.bill.utilityFromPlace
import bijlicheck.vision.text.readBillText
import bijlicheck.app.TextButton
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.math.RoundingMode
import java.util.Properties
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun BillReview(shot: Shot, readings: () -> List<OwnReading>, onKeep: (Properties) -> Unit, onRetake: () -> Unit) {
    val photo = File(shot.path)
    val context = LocalContext.current
    var page by remember(photo) { mutableStateOf<BillPage?>(null) }
    var entry by rememberSaveable { mutableStateOf<BillEntry?>(null) }
    var checking by rememberSaveable { mutableStateOf(false) }
    var own by remember { mutableStateOf<List<OwnReading>?>(null) }
    var toCheck by remember(photo) { mutableStateOf<List<Suggestion>>(emptyList()) }
    LaunchedEffect(photo) {
        own = withContext(Dispatchers.IO) { readings() }
        val read = try {
            withContext(Dispatchers.Default) { readBillPage(readBillText(photo)) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            BillPage() // The user can still type the bill in.
        }
        page = read
        if (entry == null) {
            entry = BillEntry(read.values, read.utility,
                supply = if (read.utility == Utility.TGSPDCL && BillField.CATEGORY in read.values) Supply.HOME else null,
                actualReading = read.actualReading)
            toCheck = read.suggestions
        }
        // The company is only asked for when the page does not name it; the phone's place picks first.
        if (read.utility == null) {
            val place = withContext(Dispatchers.IO) { findPlace(context) }
            entry = entry?.takeIf { it.utility == null }?.let { it.copy(utility = utilityFromPlace(place)) }
        }
    }
    BackHandler { if (checking) checking = false else onRetake() }

    val filled = entry
    val saved = own
    // While a printed value one digit away from another still stands unconfirmed, no verdict is formed.
    if (filled != null && toCheck.isNotEmpty()) MisreadCheck(toCheck, {
        entry = filled.copy(text = filled.text + (it.field to it.correct))
        toCheck = toCheck - it
    }, { toCheck = toCheck - it })
    else if (checking && filled != null && saved != null) {
        val result = remember(filled, saved) { checkBill(filled, photo.name, saved) }
        BillOutcome(result, { checking = false }) { onKeep(billRecord(page, filled, result)) }
    } else {
        var expanded by rememberSaveable(photo.path) { mutableStateOf(false) }
        BillForm(filled, { entry = it }, onRetake, { checking = true }, shot.gallery, page) {
            AsyncImage(photo, stringResource(R.string.bill_expand),
                Modifier.fillMaxSize().clickable(role = Role.Button) { expanded = true }, contentScale = ContentScale.Fit)
        }
        if (expanded) FullBill(photo) { expanded = false }
    }
}

/** One or two printed figures look one digit off. Confirm them before any verdict is formed. */
@Composable
private fun MisreadCheck(
    suggestions: List<Suggestion>, onConfirm: (Suggestion) -> Unit, onKeepRead: (Suggestion) -> Unit
) {
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 22.dp)) {
            BasicText(
                stringResource(R.string.misread_title, suggestions.size), style = Look.Title.copy(color = Look.Lamp)
            )
            BasicText(stringResource(R.string.misread_note), Modifier.padding(top = 4.dp, bottom = 12.dp), Look.Body)
            Rule()
            for (suggestion in suggestions) {
                val name = fieldName(suggestion.field)
                BasicText(stringResource(R.string.misread_line, stringResource(name), suggestion.read, suggestion.correct),
                    Modifier.padding(vertical = 11.dp), Look.Body)
                Actions(stringResource(R.string.misread_confirm, suggestion.correct), true, { onKeepRead(suggestion) },
                    stringResource(R.string.misread_no, suggestion.read)) { onConfirm(suggestion) }
                Rule()
            }
        }
    }
}

/** The form labels of charge lines, for the misread question. */
internal fun fieldName(field: BillField): Int = when (field) {
    BillField.CUSTOMER -> R.string.field_customer
    BillField.FIXED -> R.string.field_fixed
    BillField.ENERGY -> R.string.field_energy
    BillField.WHEELING -> R.string.field_wheeling
    BillField.FUEL -> R.string.field_fuel
    BillField.TAXES -> R.string.field_taxes
    BillField.PP_TRUE_UP -> R.string.tg_true_up
    BillField.OTHER -> R.string.field_other
    BillField.ARREARS -> R.string.field_arrears
    BillField.CREDITS -> R.string.field_credits
    BillField.ROUNDING -> R.string.field_rounding
    BillField.PAYABLE -> R.string.field_payable
    else -> R.string.field_other
}

/** [entry] is null while the photo is still being read. */
@Composable
internal fun BillForm(
    entry: BillEntry?,
    onChange: (BillEntry) -> Unit,
    onRetake: () -> Unit,
    onCheck: () -> Unit,
    gallery: Boolean = false,
    page: BillPage? = null,
    photo: @Composable () -> Unit
) {
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding().imePadding()) {
        // The thumbnail always fits the complete bill. Tap it to inspect the original.
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val height = LocalConfiguration.current.screenHeightDp
        Box(Modifier.fillMaxWidth().height(if (typing) 64.dp else (height / 3).coerceIn(100, 340).dp).background(Look.Ink)) { photo() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
            BasicText(
                stringResource(if (entry == null) R.string.bill_reading_title else R.string.bill_check_title), style = Look.Title
            )
            BasicText(
                stringResource(if (entry == null) R.string.reading_note else R.string.bill_check_note),
                Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body
            )
            Hint(stringResource(R.string.bill_expand))
            if (entry != null) Details(entry, tried, onChange, page)
        }
        Rule()
        if (tried && entry?.ready == false) {
            BasicText(
                stringResource(R.string.still_needed), Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
                Look.Body.copy(color = Look.Lamp)
            )
        }
        Actions(stringResource(R.string.check_bill), entry != null, onRetake, stringResource(again(gallery))) {
            tried = true
            if (entry?.ready == true) onCheck()
        }
    }
}

// Number pads on some phones have no dash or minus.
private val TEXT_KEYBOARD = setOf(
    BillField.FROM, BillField.TO, BillField.METER, BillField.CATEGORY, BillField.PP_TRUE_UP, BillField.ROUNDING, BillField.FUEL, BillField.OTHER, BillField.ARREARS
)

private val CHARGE_FIELDS = setOf(BillField.CUSTOMER, BillField.WHEELING, BillField.FIXED,
    BillField.ENERGY, BillField.FUEL, BillField.TAXES, BillField.PP_TRUE_UP, BillField.OTHER,
    BillField.ARREARS, BillField.CREDITS, BillField.ROUNDING)

private val HOME_OR_SHOP = setOf(Supply.HOME, Supply.SHOP, null)

@Composable
private fun Details(entry: BillEntry, tried: Boolean, onChange: (BillEntry) -> Unit, page: BillPage?) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    @Composable
    fun Fields(vararg fields: Pair<BillField, Int>) {
        for ((field, name) in fields) {
            val missing = tried && entry.isMissing(field)
            val blank = when {
                missing -> R.string.needed
                field == BillField.FROM || field == BillField.TO -> R.string.date_form
                else -> R.string.not_on_bill
            }
            val text = entry.text[field].orEmpty()
            val source = when {
                entry.isWrong(field) -> R.string.bill_uncertain
                text == page?.derived?.get(field) -> R.string.derived_reading
                text.isBlank() && field in page?.uncertain.orEmpty() -> R.string.bill_uncertain
                text.isBlank() -> if (entry.isMissing(field)) R.string.needed else R.string.not_read
                text == page?.values?.get(field) -> R.string.bill_extracted
                else -> R.string.bill_edited
            }
            Entry(
                stringResource(name) + " · " + stringResource(source), text, {
                    onChange(entry.copy(text = entry.text + (field to it),
                        everyCharge = if (advanced && field in CHARGE_FIELDS) null else entry.everyCharge))
                },
                if (field in TEXT_KEYBOARD) KeyboardType.Text else KeyboardType.Decimal,
                entry.isWrong(field), stringResource(blank), if (missing) Look.Lamp else Look.Faded
            )
        }
    }

    // The reader names the company from the page; the picker appears only when it cannot.
    if (entry.utility == null) {
        Rule()
        Choice(R.string.company, Utility.entries.map { it to it.name }, entry.utility, tried) { chosen ->
            // Village homes have their own rate in UP only.
            val supply = entry.supply.takeUnless { it == Supply.VILLAGE && chosen == Utility.MSEDCL || it !in HOME_OR_SHOP && (chosen.andhra || chosen == Utility.TGSPDCL) }
            onChange(entry.copy(utility = chosen, supply = supply))
        }
    }
    if (entry.utility != null) {
        val maharashtra = entry.utility == Utility.MSEDCL
        if (entry.utility == Utility.TGSPDCL) {
            Hint(stringResource(R.string.tg_checks))
            Fields(BillField.CATEGORY to R.string.tg_category)
        }
        val supplies = if (entry.utility.andhra || entry.utility == Utility.TGSPDCL) {
            listOf(Supply.HOME to R.string.supply_home, Supply.SHOP to R.string.supply_shop)
        } else if (maharashtra) {
            listOf(Supply.HOME to R.string.supply_home, Supply.LOW_INCOME to R.string.supply_bpl, Supply.SHOP to R.string.supply_shop)
        } else {
            listOf(
                Supply.HOME to R.string.supply_city, Supply.VILLAGE to R.string.supply_village,
                Supply.LOW_INCOME to R.string.supply_lifeline, Supply.SHOP to R.string.supply_shop
            )
        }
        Choice(R.string.supply_for, supplies.map { it.first to stringResource(it.second) }, entry.supply, tried) {
            onChange(entry.copy(supply = it))
        }
        if (maharashtra) {
            Choice(
                R.string.supply, listOf(false to stringResource(R.string.one_phase), true to stringResource(R.string.three_phase)),
                entry.threePhase, tried
            ) { onChange(entry.copy(threePhase = it)) }
            YesNo(R.string.corporation, entry.corporationArea, tried) { onChange(entry.copy(corporationArea = it)) }
        }
    }
    Hint(stringResource(R.string.bill_load_help))
    Fields(BillField.LOAD to R.string.field_load)

    Heading(R.string.readings_heading)
    Choice(
        R.string.basis,
        listOf(true to stringResource(R.string.basis_actual), false to stringResource(R.string.basis_estimated)),
        entry.actualReading, tried
    ) { onChange(entry.copy(actualReading = it)) }
    Fields(
        BillField.METER to R.string.meter_number, BillField.FROM to R.string.field_from, BillField.TO to R.string.field_to,
        BillField.OPENING to R.string.field_opening, BillField.CLOSING to R.string.field_closing,
        BillField.MULTIPLIER to R.string.field_multiplier, BillField.UNITS to R.string.field_units
    )

    Fields(BillField.PAYABLE to R.string.field_payable)
    val invalidCharges = CHARGE_FIELDS.any(entry::isWrong)
    val show = advanced || invalidCharges
    LaunchedEffect(tried, entry.everyCharge) {
        if (tried && entry.everyCharge == null) advanced = true
    }
    TextButton(stringResource(if (show) R.string.bill_hide_charges else R.string.bill_show_charges),
        { advanced = !show }, Modifier.fillMaxWidth())
    if (show) {
        Heading(R.string.charges_heading)
        Fields(BillField.ENERGY to R.string.field_energy, BillField.FIXED to R.string.field_fixed,
            BillField.CUSTOMER to R.string.field_customer, BillField.TAXES to R.string.field_taxes)
        if (entry.utility == Utility.TGSPDCL || BillField.PP_TRUE_UP in entry.text)
            Fields(BillField.PP_TRUE_UP to R.string.tg_true_up)
        if (entry.utility?.andhra != true || BillField.WHEELING in entry.text)
            Fields(BillField.WHEELING to R.string.field_wheeling)
        Fields(BillField.FUEL to R.string.field_fuel, BillField.OTHER to R.string.field_other,
            BillField.ARREARS to R.string.field_arrears,
            BillField.CREDITS to if (entry.utility?.andhra == true) R.string.field_subsidy else R.string.field_credits,
            BillField.ROUNDING to R.string.field_rounding)
    } else {
        Hint(stringResource(R.string.bill_review_charges, CHARGE_FIELDS.count { !entry.text[it].isNullOrBlank() }))
    }
    if (show) {
        YesNo(R.string.every_charge, entry.everyCharge, tried) { onChange(entry.copy(everyCharge = it)) }
    } else {
        if (entry.everyCharge == null) {
            TextButton(stringResource(R.string.skip_charge_sum), { onChange(entry.copy(everyCharge = false)) })
        } else Hint(stringResource(if (entry.everyCharge == true) R.string.sum_enabled else R.string.sum_skipped))
    }
}

@Composable
internal fun Heading(@StringRes text: Int, color: Color = Look.Ink) {
    BasicText(stringResource(text), Modifier.padding(top = 26.dp, bottom = 8.dp).semantics { heading() }, Look.Label.copy(color = color))
    Rule()
}

@Composable
private fun YesNo(@StringRes name: Int, value: Boolean?, tried: Boolean, onChange: (Boolean) -> Unit) =
    Choice(name, listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no)), value, tried, onChange)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choice(@StringRes name: Int, options: List<Pair<T, String>>, value: T?, tried: Boolean, onChange: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        BasicText(stringResource(name), style = Look.Body.copy(color = if (tried && value == null) Look.Lamp else Look.Ink))
        FlowRow {
            for ((option, text) in options) {
                val chosen = option == value
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .background(if (chosen) Look.Lcd else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onChange(option) }
                        .semantics { selected = chosen }
                        .padding(horizontal = 14.dp),
                    Alignment.Center
                ) { BasicText(text, style = if (chosen) Look.Label else Look.Body) }
            }
        }
    }
    Rule()
}

@Composable
internal fun BillOutcome(result: BillResult, onChange: () -> Unit, onKeep: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 22.dp)) {
            val title = when {
                result.wrong.isNotEmpty() -> R.string.result_wrong
                result.ask.isNotEmpty() -> R.string.result_ask
                result.right.isNotEmpty() && result.unchecked.isNotEmpty() -> R.string.result_partial
                result.right.isNotEmpty() -> R.string.result_right
                else -> R.string.result_unchecked
            }
            BasicText(
                stringResource(title),
                style = Look.Title.copy(color = if (result.wrong.isNotEmpty()) Look.Lamp else Look.Ink)
            )
            BasicText(stringResource(R.string.result_counts, result.right.size, result.unchecked.size), style = Look.Label)
            BasicText(stringResource(R.string.result_note), Modifier.padding(top = 4.dp), Look.Body)
            for ((heading, lines) in listOf(
                R.string.group_wrong to result.wrong, R.string.group_ask to result.ask,
                R.string.group_right to result.right, R.string.group_unchecked to result.unchecked
            )) {
                if (lines.isEmpty()) continue
                Heading(heading, if (heading == R.string.group_wrong) Look.Lamp else Look.Ink)
                for (line in lines) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
                        when (line) {
                            is Line.Engine -> EngineLine(line.finding, lines === result.right, lines === result.unchecked)
                            is Line.Own -> OwnLine(line)
                        }
                    }
                    Rule()
                }
            }
        }
        Rule()
        Actions(stringResource(R.string.save_bill), true, onChange, stringResource(R.string.change_details), onKeep)
    }
}

@Composable
private fun EngineLine(finding: Finding, matches: Boolean, unchecked: Boolean) {
    val hindi = LocalConfiguration.current.locales[0].language == "hi"
    BasicText(finding.title(if (hindi) Language.HINDI else Language.ENGLISH), style = Look.Body)
    val bill = finding.observed
    val expected = finding.expected
    if (unchecked || bill == null || expected == null) return
    Value(stringResource(R.string.on_bill), shown(finding, bill))
    if (!matches) {
        // Some rates still need confirming, so the app gives its own figure without claiming it is the right one.
        val name = if (finding.status == Status.DIFFERENCE) R.string.should_be else R.string.may_be
        Value(stringResource(name), shown(finding, expected))
    }
}

@Composable
private fun OwnLine(line: Line.Own) {
    val amount = line.amount?.toPlainString().orEmpty()
    BasicText(
        when (line.note) {
            Note.ESTIMATED -> stringResource(R.string.note_estimated)
            Note.OLD_DUES -> stringResource(R.string.note_old_dues, amount)
            Note.LONG_PERIOD -> stringResource(R.string.note_long_period, amount)
            Note.NO_OWN_READING -> stringResource(R.string.note_no_own_reading)
            Note.OWN_READING -> stringResource(R.string.note_own_reading)
            Note.OWN_READING_CONFLICT -> stringResource(R.string.note_own_conflict)
        },
        style = Look.Body
    )
    val reading = line.reading
    if (reading != null && line.billed != null && line.billedOn != null) {
        Value(stringResource(R.string.billed_on, showDate(line.billedOn)), "${line.billed.toPlainString()} kWh")
        Value(stringResource(R.string.your_photo, showDate(reading.date)), "${reading.kwh.toPlainString()} kWh")
    }
}

@Composable
private fun shown(finding: Finding, value: String): String = when (finding.check) {
    Check.CHARGE, Check.NET, Check.BILL_SUM -> "₹" + value.toBigDecimal().setScale(2, RoundingMode.HALF_UP).toPlainString()
    Check.CATEGORY -> stringResource(
        when (value) {
            "SHOP" -> R.string.supply_shop
            "BPL" -> R.string.supply_bpl
            "OTHER_LIFELINE" -> R.string.supply_lifeline
            "RURAL" -> R.string.supply_village
            else -> R.string.supply_home
        }
    )
    else -> value.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: value
}

@Composable
private fun Value(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(name, style = Look.Note)
        BasicText(value, style = Look.Digits)
    }
}
