package bijlicheck.vision.records

import bijlicheck.billing.savings.Action
import bijlicheck.billing.savings.Appliance
import bijlicheck.billing.savings.Choice
import bijlicheck.billing.savings.InputSource
import bijlicheck.billing.savings.Limit
import bijlicheck.billing.savings.Plan
import bijlicheck.billing.savings.SavingPlan
import bijlicheck.billing.tariff.Charge
import bijlicheck.billing.tariff.Cycle
import bijlicheck.billing.tariff.Issue
import bijlicheck.billing.tariff.Apepdcl
import bijlicheck.billing.tariff.Msedcl
import bijlicheck.billing.tariff.Result
import bijlicheck.billing.tariff.Uppcl
import bijlicheck.billing.usage.Gap
import bijlicheck.billing.usage.History
import bijlicheck.billing.usage.Period
import bijlicheck.billing.usage.Projection
import bijlicheck.billing.usage.Reading
import bijlicheck.billing.usage.forecast
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.NO_RECORD
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.bill.andhraAccount
import bijlicheck.vision.bill.maharashtraAccount
import bijlicheck.vision.bill.plainSerial
import bijlicheck.vision.bill.upAccount
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** [units] were used in the [days] since the photo before. [gap] says why that could not be worked out. */
data class UsageRow(val reading: MeterReading, val units: BigDecimal?, val days: BigDecimal?, val gap: Gap?)

/** [money] is before taxes and fuel adjustment. [low] and [high] repeat the slowest and fastest recent days. */
data class MonthAhead(
    val ends: LocalDate?, val units: BigDecimal, val low: BigDecimal? = null, val high: BigDecimal? = null, val money: BigDecimal? = null
)

data class HomeUsage(
    /** Newest first. */
    val rows: List<UsageRow>,
    /** A reading does not fit the others. Any of them may be the wrong one, so nothing is estimated until it is settled. */
    val doubtful: Boolean = false,
    val perDay: BigDecimal? = null,
    /** How much more was used in the last seven days than in the seven before, in percent. */
    val weekChange: BigDecimal? = null,
    val ahead: MonthAhead? = null,
    val slab: Pair<Int, LocalDate>? = null,
    val months: List<Pair<YearMonth, BigDecimal>> = emptyList()
)

private const val HOME = "home"
private const val IMPORT = "import-kWh"
private val WEEK: Duration = Duration.ofDays(7)
private val MONTH_DAYS = 30.toBigDecimal()

/** Things the app cannot know ahead of a bill. They are left out of an estimate, which is labelled as such. */
private val NOT_IN_ESTIMATE = NO_RECORD + Issue.NEED_TOD_DATA

/** The last photographed meter only, as a replaced or a neighbour's meter would not make one history. */
internal fun sameMeter(readings: List<MeterReading>): List<MeterReading> {
    val last = readings.lastOrNull { !it.leftOut }?.serial.meterKey() ?: return emptyList()
    return readings.filter { it.serial.meterKey() == last }
}

private fun history(readings: List<MeterReading>, bill: BillEntry?, now: Instant): History {
    val billed = plainSerial(bill?.text?.get(BillField.METER).orEmpty())
    val factor = bill?.number(BillField.MULTIPLIER)
        ?.takeIf { it.signum() > 0 && billed.isNotEmpty() && readings.any { r -> plainSerial(r.serial.orEmpty()) == billed } }
    return History.build(HOME, IMPORT, readings.map {
        Reading(HOME, HOME, "1", IMPORT, it.at, it.at, it.kwh, factor ?: BigDecimal.ONE)
    }, now)
}

/** Bills run from reading to reading, so the month starts on the day of the last bill's reading. */
fun cycleStart(bill: BillEntry?, today: LocalDate): LocalDate {
    val read = bill?.date(BillField.TO)?.takeIf { it <= today } ?: return today.withDayOfMonth(1)
    return read.plusMonths(ChronoUnit.MONTHS.between(read, today))
}

/** Fixed, energy and wheeling charges for a month. Null if the tariff does not cover this connection or period. */
internal fun BillEntry.monthlyCharges(start: LocalDate, units: BigDecimal): BigDecimal? = calculate(start, units)?.money()

private fun BillEntry.calculate(start: LocalDate, units: BigDecimal): Result? {
    val cycle = Cycle(start, start.plusMonths(1), units)
    return if (utility == Utility.MSEDCL) maharashtraAccount()?.let { Msedcl.calculate(cycle, it) }
    else if (utility?.andhra == true) andhraAccount()?.let { Apepdcl.calculate(cycle, it) }
    else upAccount()?.let { Uppcl.calculate(cycle, it) }
}

