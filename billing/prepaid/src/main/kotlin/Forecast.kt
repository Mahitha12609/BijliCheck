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
