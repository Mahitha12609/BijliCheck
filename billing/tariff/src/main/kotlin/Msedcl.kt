package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.time.LocalDate

/** MH26 p.95 and Table 8, with MH-BASE pp.724–729 and 780–781. */
object Msedcl {
    fun calculate(cycle: Cycle, account: MhAccount, bill: BillAmounts = BillAmounts()): Result {
        invalidCycle(cycle, LocalDate.of(2026, 4, 1))?.let { return Result.Unsupported(it) }
        val kw = account.sanctionedKw
        val history = account.previousFullYearKWh
        val solar = account.eligibleSolarKWh
        val days = account.paymentDaysFromIssue
        if (kw.signum() <= 0 || (history != null && history.signum() < 0) ||
            (solar != null && (solar.signum() < 0 || solar > cycle.kWh)) || (days != null && days < 0)) {
            return Result.Unsupported(Issue.INVALID_INPUT)
        }
        if (kw >= 20.toBigDecimal()) return Result.Unsupported(Issue.UNSUPPORTED_LOAD)
        val ledger = Ledger(cycle)
        when (account.category) {
            MhCategory.RESIDENTIAL -> {
                val three = account.phase == Phase.THREE
                ledger.add(Charge.FIXED, (if (three) 435 else 130).toBigDecimal())
                // Below 20 kW there can be only one started 10 kW block above 10.
                if (three && kw > BigDecimal.TEN) ledger.add(Charge.EXTRA_LOAD, 215.toBigDecimal())
                ledger.slabs(Charge.ENERGY, 0 to 396, 100 to 1080, 300 to 1503, 500 to 1753)
                ledger.add(Charge.WHEELING, BigDecimal("1.60"), cycle.kWh)
                // Published 16.64 vs 15.03 + 1.60. Keep components visible, withhold the net.
                if (cycle.kWh > 300.toBigDecimal()) ledger.issues.add(Issue.MH_RATE_CONFLICT)
            }
            MhCategory.BPL -> {
                if (kw > BigDecimal("0.25") || (history != null && history > 360.toBigDecimal()) ||
                    account.phase != Phase.SINGLE) return Result.Unsupported(Issue.CHECK_CATEGORY)
                if (history == null) return Result.Unsupported(Issue.NEED_HISTORY)
                ledger.add(Charge.FIXED, 35.toBigDecimal())
                ledger.slabs(Charge.ENERGY, 0 to 148)
            }
        }
        val energy = ledger.totalEnergy()
        if (account.urbanDivision) ledger.add(Charge.URBAN, BigDecimal.TEN)
        if (solar == null) ledger.issues.add(Issue.NEED_TOD_DATA)
        else if (solar.signum() > 0) ledger.add(Charge.SOLAR_REBATE, BigDecimal("-0.85"), solar)

        val fuel = bill.fuelAdjustment
        val other = bill.otherCurrentCharges
        val prompt = account.payment == Payment.PROMPT_POSTPAID
        if (prompt && days == null) ledger.issues.add(Issue.NEED_PAYMENT_DETAILS)
        if (account.payment == Payment.PREPAID && fuel != null) {
            ledger.add(Charge.PREPAID_REBATE, BigDecimal("-0.02"), energy + fuel)
            if (account.digitalPayment || (solar != null && solar.signum() > 0)) {
                ledger.issues.add(Issue.CHECK_DISCOUNT_COMBINATION)
            }
        }
        if (fuel != null && other != null && solar != null && account.payment != Payment.PREPAID) {
            val base = ledger.total() + fuel + other
            if (base.signum() < 0 && (prompt || account.digitalPayment)) {
                return Result.Unsupported(Issue.INVALID_INPUT)
            }
            if (prompt && days != null && days <= 7) {
                ledger.add(Charge.PROMPT_REBATE, BigDecimal("-0.01"), base)
                if (account.digitalPayment) ledger.issues.add(Issue.CHECK_DISCOUNT_COMBINATION)
            }
            if (account.digitalPayment) {
                val discount = (base * BigDecimal("0.0025")).min(500.toBigDecimal())
                ledger.add(Charge.DIGITAL_DISCOUNT, discount.negate())
            }
        }
        return ledger.finish(bill, "MSEDCL", account.category.name, listOf("MH26", "MH-BASE", "MH-RATES"))
    }
}