private fun Result.money() = (this as? Result.Calculation)?.takeIf { NOT_IN_ESTIMATE.containsAll(it.issues) }?.subtotal

/** Units above which each further unit costs more. */
private fun BillEntry.dearerAbove(start: LocalDate): List<Int> =
    (calculate(start, 1000.toBigDecimal()) as? Result.Calculation)?.lines.orEmpty()
        .filter { it.charge == Charge.ENERGY }.zipWithNext()
        .filter { (a, b) -> b.unitRate > a.unitRate }.mapNotNull { (_, b) -> b.slabStartExclusiveKWh }
        // A disputed higher slab must not hide a verified lower threshold.
        .filter { threshold -> monthlyCharges(start, (threshold + 1).toBigDecimal()) != null }

fun homeUsage(all: List<MeterReading>, bill: BillEntry?, now: Instant): HomeUsage {
    val sorted = all.sortedBy { it.at }
    val matched = sameMeter(sorted)
    // Keep unlinked photos available for inspection without deriving intervals from them.
    val unlinked = sorted.filter { it.serial.meterKey() == null }
    val usage = usageForMeter(matched, bill, now)
    if (unlinked.isEmpty() && matched.isNotEmpty()) return usage
    val extra = if (matched.isEmpty()) sorted else unlinked
    val rows = usage.rows + extra.map { UsageRow(it, null, null, null) }
    return usage.copy(rows = rows.sortedByDescending { it.reading.at })
}

private fun usageForMeter(shown: List<MeterReading>, candidate: BillEntry?, now: Instant): HomeUsage {
    val bill = candidate?.takeIf { it.meterKey != null && it.meterKey == shown.lastOrNull()?.serial.meterKey() }
    val used = shown.filter { !it.leftOut }
    val history = history(used, bill, now)
    val byEnd = history.intervals.associateBy { it.end }
    val rows = shown.map { reading ->
        val since = byEnd[reading.at].takeIf { !reading.leftOut }
        UsageRow(reading, since?.measuredKWh, since?.durationDays, since?.gap)
    }.reversed()

    val first = history.intervals.firstOrNull()?.start ?: return HomeUsage(rows)
    if (history.intervals.any { it.gap != null }) return HomeUsage(rows, doubtful = true)
    val last = history.intervals.last().end
    val recent = history.usage(maxOf(first, last - WEEK), last)
    // Less than a day says more about the time of day than about the home.
    val perDay = recent.totalKWh?.takeIf { recent.coveredDuration >= Duration.ofDays(1) }
        ?.divide(recent.coveredDuration.seconds.toBigDecimal(), 10, RoundingMode.HALF_UP)
        ?.multiply(86_400.toBigDecimal())
    val change = history.changePercent(history.usage(last - WEEK - WEEK, last - WEEK), history.usage(last - WEEK, last))

    val start = cycleStart(bill, now.indiaDate())
    val projection = history.forecast(start)
    val ahead = projection.projectedKWh?.let {
        MonthAhead(start.plusMonths(1), it, projection.lowKWh, projection.highKWh, bill?.monthlyCharges(start, it))
    } ?: perDay?.let { it * MONTH_DAYS }?.let { MonthAhead(null, it, money = bill?.monthlyCharges(start, it)) }
    val months = generateSequence(YearMonth.from(now.indiaDate()).minusMonths(1)) { it.minusMonths(1) }.take(12).mapNotNull { month ->
        history.bucket(month.atDay(1), Period.MONTH).totalKWh?.let { month to it }
    }.toList()
    return HomeUsage(rows, false, perDay, change, ahead, bill?.let { nextSlab(it, projection) }, months)
}

private fun nextSlab(bill: BillEntry, projection: Projection): Pair<Int, LocalDate>? =
    bill.dearerAbove(projection.start).firstNotNullOfOrNull { units -> projection.crossing(units.toBigDecimal())?.let { units to it } }

enum class SavingBasis { REST_OF_MONTH, LAST_BILL, UNITS_ONLY }

/** [appliance] is its place in the list, or null for all of them together. [rupees] are before taxes. */
data class Saving(val appliance: Int?, val units: BigDecimal, val rupees: BigDecimal?)

/** [tooMuch] means the appliances would use more than the whole home does, so a number must be wrong. */
data class Savings(val basis: SavingBasis, val days: Int, val ranked: List<Saving>, val together: Saving?, val tooMuch: Boolean = false)

