package bijlicheck.billing.usage

import java.math.BigDecimal
import java.math.MathContext
import java.time.*
import java.time.temporal.TemporalAdjusters

internal val zone = ZoneId.of("Asia/Kolkata")
internal val precision = MathContext.DECIMAL128
internal fun LocalDate.cutoff() = atStartOfDay(zone).toInstant()
internal fun days(a: Instant, b: Instant): BigDecimal {
    val d = Duration.between(a,b)
    return (d.seconds.toBigDecimal() + d.nano.toBigDecimal().movePointLeft(9))
        .divide(86400.toBigDecimal(), precision)
}

/** Confirmed cumulative import-kWh, with the time the evidence became available.
 * Change segment after replacement/reset. Multiplier is applied once to raw register movement.
 */
data class Reading(val account: String, val meter: String, val segment: String, val register: String,
    val at: Instant, val availableAt: Instant, val value: BigDecimal, val multiplier: BigDecimal = BigDecimal.ONE) {
    init {
        require(listOf(account,meter,segment,register).all { it.isNotBlank() })
        require(value.signum() >= 0 && multiplier.signum() > 0 && availableAt >= at)
    }
}

enum class Gap { CONFLICT, METER_CHANGE, COUNTER_DECREASE, MULTIPLIER_CHANGE }
data class Interval(val start: Instant, val end: Instant, val measuredKWh: BigDecimal?, val gap: Gap?) {
    val durationDays get() = days(start,end)
    val averagePerDay get() = measuredKWh?.divide(durationDays, precision)
}
enum class Period { DAY, WEEK, MONTH }
data class Usage(val start: Instant, val end: Instant, val coveredKWh: BigDecimal,
    val coveredDuration: Duration, val estimatedAllocation: Boolean) {
    val complete get() = coveredDuration == Duration.between(start,end)
    val totalKWh get() = coveredKWh.takeIf { complete }
}

class History private constructor(val intervals: List<Interval>, val asOf: Instant) {
    companion object {
        fun build(account: String, register: String, records: List<Reading>, asOf: Instant): History {
            val groups = records.filter { it.account == account && it.register == register && it.availableAt <= asOf }
                .groupBy { it.at }.toSortedMap().map { (at, sameTime) ->
                    val values = sameTime.distinctBy { listOf(it.meter,it.segment,
                        it.value.stripTrailingZeros(),it.multiplier.stripTrailingZeros()) }
                    at to values.singleOrNull()
                }
            return History(groups.zipWithNext { (start,a),(end,b) ->
                val gap = when {
                    a == null || b == null -> Gap.CONFLICT
                    a.meter != b.meter || a.segment != b.segment -> Gap.METER_CHANGE
                    a.multiplier.compareTo(b.multiplier) != 0 -> Gap.MULTIPLIER_CHANGE
                    b.value < a.value -> Gap.COUNTER_DECREASE
                    else -> null
                }
                Interval(start,end,if (gap == null && a != null && b != null) (b.value-a.value)*a.multiplier else null,gap)
            },asOf)
        }
    }

    fun usage(start: Instant,end: Instant): Usage {
        require(start < end)
        var total = BigDecimal.ZERO
        var covered = Duration.ZERO
        var estimated = false
        for (interval in intervals) {
            val measured = interval.measuredKWh ?: continue
            val left = maxOf(start,interval.start)
            val right = minOf(end,interval.end)
            if (left >= right) continue
            covered += Duration.between(left,right)
            if (left == interval.start && right == interval.end) total += measured
            else {
                estimated = true
                total += measured.multiply(days(left,right)).divide(interval.durationDays,precision)
            }
        }
        return Usage(start,end,total,covered,estimated)
    }

    fun bucket(date: LocalDate, period: Period): Usage {
        val start = when (period) {
            Period.DAY -> date
            Period.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            Period.MONTH -> date.withDayOfMonth(1)
        }
        val end = when (period) {
            Period.DAY -> start.plusDays(1)
            Period.WEEK -> start.plusWeeks(1)
            Period.MONTH -> start.plusMonths(1)
        }
        return usage(start.cutoff(),end.cutoff())
    }

    /** Positive means usage grew. Return null for incomplete windows or a zero baseline. */
    fun changePercent(previous: Usage,current: Usage): BigDecimal? {
        val a = previous.totalKWh ?: return null
        val b = current.totalKWh ?: return null
        if (a.signum() == 0) return null
        return ((b-a)*100.toBigDecimal()).divide(a,precision)
    }
}
