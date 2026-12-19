package bijlicheck.vision.records

import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.Note
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.bill.plainSerial
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ── Contract types (from docs/INVESTIGATION_CONTRACT.md v1) ──

data class UsageChange(
    val appliance: String,
    val watts: BigDecimal,
    val previousHoursPerDay: BigDecimal,
    val currentHoursPerDay: BigDecimal,
    val days: Int
)

data class InvestigationInput(
    val current: SavedBill,
    val previous: List<SavedBill> = emptyList(),
    val readings: List<MeterReading> = emptyList(),
    val tests: List<SavedTest> = emptyList(),
    val changes: List<UsageChange> = emptyList()
)

data class BillPeriod(
    val id: String, val from: LocalDate, val to: LocalDate,
    val days: Long, val kWh: BigDecimal, val dailyKWh: BigDecimal,
    val payable: BigDecimal
)

enum class Cause {
    CONSUMPTION, LONGER_PERIOD, TARIFF_CHANGE, ARREARS, ADDITIONAL_CHARGES,
    BILL_DISCREPANCY, METER_SCREENING, HOUSEHOLD_CHANGE, INSUFFICIENT_EVIDENCE, STABLE
}

enum class Confidence { OBSERVED, POSSIBLE, UNKNOWN }

enum class NextAction {
    VERIFY_READING, CHECK_RECEIPT, CHECK_TARIFF, REPEAT_TEST,
    COMPARE_DAILY_USE, ADD_PREVIOUS_BILL, CONFIRM_METER, COMPLETE_BILL,
    REVIEW_CHARGES, MONITOR
}

data class InvestigationFinding(
    val cause: Cause, val confidence: Confidence, val evidence: String,
    val limitation: String, val action: NextAction, val sourceIds: List<String>
)

data class InvestigationResult(
    val current: BillPeriod?, val previous: BillPeriod?,
    val extraDaysKWh: BigDecimal?, val paceChangeKWh: BigDecimal?,
    val billCheck: BillResult?, val findings: List<InvestigationFinding>,
    val nextAction: NextAction
)

// ── Helper extensions (match Codex SavedRecords.kt additions) ──

internal fun String?.meterKey(): String? = plainSerial(orEmpty()).takeUnless {
    it in setOf("", "NA", "NONE", "UNKNOWN", "NOTGIVEN", "NULL")
}

internal val BillEntry.meterKey get() = text[BillField.METER].meterKey()

internal fun SavedTest.belongsTo(bill: BillEntry): Boolean {
    val key = bill.meterKey ?: return false
    val from = bill.date(BillField.FROM) ?: return false
    val to = bill.date(BillField.TO) ?: return false
    return serial.meterKey() == key && at.indiaDate() in from..to
}

// ── Preview engine (returns sensible demo results until Codex integrates) ──

/** Preview adapter for the investigation engine. Returns deterministic results
 *  based on available inputs. Replace with [investigate] from BillInvestigation.kt
 *  after the controlled Git merge. */
