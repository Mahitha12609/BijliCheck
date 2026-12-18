package bijlicheck.billing.usage

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*

enum class Limitation { OUTSIDE_CYCLE, INSUFFICIENT_HISTORY, MISSING_COVERAGE, STALE, LONG_INTERVAL, VARIABLE_USAGE }
data class Projection(val observed: Usage?, val lowKWh: BigDecimal?, val projectedKWh: BigDecimal?,
    val highKWh: BigDecimal?, val dailyRate: BigDecimal?, val limits: Set<Limitation>,
    val lastReading: Instant?, val start: LocalDate) {
    fun price(account: UpAccount, amounts: BillAmounts = BillAmounts()) = price { Uppcl.calculate(it,account,amounts) }
    fun price(account: MhAccount, amounts: BillAmounts = BillAmounts()) = price { Msedcl.calculate(it,account,amounts) }
    private fun price(calc: (Cycle) -> Tariff) = projectedKWh?.let { calc(Cycle(start,start.plusMonths(1),it)) }

    /** Date when projected cumulative usage first exceeds the supplied confirmed slab ceiling.
     * Null when already crossed, unreachable, or outside the current cycle.
     */
    fun crossing(ceiling: BigDecimal): LocalDate? {
        require(ceiling.signum() > 0)
        val used = observed?.totalKWh ?: return null
        val rate = dailyRate ?: return null
        if (used > ceiling || rate.signum() <= 0 || projectedKWh == null || projectedKWh <= ceiling) return null
        val seconds = ((ceiling-used)*86400.toBigDecimal()).divide(rate,0,RoundingMode.DOWN).longValueExact()
        return lastReading!!.plusSeconds(seconds+1).atZone(zone).toLocalDate().takeIf { it < start.plusMonths(1) }
    }
}

/** Forecast to next monthly anniversary using up to seven recent days of interval averages. */
fun History.forecast(start: LocalDate): Projection {
    val begin = start.cutoff()
    val end = start.plusMonths(1).cutoff()
    fun unavailable(reason: Limitation, used: Usage? = null, last: Instant? = null) =
        Projection(used,null,null,null,null,setOf(reason),last,start)
    if (asOf < begin || asOf >= end) return unavailable(Limitation.OUTSIDE_CYCLE)
    val last = intervals.lastOrNull()?.end ?: return unavailable(Limitation.INSUFFICIENT_HISTORY)
    if (last <= begin) return unavailable(Limitation.INSUFFICIENT_HISTORY)
    val used = usage(begin,last)
    if (!used.complete) return unavailable(Limitation.MISSING_COVERAGE,used,last)
    if (Duration.between(last,asOf) > Duration.ofDays(3)) return unavailable(Limitation.STALE,used,last)
    val recentStart = maxOf(begin,last.minus(Duration.ofDays(7)))
    val recent = intervals.filter { it.end > recentStart && it.start < last }
    if (days(recentStart,last) < 3.toBigDecimal() || recent.size < 2)
        return unavailable(Limitation.INSUFFICIENT_HISTORY,used,last)
    if (recent.any { it.durationDays > 7.toBigDecimal() }) return unavailable(Limitation.LONG_INTERVAL,used,last)
    val rate = usage(recentStart,last).coveredKWh.divide(days(recentStart,last),precision)
    val rates = recent.map { it.averagePerDay!! }
    val low = rates.min()
    val high = rates.max()
    val remaining = days(last,end)
    val flags = if (high-low > rate*BigDecimal("0.5")) setOf(Limitation.VARIABLE_USAGE) else emptySet()
    return Projection(used,used.coveredKWh+remaining*low,used.coveredKWh+remaining*rate,
        used.coveredKWh+remaining*high,rate,flags,last,start)
}

data class Score(val cutoff: Instant, val predicted: BigDecimal, val baseline: BigDecimal, val actual: BigDecimal) {
    val absoluteError get() = (predicted-actual).abs()
    val baselineError get() = (baseline-actual).abs()
}

/** Hold out readings unavailable at cutoff. Score only a complete measured cycle. */
fun backtest(account: String, register: String, records: List<Reading>, start: LocalDate,
             cutoff: Instant, evaluatedAt: Instant): Score? {
    val end = start.plusMonths(1).cutoff()
    if (evaluatedAt < end || cutoff >= end) return null
    val prediction = History.build(account,register,records,cutoff).forecast(start)
    val predicted = prediction.projectedKWh ?: return null
    val observed = prediction.observed ?: return null
    val truth = History.build(account,register,records,evaluatedAt).usage(start.cutoff(),end)
    val actual = truth.totalKWh ?: return null
    if (truth.estimatedAllocation) return null
    val baseline = observed.coveredKWh.multiply(days(start.cutoff(),end))
        .divide(days(start.cutoff(),observed.end),precision)
    return Score(cutoff,predicted,baseline,actual)
}
