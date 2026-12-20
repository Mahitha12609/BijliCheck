package bijlicheck.vision.camera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.billing.complaint.Draft
import bijlicheck.billing.prepaid.DeductionCheck
import bijlicheck.billing.prepaid.ForecastStatus
import bijlicheck.billing.prepaid.Kind
import bijlicheck.billing.prepaid.PrepaidText
import bijlicheck.billing.prepaid.SmsScan
import bijlicheck.billing.prepaid.State
import bijlicheck.billing.prepaid.estimateBalances
import bijlicheck.billing.prepaid.significant
import bijlicheck.billing.rights.Licensee
import bijlicheck.billing.rights.Rights
import bijlicheck.billing.rights.Status
import bijlicheck.billing.xray.Language
import bijlicheck.vision.records.CutRecord
import bijlicheck.vision.records.INDIA
import bijlicheck.vision.records.PrepaidRecord
import bijlicheck.vision.records.indiaDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val KIND_NAMES = mapOf(
    Kind.RECHARGE to "RECHARGE", Kind.DEDUCTION to "DEDUCTION", Kind.PAYMENT to "PAYMENT"
)

@Composable
internal fun PrepaidEntry(store: CaptureStore, say: (Int) -> Unit, onClose: () -> Unit) {
    val records = store.records
    var changes by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf<Pair<List<PrepaidRecord>, List<CutRecord>>?>(null) }
    androidx.compose.runtime.LaunchedEffect(changes) {
        saved = withContext(Dispatchers.IO) { records.prepaid() to records.cuts() }
    }
    val all = saved ?: return Page({}) {}
    val events = all.first
    val cuts = all.second
    var pasted by rememberSaveable { mutableStateOf("") }
    var parsed by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var balance by rememberSaveable { mutableStateOf("") }
    var units by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    var sampleN by rememberSaveable { mutableIntStateOf(0) }

    fun parse() {
        val text = pasted.trim()
        val strict = PrepaidText.suggest(text)
        val found = if (strict != null) SmsScan(
            strict.kind, strict.amount, null, strict.closingBalance, null, strict.reference
        ) else PrepaidText.scan(text)
        if (found != null) {
            kind = found.kind?.let { KIND_NAMES[it] }
            amount = found.amount?.toPlainString().orEmpty()
            balance = found.balance?.toPlainString().orEmpty()
            units = found.units?.toPlainString().orEmpty()
            reference = found.reference.orEmpty()
            if (found.occurred != null) day = DATE.format(found.occurred)
        }
        parsed = true
    }

    fun save() {
        val source = pasted.trim()
        val figure = amount.trim().toBigDecimalOrNull()
        val whenDay = day.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() }
        if (source.isBlank() && figure == null) return
        try {
            records.keepPrepaid(
                kind?.takeIf { it.isNotBlank() }, figure, whenDay, balance.trim().toBigDecimalOrNull(),
                units.trim().toBigDecimalOrNull(), reference.trim().takeIf { it.isNotBlank() }, source.ifBlank { "-" },
                Instant.now()
            )
            say(R.string.saved)
            changes++
            pasted = ""
            parsed = false
            kind = null
            amount = ""
            balance = ""
            units = ""
            reference = ""
            day = ""
        } catch (_: IOException) {
            say(R.string.error_capture)
        }
    }

    BackHandler(onBack = onClose)
    Page(
        bottom = { Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp)) { TextButton(stringResource(R.string.back), onClose) } }
    ) {
        BasicText(stringResource(R.string.prepaid_title), style = Look.Title)
        BasicText(stringResource(R.string.prepaid_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        Rule()

        // Paste box and sample loader.
        val pasteLabel = stringResource(R.string.prepaid_paste)
        val samples = listOf(
            stringResource(R.string.prepaid_s1), stringResource(R.string.prepaid_s2),
            stringResource(R.string.prepaid_s3), stringResource(R.string.prepaid_s4)
        )
        BasicText(pasteLabel, Modifier.padding(top = 14.dp, bottom = 6.dp), Look.Note)
        BasicTextField(
            pasted, { pasted = it },
            Modifier.fillMaxWidth().border(1.dp, Look.Faded).padding(12.dp)
                .semantics { contentDescription = pasteLabel },
            textStyle = Look.Body, cursorBrush = SolidColor(Look.Ink)
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            TextButton(stringResource(R.string.prepaid_sample), {
                pasted = samples[sampleN % samples.size]
                sampleN++
                parsed = false
            })
            BlockButton(stringResource(R.string.prepaid_parse), {
                parse()
            })
        }
        Hint(stringResource(R.string.prepaid_sample_note))

        // Recognized fields, all editable. Amount is empty when nothing was found.
        if (parsed && (amount.isNotBlank() || balance.isNotBlank() || units.isNotBlank() || day.isNotBlank())) {
            Choice(
                R.string.prepaid_kind,
                listOf(
                    "RECHARGE" to stringResource(R.string.prepaid_kind_recharge),
                    "DEDUCTION" to stringResource(R.string.prepaid_kind_deduction),
                    "PAYMENT" to stringResource(R.string.prepaid_kind_payment)
                ), kind, false,
                { kind = it }
            )
            Entry(stringResource(R.string.prepaid_amount), amount, { amount = it }, KeyboardType.Decimal)
            DayEntry(R.string.prepaid_day, R.string.prepaid_day_note, day) { day = it }
            Entry(stringResource(R.string.prepaid_balance), balance, { balance = it }, KeyboardType.Decimal)
            Entry(stringResource(R.string.prepaid_units), units, { units = it }, KeyboardType.Decimal)
            Entry(stringResource(R.string.prepaid_ref), reference, { reference = it }, KeyboardType.Text)
            BlockButton(stringResource(R.string.prepaid_save), { save() }, Modifier.fillMaxWidth())
        } else if (parsed) {
            Problem(R.string.prepaid_unread)
            Entry(stringResource(R.string.prepaid_amount), amount, { amount = it }, KeyboardType.Decimal)
            DayEntry(R.string.prepaid_day, R.string.prepaid_day_note, day) { day = it }
            BlockButton(stringResource(R.string.prepaid_save), { save() }, Modifier.fillMaxWidth())
        }

        // Forecast from dated balances.
        Heading(R.string.prepaid_forecast)
        val balances = events.mapNotNull { e -> e.day?.let { d -> e.balance?.let { d to it } } }.toMap()
        val today = remember(changes) { Instant.now().indiaDate() }
        val estimate = remember(balances, today) { estimateBalances(balances, today) }
        val balanceNow = events.firstOrNull { it.balance != null }?.balance
        if (estimate != null) {
            BasicText(
                stringResource(R.string.prepaid_line, estimate.balance.short(2),
                    estimate.daysLeft?.short(2) ?: "—",
                    estimate.runOutOn?.format(DateTimeFormatter.ofPattern("d MMM", LocalConfiguration.current.locales[0])) ?: "—"),
                Modifier.padding(top = 10.dp), Look.Body
            )
            val topUp = estimate.suggestedTopUp
            if (topUp != null && topUp.signum() > 0) {
                BasicText(stringResource(R.string.prepaid_topup, topUp.short(0),
                    estimate.runOutOn?.format(DateTimeFormatter.ofPattern("d MMM", LocalConfiguration.current.locales[0])) ?: "—"),
                    Modifier.padding(top = 4.dp), Look.Body)
            }
            when (estimate.status) {
                ForecastStatus.STALE -> Hint(stringResource(R.string.prepaid_stale))
                ForecastStatus.EXHAUSTED -> Problem(R.string.prepaid_exhausted)
                else -> {}
            }
        } else if (balanceNow != null) {
            BasicText(stringResource(R.string.prepaid_now, balanceNow.short(2)), Modifier.padding(top = 10.dp), Look.Body)
        } else Hint(stringResource(R.string.prepaid_forecast_none))

        // Missing recharge: a payment with no balance-increase message within 24 hours.
        val missing = events.filter { it.kind == "PAYMENT" }
            .filter { payment ->
                events.none { e -> e.kind == "RECHARGE" && e.at > payment.at && e.at.isBefore(payment.at.plusSeconds(86400)) }
            }
        for (missed in missing) {
            Problem(R.string.prepaid_missing)
            BasicText(stringResource(R.string.prepaid_missing_note), Modifier.padding(bottom = 8.dp), Look.Note)
        }

        // Deduction against units x rate.
        Heading(R.string.prepaid_mismatch_title)
        BasicText(stringResource(R.string.prepaid_mismatch_note), Modifier.padding(top = 8.dp), Look.Body)
        var checkUnits by rememberSaveable { mutableStateOf("") }
        var checkRate by rememberSaveable { mutableStateOf("") }
        Entry(stringResource(R.string.prepaid_used_units), checkUnits, { checkUnits = it }, KeyboardType.Decimal)
        Entry(stringResource(R.string.prepaid_rate), checkRate, { checkRate = it }, KeyboardType.Decimal)
        val latestDeduction = events.firstOrNull { it.kind == "DEDUCTION" && it.amount != null }
        val expected = checkUnits.trim().toBigDecimalOrNull()?.let { u ->
            checkRate.trim().toBigDecimalOrNull()?.let { r -> u.multiply(r) }
        }
        val compared = remember(checkUnits, checkRate, changes) {
            expected?.let { exp -> latestDeduction?.amount?.let { obs ->
                val difference = obs.subtract(exp)
                DeductionCheck(
                    if (difference.signum() == 0) State.MATCHED else State.DIFFERENCE,
                    obs, exp, difference
                ) to difference
            } }
        }
        if (compared != null) {
            if (compared.first.significant()) {
                Problem(R.string.prepaid_mismatch)
                BasicText(stringResource(R.string.prepaid_mismatch_figure,
                    compared.second.abs().multiply(100.toBigDecimal()).divide(compared.first.expected!!, 0, java.math.RoundingMode.HALF_UP).short(0)),
                    Modifier.padding(bottom = 8.dp), Look.Note)
            } else {
                Hint(stringResource(R.string.prepaid_matches))
            }
        }

        // The recorded cut form.
        Heading(R.string.prepaid_cut_title)
        BasicText(stringResource(R.string.prepaid_cut_note), Modifier.padding(top = 8.dp, bottom = 4.dp), Look.Body)
        var cutDay by rememberSaveable { mutableStateOf("") }
        var cutTime by rememberSaveable { mutableStateOf("") }
        var cutState by rememberSaveable { mutableStateOf<String?>("UP") }
        var zeroDay by rememberSaveable { mutableStateOf("") }
        var cutTried by rememberSaveable { mutableStateOf(false) }
        var holiday by rememberSaveable { mutableStateOf<Boolean?>(null) }
        val cut = remember(cutDay, cutTime) {
            val d = cutDay.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() }
            val t = cutTime.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            d?.let { dd -> t?.let { tt -> LocalDateTime.of(dd, tt).atZone(INDIA).toInstant() } }
        }
        var finding by rememberSaveable { mutableStateOf<String?>(null) }
        var findingStatus by rememberSaveable { mutableStateOf<String?>(null) }
        DayEntry(R.string.prepaid_day, R.string.prepaid_day_note, cutDay) { cutDay = it }
        Entry(stringResource(R.string.prepaid_cut_time), cutTime, { cutTime = it }, KeyboardType.Text)
        Choice(R.string.prepaid_state, listOf(
            "UP" to stringResource(R.string.prepaid_up), "OTHER" to stringResource(R.string.prepaid_other)
        ), cutState, false) { cutState = it }
        DayEntry(R.string.prepaid_zero_day, R.string.prepaid_zero_note, zeroDay) { zeroDay = it }
        Choice(R.string.prepaid_holiday, listOf(
            true to stringResource(R.string.yes), false to stringResource(R.string.no), null to stringResource(R.string.inv_not_sure)
        ), holiday, false) { holiday = it }
        BlockButton(stringResource(R.string.prepaid_check), {
            cutTried = true
            if (cut != null && cutState != null) {
                val licensee = if (cutState == "UP") Licensee.KESCO else null
                val zero = zeroDay.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() }
                val result = Rights.cutCheck(licensee, cut, zero, { holiday })
                findingStatus = result.status.name
                finding = result.detail
            }
        }, Modifier.fillMaxWidth())
        if (cutTried && cut == null) Problem(R.string.prepaid_time_wrong)
        findFinding(findingStatus, finding, R.string.prepaid_violation, R.string.prepaid_no_issue, R.string.prepaid_unverified, R.string.prepaid_other_rules)
        if (finding != null && cut != null && cutState != null) {
            BlockButton(stringResource(R.string.prepaid_save_cut), {
                try {
                    val zero = zeroDay.trim().takeIf { it.isNotBlank() }
                        ?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() }
                    records.keepCut(cut, cutState!!, zero, holiday)
                    say(R.string.saved)
                    changes++
                } catch (_: IOException) {
                    say(R.string.error_capture)
                }
            }, Modifier.fillMaxWidth())
            if (findingStatus == Status.POSSIBLE_VIOLATION.name) {
                var to by rememberSaveable { mutableStateOf("") }
                Entry(stringResource(R.string.prepaid_letter_to), to, { to = it }, KeyboardType.Text)
                val hi = LocalConfiguration.current.locales[0].language == "hi"
                BlockButton(stringResource(R.string.prepaid_letter), {
                    if (to.isBlank()) return@BlockButton
                    val subject = if (hi) "बिजली कटौती - बहाली और स्पष्टीकरण का अनुरोध" else "Power was cut - request to restore and explain"
                    val body = if (hi)
                        "मेरी बिजली ${cutTime} बजे काट दी गई। ${finding}\n\nकृपया नियमों के अनुसार जाँच करें।"
                    else
                        "My power was cut at $cutTime. ${finding}\n\nPlease check this against the applicable rules."
                    val request = if (hi) "कृपया बिजली बहाल करें और कारण बताएं।"
                    else "Please restore the supply and explain the reason."
                    val draft = Draft("prepaid", if (hi) Language.HINDI else Language.ENGLISH, to.trim(),
                        subject, body, request, emptyList())
                    try {
                        records.keepLetter(subject, body + "\n\n" + request, draft.preview())
                        say(R.string.saved)
                        changes++
                    } catch (_: IOException) {
                        say(R.string.error_capture)
                    }
                }, Modifier.fillMaxWidth())
            }
        }

        // Saved events and cuts.
        if (events.isNotEmpty()) {
            Heading(R.string.prepaid_events)
        }
        for (e in events.take(8)) {
            Fact(e.kind ?: "—", e.amount?.let { "₹" + it.short(2) } ?: "-")
            BasicText(e.source.ifBlank { stringResource(R.string.prepaid_none_record) }, Modifier.padding(bottom = 6.dp), Look.Note)
        }
        if (cuts.isNotEmpty()) {
            Heading(R.string.prepaid_cuts_heading)
            for (c in cuts) {
                if (c.cutAt != null) {
                    Fact(stringResource(R.string.prepaid_cut_at, c.cutAt.indiaDate().toString()), c.state ?: "—")
                }
            }
        }
    }
}

@Composable
private fun findFinding(
    status: String?, detail: String?, violation: Int, none: Int, unknown: Int, guidance: Int
) {
    when (status) {
        Status.POSSIBLE_VIOLATION.name -> Problem(violation)
        Status.UNABLE_TO_VERIFY.name -> Hint(stringResource(unknown))
        Status.GUIDANCE.name -> Hint(stringResource(guidance))
        Status.NO_ISSUE_FOUND.name -> Hint(stringResource(none))
        else -> {}
    }
    if (detail != null) Hint(detail)
}

private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
