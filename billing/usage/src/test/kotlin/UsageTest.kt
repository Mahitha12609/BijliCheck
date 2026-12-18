package bijlicheck.billing.usage

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.*

private val start = LocalDate.parse("2026-09-01")
private fun at(n: Int) = start.plusDays(n.toLong()).cutoff()
private fun r(day: Int,value: Int) = Reading("A","M1","original","import",at(day),at(day),value.toBigDecimal())
private fun h(vararg readings: Reading, day: Int = 30) = History.build("A","import",readings.toList(),at(day))
private fun BigDecimal?.expect(s: String) = check(this != null && compareTo(s.toBigDecimal()) == 0) { "Expected $s, got $this" }

fun main() {
    val a = r(0,1000)
    val b = r(3,1060)
    val initial = h(b,a,a.copy(value = BigDecimal("1000.00")),b.copy(account = "B",value = BigDecimal.ZERO),
        b.copy(register = "export",value = BigDecimal.ZERO))
    initial.intervals.single().measuredKWh.expect("60")
    initial.intervals.single().averagePerDay.expect("20")
    initial.bucket(start.plusDays(1),Period.DAY).also { it.totalKWh.expect("20"); check(it.estimatedAllocation) }
    val partial = initial.bucket(start,Period.MONTH)
    check(!partial.complete && partial.totalKWh == null)
    partial.coveredKWh.expect("60")
    val half = a.copy(at = at(0).plusSeconds(43200),availableAt = at(1))
    h(half,b).intervals.single().averagePerDay.expect("24")
    h(a.copy(multiplier = 2.toBigDecimal()),b.copy(multiplier = 2.toBigDecimal())).intervals.single().measuredKWh.expect("120")
    for ((last,gap) in listOf(b.copy(meter = "M2") to Gap.METER_CHANGE,
        b.copy(segment = "reset") to Gap.METER_CHANGE, b.copy(value = BigDecimal.ONE) to Gap.COUNTER_DECREASE,
        b.copy(multiplier = BigDecimal.TEN) to Gap.MULTIPLIER_CHANGE)) {
        val broken = h(a,last,r(5,1100), day = 5)
        check(broken.intervals.first().gap == gap && broken.intervals.first().measuredKWh == null)
        check(Limitation.MISSING_COVERAGE in broken.forecast(start).limits)
    }
    check(h(a,b,b.copy(value = BigDecimal.ONE)).intervals.single().gap == Gap.CONFLICT)
    check(Limitation.LONG_INTERVAL in h(a,r(9,1045),r(10,1050),day = 10).forecast(start).limits)
    check(Limitation.INSUFFICIENT_HISTORY in h(a,b,day = 3).forecast(start).limits)
    val daily = (0..30).map { r(it,1000+5*it) }
    val hist = History.build("A","import",daily,at(10))
    val projection = hist.forecast(start)
    projection.projectedKWh.expect("150")
    projection.lowKWh.expect("150")
    projection.highKWh.expect("150")
    check(projection.crossing(100.toBigDecimal()) == start.plusDays(20))
    check(projection.crossing(150.toBigDecimal()) == null)
    val stale = History.build("A","import",daily.take(6),at(10)).forecast(start)
    check(stale.limits == setOf(Limitation.STALE))
    val week = hist.bucket(start.plusDays(7),Period.WEEK)
    check(week.start == at(6) && !week.complete)
    val full = History.build("A","import",daily,at(30))
    full.bucket(start.plusDays(7),Period.WEEK).totalKWh.expect("35")
    val month = full.bucket(start,Period.MONTH)
    month.totalKWh.expect("150")
    check(!month.estimatedAllocation)
    full.changePercent(month,month).expect("0")
    val zero = BigDecimal.ZERO
    val amounts = BillAmounts(zero,zero,zero,zero,zero,zero)
    val mh = MhAccount(MhCategory.RESIDENTIAL,2.toBigDecimal(),Phase.SINGLE,false,Payment.POSTPAID,zero)
    (projection.price(mh,amounts) as Tariff.Calculation).netBeforeUtilityRounding.expect("1306")
    check((projection.price(mh) as Tariff.Calculation).netBeforeUtilityRounding == null)
    val up = UpAccount(UpLicensee.KESCO,UpCategory.RURAL,2.toBigDecimal(),Demand.ContractOnly,Payment.POSTPAID)
    val upPrice = projection.price(up,amounts) as Tariff.Calculation
    upPrice.subtotal.expect("707.50")
    check(Issue.UP_START_UNCONFIRMED in upPrice.issues)
    val faster = (0..30).map { r(it,1000+20*it) }
    val high = History.build("A","import",faster,at(10)).forecast(start).price(mh,amounts) as Tariff.Calculation
    check(Issue.MH_RATE_CONFLICT in high.issues)
    val changed = (0..30).map { r(it,1000+minOf(it,7)*10+maxOf(it-7,0)*20) }
    check(Limitation.VARIABLE_USAGE in History.build("A","import",changed,at(9)).forecast(start).limits)
    val score = backtest("A","import",changed,start,at(14),at(30))!!
    score.predicted.expect("530")
    score.actual.expect("530")
    score.absoluteError.expect("0")
    score.baseline.expect("450")
    score.baselineError.expect("80")
    val delayed = changed[12].copy(value = BigDecimal.ZERO,availableAt = at(18))
    History.build("A","import",changed+delayed,at(14)).forecast(start).projectedKWh.expect("530")
    check(backtest("A","import",changed+delayed,start,at(14),at(30)) == null)
    check(backtest("A","import",changed,start,at(14),at(29)) == null)
    println("Usage interval, trend, forecast, tariff and historical replay checks passed.")
}
