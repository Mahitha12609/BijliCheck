package bijlicheck.billing.prepaid

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.LocalDate

/** Independent import-register readings for the same meter at local midnight. */
data class Cutoff(val account: String, val meter: String, val date: LocalDate, val kWh: BigDecimal)

data class DeductionCheck(
    val state: State, val observed: BigDecimal, val expected: BigDecimal? = null,
    val difference: BigDecimal? = null, val calculation: Tariff? = null,
    val alert: Alert? = null
)

/** Outside the tolerance the state becomes DIFFERENCE and an alert is raised. */
fun DeductionCheck.significant(percent: BigDecimal = BigDecimal("10")): Boolean {
    val expected = expected ?: return false
    if (expected.signum() == 0) return observed.signum() > 0
    val margin = expected.abs().multiply(percent).divide(100.toBigDecimal())
    return state == State.DIFFERENCE && difference != null && difference.abs() > margin
}

private fun Audit.compareCharges(
    observed: BigDecimal, expected: BigDecimal?, key: String, calculation: Tariff? = null
): DeductionCheck {
    if (expected == null || warnings.isNotEmpty()) {
        return DeductionCheck(State.INCOMPLETE, observed, calculation = calculation)
    }
    val delta = observed - expected
    val status = when {
        delta.signum() == 0 -> State.MATCHED
        delta.abs() < BigDecimal("0.01") -> State.INCOMPLETE
        else -> State.DIFFERENCE
    }
    val alert = if (status == State.DIFFERENCE) Alert(window.account, "DEDUCTION", key) else null
    return DeductionCheck(status, observed, expected, delta, calculation, alert)
}

/** Compare all posted deduction components with independently established daily amounts.
 * Missing days mean unknown. A monthly slab schedule cannot simply restart each day.
 */
fun Audit.checkDays(expectedByDay: Map<LocalDate, BigDecimal>): Map<LocalDate, DeductionCheck> {
    val posted = deductions.groupBy { it.occurred.atZone(india).toLocalDate() }
    return (posted.keys + expectedByDay.keys).sorted().associateWith { day ->
        val expected = expectedByDay[day]?.takeIf {
            day >= window.start && day < window.endExclusive && it.signum() >= 0
        }
        compareCharges(posted[day].orEmpty().sumOf { it.amount }, expected, day.toString())
    }
}

/** All non-energy charges must cover exactly this interval. Recharges and wallet adjustments
 * are reconciled separately. Do not count them again as tariff credits or arrears.
 */
class MeterPeriod(
    val first: Cutoff, val last: Cutoff, val multiplier: BigDecimal, val amounts: BillAmounts
) {
    fun check(audit: Audit, account: UpAccount) = compare(audit, account.payment) {
        Uppcl.calculate(it, account, amounts)
    }

    fun check(audit: Audit, account: MhAccount) = compare(audit, account.payment) {
        Msedcl.calculate(it, account, amounts)
    }

    private fun compare(audit: Audit, payment: Payment, calculate: (Cycle) -> Tariff): DeductionCheck {
        val period = audit.window
        if (payment != Payment.PREPAID || first.account != period.account || last.account != period.account ||
            first.meter.isBlank() || first.meter != last.meter || first.date != period.start ||
            last.date != period.endExclusive || first.kWh.signum() < 0 || last.kWh < first.kWh ||
            multiplier.signum() <= 0) return DeductionCheck(State.INCOMPLETE, audit.deducted)
        val cycle = Cycle(first.date, last.date, (last.kWh - first.kWh) * multiplier)
        val result = calculate(cycle)
        return audit.compareCharges(audit.deducted, (result as? Tariff.Calculation)?.netBeforeUtilityRounding,
            first.date.toString() + "/" + last.date, result)
    }
}