fun investigate(input: InvestigationInput): InvestigationResult {
    val bill = input.current.entry
    val curPeriod = periodOf(input.current)
    val prevBill = selectPrior(input)
    val prevPeriod = prevBill?.let { periodOf(it) }

    if (curPeriod == null) {
        return InvestigationResult(
            null, prevPeriod, null, null, null,
            listOf(InvestigationFinding(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN,
                "The bill lacks a valid period, units or payable amount.",
                "Daily consumption cannot be calculated.", NextAction.COMPLETE_BILL, listOf(input.current.id))),
            NextAction.COMPLETE_BILL
        )
    }

    val findings = mutableListOf<InvestigationFinding>()
    val ids = listOf(input.current.id)

    // Compare with prior bill if available
    var extraDays: BigDecimal? = null
    var paceChange: BigDecimal? = null
    var billCheck: BillResult? = null

    if (prevPeriod != null) {
        val days = curPeriod.days - prevPeriod.days
        extraDays = (prevPeriod.kWh * days.toBigDecimal()).divide(prevPeriod.days.toBigDecimal(), 10, RoundingMode.HALF_UP)
        paceChange = curPeriod.kWh - prevPeriod.kWh - extraDays

        if (days > 0) {
            findings.add(InvestigationFinding(Cause.LONGER_PERIOD, Confidence.OBSERVED,
                "${curPeriod.days} days versus ${prevPeriod.days}. At the earlier pace, $days extra days account for about ${extraDays.setScale(1, RoundingMode.HALF_UP)} kWh.",
                "This assumes unchanged daily use.", NextAction.REVIEW_CHARGES, ids + prevPeriod.id))
        }

        val faster = curPeriod.kWh * prevPeriod.days.toBigDecimal() > prevPeriod.kWh * curPeriod.days.toBigDecimal()
        if (faster) {
            findings.add(InvestigationFinding(Cause.CONSUMPTION, Confidence.OBSERVED,
                "Billed use rose from ${prevPeriod.dailyKWh.setScale(1, RoundingMode.HALF_UP)} to ${curPeriod.dailyKWh.setScale(1, RoundingMode.HALF_UP)} kWh/day, about ${paceChange!!.setScale(1, RoundingMode.HALF_UP)} extra kWh.",
                "Billed units do not identify which appliance used the power.", NextAction.COMPARE_DAILY_USE, ids + prevPeriod.id))
        }

        if (!faster && days <= 0) {
            findings.add(InvestigationFinding(Cause.STABLE, Confidence.OBSERVED,
                "Daily billed use did not rise (${prevPeriod.dailyKWh.setScale(1, RoundingMode.HALF_UP)} → ${curPeriod.dailyKWh.setScale(1, RoundingMode.HALF_UP)} kWh/day).",
                "These are billed units. At least one reading may be estimated.", NextAction.MONITOR, ids + prevPeriod.id))
        }

        // Check arrears
        bill.number(BillField.ARREARS)?.takeIf { it.signum() > 0 }?.let {
            findings.add(InvestigationFinding(Cause.ARREARS, Confidence.OBSERVED,
                "The bill includes ₹${it.setScale(0, RoundingMode.HALF_UP)} in arrears.",
                "The bill alone cannot establish whether these dues were already paid.", NextAction.CHECK_RECEIPT, ids))
        }
    } else {
        findings.add(InvestigationFinding(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN,
            "No earlier bill is available for comparison.",
            "Without a previous bill, the increase cannot be measured. Save this bill and compare the next one.",
            NextAction.ADD_PREVIOUS_BILL, ids))
    }

    // Check estimated reading
    if (bill.actualReading == false) {
        findings.add(InvestigationFinding(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
            "The bill uses an estimated reading.",
            "Estimated units may differ from actual use.", NextAction.VERIFY_READING, ids))
    }

    // Household changes
    for (change in input.changes) {
        val (name, watts, before, after, days) = change
        if (name.isBlank() || watts.signum() <= 0 || before < BigDecimal.ZERO || before > 24.toBigDecimal() ||
            after < BigDecimal.ZERO || after > 24.toBigDecimal() || days <= 0) continue
        if (before.compareTo(after) == 0) continue
        val delta = watts.movePointLeft(3) * (after - before) * days.toBigDecimal()
        findings.add(InvestigationFinding(Cause.HOUSEHOLD_CHANGE, Confidence.POSSIBLE,
            "$name: $watts W, $before → $after hours/day for $days days, estimated change ${delta.setScale(1, RoundingMode.HALF_UP)} kWh.",
            "Reported runtime at rated power may overstate actual draw.", NextAction.COMPARE_DAILY_USE, ids))
    }

    // Meter tests that match this bill
    for (test in input.tests) {
        if (!test.belongsTo(bill)) continue
        if (test.off != null && test.off != bijlicheck.vision.truth.Off.QUIET && test.off != bijlicheck.vision.truth.Off.BLINKING) {
            findings.add(InvestigationFinding(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN,
                "The meter screening baseline was inconclusive.",
                "This test cannot establish a meter fault.", NextAction.REPEAT_TEST, ids + test.id))
        }
    }

    if (findings.isEmpty()) {
        findings.add(InvestigationFinding(Cause.STABLE, Confidence.OBSERVED,
            "No significant increase or discrepancy found.",
            "Regular monitoring is still advised.", NextAction.MONITOR, ids))
    }

    return InvestigationResult(curPeriod, prevPeriod, extraDays, paceChange, billCheck, findings, findings.first().action)
}

private fun periodOf(bill: SavedBill): BillPeriod? {
    val from = bill.entry.date(BillField.FROM) ?: return null
    val to = bill.entry.date(BillField.TO) ?: return null
    val days = ChronoUnit.DAYS.between(from, to)
    val units = bill.entry.number(BillField.UNITS) ?: return null
    val payable = bill.entry.number(BillField.PAYABLE) ?: return null
    if (days <= 0 || units.signum() < 0 || payable.signum() < 0) return null
    return BillPeriod(bill.id, from, to, days, units, units.divide(days.toBigDecimal(), 10, RoundingMode.HALF_UP), payable)
}

private fun selectPrior(input: InvestigationInput): SavedBill? {
    val key = input.current.entry.meterKey
    if (key == null) return null
    return input.previous
        .filter { it.id != input.current.id && it.entry.meterKey == key }
        .mapNotNull { saved -> periodOf(saved)?.let { saved to it } }
        .filter { (_, period) -> period.to <= input.current!!.let { periodOf(it) }?.from }
        .maxByOrNull { it.second.to }?.first
}
