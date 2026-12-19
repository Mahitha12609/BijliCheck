package bijlicheck.vision.records

import bijlicheck.billing.xray.Check
import bijlicheck.billing.xray.Language
import bijlicheck.billing.xray.title
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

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

/** Pure snapshot analysis. Call again when the user corrects a record. */
fun investigate(input: InvestigationInput): InvestigationResult = Investigation(input).run()

private fun BigDecimal.display() = setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private fun SavedBill.period(): BillPeriod? {
    val from = entry.date(BillField.FROM) ?: return null
    val to = entry.date(BillField.TO) ?: return null
    val days = ChronoUnit.DAYS.between(from, to)
    val units = entry.number(BillField.UNITS) ?: return null
    val payable = entry.number(BillField.PAYABLE) ?: return null
    if (days <= 0 || units.signum() < 0 || payable.signum() < 0) return null
    return BillPeriod(id, from, to, days, units, units.divide(days.toBigDecimal(), 10, RoundingMode.HALF_UP), payable)
}

private class Investigation(private val input: InvestigationInput) {
    private val bill = input.current.entry
    private val ids = listOf(input.current.id)
    private val findings = mutableListOf<InvestigationFinding>()
    private val current = input.current.period()
    private var previous: BillPeriod? = null
    private var durationEffect: BigDecimal? = null
    private var paceEffect: BigDecimal? = null
    private var check: BillResult? = null

    private fun add(
        cause: Cause, confidence: Confidence, evidence: String, limitation: String,
        action: NextAction, sources: List<String> = ids
    ) {
        findings += InvestigationFinding(cause, confidence, evidence, limitation, action, sources.distinct())
    }

    private fun missing(reason: String, limitation: String, action: NextAction) =
        add(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN, reason, limitation, action)

    fun run(): InvestigationResult {
        if (current == null) {
            missing("The bill lacks a valid period, units or payable amount.",
                "Daily consumption cannot be calculated.", NextAction.COMPLETE_BILL)
        } else {
            val prior = selectPrior(current)
            previous = prior?.period()
            checkReadings(current)
            charges(prior)
            if (prior != null) compare(current, prior)
            household(current)
            screening()
        }
        // A directly contradictory observation takes precedence over a usage hypothesis.
        val ordered = findings.sortedBy {
            when {
                it.action == NextAction.VERIFY_READING && it.cause == Cause.BILL_DISCREPANCY -> 0
                it.action == NextAction.CONFIRM_METER -> 1
                it.cause == Cause.BILL_DISCREPANCY -> 2
                it.cause == Cause.ARREARS -> 3
                it.cause == Cause.METER_SCREENING -> 4
                it.cause == Cause.CONSUMPTION -> 5
                it.cause == Cause.STABLE -> 8
                it.action == NextAction.ADD_PREVIOUS_BILL -> 6
                it.cause == Cause.INSUFFICIENT_EVIDENCE -> 7
                else -> 5
            }
        }
        return InvestigationResult(current, previous, durationEffect, paceEffect, check, ordered, ordered.first().action)
    }

    private fun selectPrior(now: BillPeriod): SavedBill? {
        val key = bill.meterKey
        if (key == null || bill.utility == null) {
            missing("Meter number or utility is missing.", "Records cannot be safely linked.", NextAction.CONFIRM_METER)
            return null
        }
        val eligible = input.previous.filter {
            it.id != now.id && it.entry.meterKey == key && it.entry.utility == bill.utility
        }.mapNotNull { saved -> saved.period()?.let { saved to it } }
            .filter { (_, period) -> period.to <= now.from }
        val latest = eligible.maxOfOrNull { it.second.to }
        val match = eligible.singleOrNull { it.second.to == latest }
        if (match == null) {
            missing(if (latest == null) "No earlier non-overlapping bill matches this meter and utility."
                    else "Multiple bills end on $latest.",
                "A change in daily use cannot be established.", NextAction.ADD_PREVIOUS_BILL)
        }
        return match?.first
    }

