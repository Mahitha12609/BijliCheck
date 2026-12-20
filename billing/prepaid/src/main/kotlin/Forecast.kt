package bijlicheck.billing.prepaid

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ForecastStatus { READY, EXHAUSTED, INCOMPLETE, STALE, SHORT_HISTORY, NO_SPEND }

data class Forecast(
    val status: ForecastStatus,
    val balanceDate: LocalDate,
    val daysObserved: Int = 0,
    val averageRupeesPerDay: BigDecimal? = null,
    val daysLeft: BigDecimal? = null,
    val earliestDaysAtPeakSpend: BigDecimal? = null,
    val latestDaysAtMinimumSpend: BigDecimal? = null,
    val suggestedTopUp: BigDecimal? = null,
    val alert: Alert? = null
)

/** Estimate from dated balance readings the user entered. Real arithmetic on real readings:
 * average daily spend between the oldest and newest balance in the window, days left from
 * the newest balance, and a suggested top-up for the next `targetDays`. A balance older
 * than two days makes the estimate STALE, not wrong. */
data class BalanceEstimate(
    val status: ForecastStatus, val balanceDate: LocalDate, val balance: BigDecimal,
    val averageRupeesPerDay: BigDecimal?, val daysLeft: BigDecimal?, val runOutOn: LocalDate?,
    val suggestedTopUp: BigDecimal?
)

fun estimateBalances(balances: Map<LocalDate, BigDecimal>, today: LocalDate,
                     targetDays: Int = 7, lookbackDays: Long = 30): BalanceEstimate? {
    val readings = balances.filterKeys { today.minusDays(lookbackDays) <= it && it <= today }
        .toSortedMap()
    if (readings.size < 2) return null
    val first = readings.firstKey()
    val last = readings.lastKey()
    val balance = readings.getValue(last)
    if (balance.signum() <= 0) {
        return BalanceEstimate(ForecastStatus.EXHAUSTED, last, balance, null, BigDecimal.ZERO, last, BigDecimal.ZERO)
    }
    if (ChronoUnit.DAYS.between(first, last) < 1) return null
    var totalSpend = BigDecimal.ZERO
    var spanDays = 0L
    val entries = readings.toList()
    for (i in 1 until entries.size) {
        val drop = entries[i - 1].second - entries[i].second
        if (drop.signum() > 0) {
            totalSpend += drop
            spanDays += ChronoUnit.DAYS.between(entries[i - 1].first, entries[i].first).coerceAtLeast(1)
        }
    }
    if (spanDays < 1 || totalSpend.signum() == 0) return null
    val average = totalSpend.divide(spanDays.toBigDecimal(), 4, RoundingMode.HALF_UP)
    val daysLeft = balance.divide(average, 2, RoundingMode.UP)
    val runOut = last.plusDays(daysLeft.setScale(0, RoundingMode.CEILING).toLong().coerceAtLeast(0))
    val topUp = average.multiply(targetDays.toBigDecimal()).subtract(balance)
        .max(BigDecimal.ZERO).setScale(0, RoundingMode.CEILING)
    val status = if (ChronoUnit.DAYS.between(last, today) > 2) ForecastStatus.STALE
        else ForecastStatus.READY
    return BalanceEstimate(status, last, balance, average, daysLeft, runOut, topUp)
}

/** Last 30 complete local days at most. Requires actual daily postings including known zero days.
 * Range is a scenario using observed extremes. Zero minimum spend leaves the upper end open.
 */
fun Audit.forecast(
    today: LocalDate, dailyHistoryConfirmed: Boolean, warningDays: Int = 3, targetDays: Int = 7
): Forecast {
    require(warningDays >= 0 && targetDays >= warningDays)
    val date = window.endExclusive
    val balance = window.closing
    if (today != date) return Forecast(ForecastStatus.STALE, date)
    if (balance == null) return Forecast(ForecastStatus.INCOMPLETE, date)
    val alert = Alert(window.account, "LOW_BALANCE", "current")
    if (balance.signum() <= 0) return Forecast(ForecastStatus.EXHAUSTED, date, daysLeft = BigDecimal.ZERO, alert = alert)
    if (state != State.MATCHED || !dailyHistoryConfirmed) return Forecast(ForecastStatus.INCOMPLETE, date)
    val count = minOf(30L, ChronoUnit.DAYS.between(window.start, date)).toInt()
    if (count < 3) return Forecast(ForecastStatus.SHORT_HISTORY, date, count)
    val totals = deductions.groupBy { it.occurred.atZone(india).toLocalDate() }
    val history = (1..count).map { day ->
        totals[date.minusDays(day.toLong())].orEmpty().sumOf { it.amount }
    }
    val sum = history.sumOf { it }
    if (sum.signum() == 0) return Forecast(ForecastStatus.NO_SPEND, date, count)
    val days = count.toBigDecimal()
    val remaining = balance * days
    val topUp = (sum * targetDays.toBigDecimal() - remaining).max(BigDecimal.ZERO)
        .divide(days, 2, RoundingMode.CEILING)
    return Forecast(
        ForecastStatus.READY, date, count, sum.divide(days, 4, RoundingMode.HALF_UP),
        remaining.divide(sum, 2, RoundingMode.HALF_UP),
        balance.divide(history.max(), 2, RoundingMode.DOWN),
        history.min().takeIf { it.signum() > 0 }?.let { balance.divide(it, 2, RoundingMode.UP) },
        topUp, alert.takeIf { remaining <= sum * warningDays.toBigDecimal() }
    )
}
