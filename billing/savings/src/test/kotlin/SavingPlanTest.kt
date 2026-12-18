package bijlicheck.billing.savings

import bijlicheck.billing.tariff.*
import bijlicheck.billing.usage.*
import java.math.BigDecimal
import java.time.*

private fun n(v: String) = v.toBigDecimal()
private val z = BigDecimal.ZERO
private val start = LocalDate.parse("2026-09-01")
private fun at(day: Long) = start.plusDays(day).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant()
private fun history(daily: Int = 5, asOf: Instant = at(10)) = History.build("A","import",(0L..10L).map {
    Reading("A","meter","original","import",at(it),at(it),(1000+it*daily).toBigDecimal())
},asOf)
private val home = MhAccount(MhCategory.RESIDENTIAL,n("2"),Phase.SINGLE,false,Payment.POSTPAID,z)
private val known = BillAmounts(z,z,z,z,z,z)
private val fan = Appliance("f","Fan",InputSource.MEASURED,n("1000"),n("2"),n("0.5"))
private val pump = fan.copy(id="p",name="Pump")
private val cut = Choice("f",Action.REDUCE_RUNTIME)
private val shift = Choice("f",Action.SHIFT_TO_SOLAR)
private fun BigDecimal?.expect(value: String) = check(this?.compareTo(n(value)) == 0) { "Expected $value, got $this" }

fun main() {
    val h = history()
    val combo = setOf(cut,Choice("p",Action.REDUCE_RUNTIME))
    val plan = SavingPlan.build(h,start,listOf(fan,pump),home,false,combo) { known }
    plan.usage.projectedKWh.expect("150")
    check(plan.daysRemaining == 20L)
    plan.ranked.first().estimatedSavingINR.expect("372")
    plan.selected.savedKWh.expect("60")
    plan.selected.revisedKWh.expect("90")
    plan.selected.estimatedSavingINR.expect("675.60")
    // Scenarios independently priced across the 100-unit threshold. Taxes can vary by scenario.
    val varying = SavingPlan.build(h,start,listOf(fan),home,false,setOf(cut)) { known.copy(dutyAndTaxes = it) }
    varying.selected.estimatedSavingINR.expect("402")
    val tod = fan.copy(targetHours=n("1"),shiftHours=n("1.5"),outsideSolarHours=n("1.5"))
    val shiftOnly = SavingPlan.build(h,start,listOf(tod),home.copy(eligibleSolarKWh=n("10")),true,setOf(shift)) { known }
    shiftOnly.selected.savedKWh.expect("0")
    shiftOnly.selected.shiftedKWh.expect("30")
    shiftOnly.selected.estimatedSavingINR.expect("25.50")
    val joint = SavingPlan.build(h,start,listOf(tod),home.copy(eligibleSolarKWh=n("10")),true,setOf(cut,shift)) { known }
    joint.selected.savedKWh.expect("20")
    joint.selected.shiftedKWh.expect("10")
    joint.selected.estimatedSavingINR.expect("256.50")
    check(joint.ranked.first().choices == setOf(cut))
    fun limit(a: Appliance,expected: Limit) {
        val result = SavingPlan.build(h,start,listOf(a),home,false,setOf(cut)) { known }
        check(expected in result.selected.limits && result.selected.estimatedSavingINR == null)
    }
    limit(fan.copy(watts=null),Limit.MISSING_INPUT)
    limit(fan.copy(hours=null),Limit.MISSING_INPUT)
    limit(fan.copy(hours=n("25")),Limit.INVALID_INPUT)
    limit(fan.copy(targetHours=n("3")),Limit.INVALID_INPUT)
    limit(fan.copy(watts=n("5000")),Limit.EXCEEDS_FORECAST)
    check(Limit.NO_TIME_RATE in SavingPlan.build(h,start,listOf(tod),home,false,setOf(shift)) { known }.selected.limits)
    val partial = SavingPlan.build(h,start,listOf(fan),home,false,setOf(cut))
    partial.selected.savedKWh.expect("30")
    check(partial.selected.estimatedSavingINR == null && Limit.INCOMPLETE_TARIFF in partial.selected.limits)
    val conflict = SavingPlan.build(history(12),start,listOf(fan),home,false,setOf(cut)) { known }
    check(conflict.selected.estimatedSavingINR == null)
    val up = UpAccount(UpLicensee.KESCO,UpCategory.RURAL,n("2"),Demand.ContractOnly,Payment.POSTPAID)
    val rural = SavingPlan.build(h,start,listOf(fan),up,setOf(cut)) { known }
    rural.selected.estimatedSavingINR.expect("115.50")
    check(Limit.PROVISIONAL_UP in rural.selected.limits)
    val mid = SavingPlan.build(history(asOf=at(10).plusSeconds(3600)),start,listOf(fan),home,false,setOf(cut)) { known }
    check(mid.daysRemaining == 19L)
    mid.selected.savedKWh.expect("28.5")
    check(Limit.NO_FORECAST in SavingPlan.build(history(asOf=at(19)),start,listOf(fan),home,false).limits)
    check(Limit.NO_APPLIANCE_DATA in SavingPlan.build(h,start,emptyList(),home,false).limits)
    check(Limit.INVALID_INPUT in SavingPlan.build(h,start,listOf(fan,fan),home,false).limits)
    println("Saving plan scenario, ranking, tariff boundary, overlap and missing-data checks passed.")
}