    private fun checkReadings(now: BillPeriod) {
        val readings = input.readings.filter {
            bill.meterKey != null && it.serial.meterKey() == bill.meterKey && !it.leftOut &&
                it.kwh.signum() >= 0 && it.at.indiaDate() >= (previous?.from ?: now.from)
        }.sortedBy { it.at }
        if (!bill.ready) {
            missing("Required bill details are incomplete or invalid.",
                "Itemised checks and tariff verification are unavailable.", NextAction.COMPLETE_BILL)
            return
        }
        compareMeterIntervals(readings, now)
        // A later photo can contradict a billed closing value, but cannot establish it.
        val byDay = readings.groupBy { it.at.indiaDate() }
        val ambiguous = byDay.filterValues { samples -> samples.map { it.kwh.stripTrailingZeros() }.distinct().size > 1 }
        if (now.from in ambiguous || now.to in ambiguous) {
            missing("Different readings share a billing boundary date.",
                "Select the observation taken closest to the utility reading.", NextAction.VERIFY_READING)
        }
        val report = checkBill(bill, input.current.id + ".jpg",
            ownReadings(readings.filterNot { it.at.indiaDate() in ambiguous }))
        check = report
        if (bill.actualReading == false) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE, "The bill uses an estimated reading.",
                "Estimated units may differ from actual use.", NextAction.VERIFY_READING)
        }
        val independent = (report.wrong + report.ask + report.right).filterIsInstance<Line.Own>()
            .filter { it.reading != null }
        for (line in independent) {
            val reading = line.reading ?: continue
            if (line in report.right) continue
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "Bill: ${line.billed} on ${line.billedOn}. Meter: ${reading.kwh} on ${reading.date}.",
                "Confirm the register, multiplier and reading time before disputing the bill.",
                NextAction.VERIFY_READING, ids + listOfNotNull(reading.photo?.removeSuffix(".jpg")))
        }
        if (independent.isEmpty() && bill.meterKey != null) {
            missing("No independent reading verifies a billed boundary.",
                "A current photo cannot reconstruct an earlier reading.", NextAction.VERIFY_READING)
        }
        val opening = bill.number(BillField.OPENING)
        val closing = bill.number(BillField.CLOSING)
        if (opening != null && closing != null && closing < opening) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "Closing reading $closing is below opening $opening.",
                "Check for rollover, a changed register or replacement before comparing.", NextAction.VERIFY_READING)
        }
        for (line in report.wrong.filterIsInstance<Line.Engine>()) {
            val finding = line.finding
            val action = when (finding.check) {
                Check.BILLED_UNITS, Check.READING_GAP -> NextAction.VERIFY_READING
                Check.CATEGORY, Check.CHARGE -> NextAction.CHECK_TARIFF
                else -> NextAction.REVIEW_CHARGES
            }
            val item = finding.title(Language.ENGLISH)
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "$item: ${finding.observed} printed, ${finding.expected} from the supplied details.",
                "Recheck the entered values and coverage. A mismatch is not proof of overcharging.", action)
        }
        val issues = report.unchecked.filterIsInstance<Line.Engine>().map { it.finding }
            .filter { it.check == Check.TARIFF && it.issue != null }.map { it.title(Language.ENGLISH) }.distinct()
        if (issues.isNotEmpty() || now.to != now.from.plusMonths(1)) {
            val reason = issues.joinToString(" ").ifEmpty { "This is not a single monthly cycle." }
            missing("${bill.utility}: $reason",
                "Do not treat provisional or unsupported amounts as errors.", NextAction.CHECK_TARIFF)
        }
    }

    /** Compare raw register pace separately from billed units. Never assume a missing multiplier. */
    private fun compareMeterIntervals(readings: List<MeterReading>, now: BillPeriod) {
        val old = previous ?: return
        if (old.to != now.from) return
        val byDay = readings.groupBy { it.at.indiaDate() }
        val dates = listOf(old.from, now.from, now.to)
        val (start, middle, end) = dates.map { byDay[it]?.singleOrNull() ?: return }
        val sources = ids + listOf(old.id, start.id, middle.id, end.id)
        if (middle.kwh < start.kwh || end.kwh < middle.kwh) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "Saved readings decrease across the periods: ${start.kwh}, ${middle.kwh}, ${end.kwh}.",
                "Check whether the meter was replaced or a digit was misread.", NextAction.VERIFY_READING, sources)
            return
        }
        val before = middle.kwh - start.kwh
        val after = end.kwh - middle.kwh
        val measuredRise = after * old.days.toBigDecimal() > before * now.days.toBigDecimal()
        val billedRise = now.kWh * old.days.toBigDecimal() > old.kWh * now.days.toBigDecimal()
        if (measuredRise != billedRise) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "Meter changes of $before in ${old.days} days and $after in ${now.days} days show a different daily trend from the bills.",
                "Photo times may differ from utility readings. Confirm both multipliers and the register.",
                NextAction.VERIFY_READING, sources)
        }
    }

    private fun charges(prior: SavedBill?) {
        bill.number(BillField.ARREARS)?.takeIf { it.signum() > 0 }?.let {
            add(Cause.ARREARS, Confidence.OBSERVED, "The bill includes ₹${it.display()} in arrears.",
                "The bill alone cannot establish whether these dues were already paid.", NextAction.CHECK_RECEIPT)
        }
        for (field in listOf(BillField.FIXED, BillField.CUSTOMER, BillField.FUEL, BillField.WHEELING,
            BillField.OTHER, BillField.TAXES, BillField.CREDITS)) {
            val amount = bill.number(field) ?: continue
            val before = prior?.entry?.number(field)
            if (before == null) {
                if (field == BillField.OTHER && amount.signum() > 0) add(Cause.ADDITIONAL_CHARGES,
                    Confidence.OBSERVED, "Other charges total ₹${amount.display()}.",
                    "No comparable earlier amount is available.", NextAction.REVIEW_CHARGES)
                continue
            }
            val raisesCost = if (field == BillField.CREDITS) amount < before else amount > before
            if (raisesCost) {
                add(Cause.ADDITIONAL_CHARGES, Confidence.OBSERVED,
                    "${field.name.lowercase().replaceFirstChar { it.uppercase() }} changed from ₹${before.display()} to ₹${amount.display()}.",
                    "A changed line item may reflect units, billing days or eligibility.", NextAction.REVIEW_CHARGES,
                    ids + prior.id)
            }
        }
    }

    private fun compare(now: BillPeriod, prior: SavedBill) {
        val old = requireNotNull(previous)
        val sources = ids + old.id
        val days = now.days - old.days
        val extra = (old.kWh * days.toBigDecimal()).divide(old.days.toBigDecimal(), 10, RoundingMode.HALF_UP)
        val pace = now.kWh - old.kWh - extra
        durationEffect = extra
        paceEffect = pace
        val limitation = if (bill.actualReading == true && prior.entry.actualReading == true)
            "Billed units do not identify which appliance used the power."
        else "These are billed units. At least one reading is estimated or unconfirmed."
        val faster = now.kWh * old.days.toBigDecimal() > old.kWh * now.days.toBigDecimal()
        if (faster) add(Cause.CONSUMPTION, Confidence.OBSERVED,
            "Billed use rose from ${old.dailyKWh.display()} to ${now.dailyKWh.display()} kWh/day, about ${pace.display()} extra kWh over ${now.days} days.",
            limitation, NextAction.COMPARE_DAILY_USE, sources)
        if (days > 0) add(Cause.LONGER_PERIOD, Confidence.OBSERVED,
            "${now.days} days versus ${old.days}. At the earlier pace, $days extra days account for about ${extra.display()} kWh.",
            "This assumes unchanged daily use.", NextAction.REVIEW_CHARGES, sources)
        if (!faster && days <= 0) add(Cause.STABLE, Confidence.OBSERVED,
            "Daily billed use did not rise (${old.dailyKWh.display()} → ${now.dailyKWh.display()} kWh/day).",
            limitation, NextAction.MONITOR, sources)

        val earlier = prior.entry
        val previousEnd = earlier.number(BillField.CLOSING)
        val currentStart = bill.number(BillField.OPENING)
        if (old.to == now.from && previousEnd != null && currentStart != null && previousEnd.compareTo(currentStart) != 0) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                "The preceding bill closes at $previousEnd but this one opens at $currentStart on ${now.from}.",
                "Check estimates, corrections and meter replacements before disputing the reading.",
                NextAction.VERIFY_READING, sources)
        }
        if (bill.supply != null && earlier.supply != null && bill.supply != earlier.supply) {
            add(Cause.TARIFF_CHANGE, Confidence.POSSIBLE,
                "Supply category changed from ${earlier.supply} to ${bill.supply}.",
                "Confirm the category and applicable order with the utility.", NextAction.CHECK_TARIFF, sources)
        } else {
            val before = earlier.number(BillField.ENERGY)
            val after = bill.number(BillField.ENERGY)
            if (before != null && after != null && old.kWh.signum() > 0 && now.kWh.signum() > 0 &&
                after * old.kWh > before * now.kWh) {
                add(Cause.TARIFF_CHANGE, Confidence.POSSIBLE,
                    "Printed energy charges rose from ₹${before.display()} for ${old.kWh} kWh to ₹${after.display()} for ${now.kWh} kWh at a higher average price.",
                    "Slabs, subsidies and different periods can change the average without a tariff revision.",
                    NextAction.CHECK_TARIFF, sources)
            }
        }
        if (now.payable > old.payable && !faster && days <= 0) {
            add(Cause.ADDITIONAL_CHARGES, Confidence.POSSIBLE,
                "Payable rose from ₹${old.payable.display()} to ₹${now.payable.display()} without higher daily use.",
                "Compare charges, credits and rates before assigning the increase.", NextAction.REVIEW_CHARGES, sources)
        }
    }

    private fun household(now: BillPeriod) {
        for (change in input.changes) {
            val (name, watts, before, after, days) = change
            val hours = BigDecimal.ZERO..24.toBigDecimal()
            if (name.isBlank() || watts.signum() <= 0 || before !in hours || after !in hours ||
                days <= 0 || days > now.days) {
                missing("An appliance change has invalid hours, days, name or wattage.",
                    "No estimate was made for that change.", NextAction.COMPLETE_BILL)
                continue
            }
            if (before.compareTo(after) == 0) continue
            val delta = watts.movePointLeft(3) * (after - before) * days.toBigDecimal()
            add(Cause.HOUSEHOLD_CHANGE, Confidence.POSSIBLE,
                "$name: $watts W, $before → $after hours/day for $days days, estimated change ${delta.display()} kWh.",
                "Reported runtime at rated power may overstate actual draw. Do not add this to the measured change.",
                NextAction.COMPARE_DAILY_USE)
        }
    }

    private fun screening() {
        for (test in input.tests.filter { it.belongsTo(bill) }) {
            val sources = ids + test.id
            if (test.off != Off.QUIET && test.off != Off.BLINKING) {
                add(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN,
                    "The baseline on ${test.at.indiaDate()} was inconclusive.",
                    "This test cannot establish a meter fault.", NextAction.REPEAT_TEST, sources)
            } else if (test.verdict in setOf(Verdict.HIGH, Verdict.SLIGHTLY_HIGH) ||
                (test.off == Off.BLINKING && test.mainSwitch)) {
                val observation = if (test.off == Off.BLINKING && test.mainSwitch) "activity with main switch reported off"
                    else "above-range appliance load"
                add(Cause.METER_SCREENING, Confidence.POSSIBLE, "Screening on ${test.at.indiaDate()}: $observation.",
                    "Voltage, background loads and camera artefacts affect this screening. Only an official test can confirm a fault.",
                    NextAction.REPEAT_TEST, sources)
            }
        }
    }
}
