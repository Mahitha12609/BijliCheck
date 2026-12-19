package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Andhra Pradesh LT category I(A), homes, for 2026-27. The three companies share one schedule.
 *
 * The rates come from two unofficial tariff sites that agree, and reproduce a real APEPDCL bill of September 2026 to
 * the paisa. They have not been read in the APERC order itself, so every result is provisional.
 * Energy is what the home pays. Bills print a higher energy charge and take a government subsidy off it.
 */
object Apepdcl {
    fun calculate(cycle: Cycle, account: ApAccount, bill: BillAmounts = BillAmounts()): Result {
        invalidCycle(cycle, LocalDate.of(2026, 4, 1))?.let { return Result.Unsupported(it) }
        if (account.contractedKw.signum() <= 0) return Result.Unsupported(Issue.INVALID_INPUT)
        val load = account.contractedKw.setScale(0, RoundingMode.CEILING)
        if (load > 75.toBigDecimal()) return Result.Unsupported(Issue.UNSUPPORTED_LOAD)
        val ledger = Ledger(cycle)
        ledger.issues.add(Issue.AP_RATES_UNCONFIRMED)
        ledger.add(Charge.FIXED, BigDecimal.TEN, load)
        ledger.slabs(Charge.ENERGY, 0 to 190, 30 to 300, 75 to 450, 125 to 600, 225 to 875, 400 to 975)
        val customer = listOf(30 to 25, 75 to 30, 125 to 45, 225 to 50).firstOrNull { cycle.kWh <= it.first.toBigDecimal() }?.second ?: 55
        ledger.add(Charge.CUSTOMER, customer.toBigDecimal())
        return ledger.finish(bill, account.licensee.name, "DOMESTIC", listOf("AP-UNOFFICIAL", "AP-BILL-2026-09"))
    }
}