/**
 * Uses the forecast for this billing month if there is one. Otherwise asks what the same change would have done
 * to a month like the last bill, or counts units alone when there is no bill.
 */
fun savings(appliances: List<HomeAppliance>, all: List<MeterReading>, bill: BillEntry?, now: Instant): Savings? {
    if (appliances.isEmpty()) return null
    val readings = sameMeter(all.sortedBy { it.at })
    val matched = bill?.takeIf { it.meterKey != null && (all.isEmpty() || it.meterKey == readings.lastOrNull()?.serial.meterKey()) }
    return savingsForMeter(appliances, readings, matched, now)
}

private fun savingsForMeter(appliances: List<HomeAppliance>, all: List<MeterReading>, bill: BillEntry?, now: Instant): Savings {
    bill?.let { restOfMonth(appliances, all, it, now) }?.let { return it }

    fun HomeAppliance.month(hours: BigDecimal) = watts.movePointLeft(3) * hours * MONTH_DAYS
    val start = bill?.date(BillField.FROM)
    val home = if (bill == null || start == null) null else {
        val days = ChronoUnit.DAYS.between(start, bill.date(BillField.TO)).toBigDecimal()
        bill.number(BillField.UNITS)?.multiply(MONTH_DAYS)?.divide(days, 3, RoundingMode.HALF_UP)
    }
    if (home != null && appliances.sumOf { it.month(it.hours) } > home) {
        return Savings(SavingBasis.LAST_BILL, MONTH_DAYS.toInt(), emptyList(), null, tooMuch = true)
    }
    fun saving(index: Int?, units: BigDecimal): Saving {
        val before = if (home != null && start != null) bill?.monthlyCharges(start, home) else null
        val after = if (before != null) bill?.monthlyCharges(start!!, home!! - units) else null
        return Saving(index, units, if (after != null) before!! - after else null)
    }
    val each = appliances.mapIndexed { n, it -> saving(n, it.month(it.hours - it.target)) }
    val priced = each.all { it.rupees != null }
    return Savings(
        if (priced) SavingBasis.LAST_BILL else SavingBasis.UNITS_ONLY, MONTH_DAYS.toInt(), each.ranked(),
        saving(null, each.sumOf { it.units }).takeIf { each.size > 1 }
    )
}

private fun List<Saving>.ranked() = sortedWith(compareByDescending<Saving> { it.rupees }.thenByDescending { it.units })

private fun restOfMonth(appliances: List<HomeAppliance>, all: List<MeterReading>, bill: BillEntry, now: Instant): Savings? {
    val history = history(all.filter { !it.leftOut }, bill, now)
    if (history.intervals.any { it.gap != null }) return null
    val start = cycleStart(bill, now.indiaDate())
    val inputs = appliances.mapIndexed { n, it ->
        Appliance(n.toString(), it.name, InputSource.LABEL_AND_RUNTIME_ESTIMATE, it.watts, it.hours, it.target)
    }
    val every = inputs.map { Choice(it.id, Action.REDUCE_RUNTIME) }.toSet()
    val plan: Plan = if (bill.utility == Utility.MSEDCL) {
        SavingPlan.build(history, start, inputs, bill.maharashtraAccount() ?: return null, false, every)
    } else if (bill.utility?.andhra == true) {
        SavingPlan.build(history, start, inputs, bill.andhraAccount() ?: return null, every)
    } else {
        SavingPlan.build(history, start, inputs, bill.upAccount() ?: return null, every)
    }
    if (plan.limits.isNotEmpty()) return null
    val days = plan.daysRemaining.toInt()
    if (Limit.EXCEEDS_FORECAST in plan.selected.limits) {
        return Savings(SavingBasis.REST_OF_MONTH, days, emptyList(), null, tooMuch = true)
    }
    // The plan gives no amount while taxes are unknown, but the charges before taxes can still be compared.
    val before = plan.baselineBill?.money()
    fun money(after: Result?) = after?.money()?.let { before?.minus(it) }
    val each = plan.ranked.map { option ->
        Saving(option.choices.single().appliance.toInt(), option.savedKWh ?: return null, money(option.revisedBill))
    }
    val together = plan.selected.savedKWh?.let { Saving(null, it, money(plan.selected.revisedBill)) }
    return Savings(SavingBasis.REST_OF_MONTH, days, each.ranked(), together.takeIf { each.size > 1 })
}
