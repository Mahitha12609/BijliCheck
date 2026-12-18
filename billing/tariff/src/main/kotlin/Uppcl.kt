package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** UP26 annexure I, general provisions 1, 5–7, 9, 11, 14 and LMV-1 3(a), 3(c). */
object Uppcl {
    fun calculate(cycle: Cycle, account: UpAccount, bill: BillAmounts = BillAmounts()): Result {
        // Earliest possible candidate only. Section 12.1.2 also requires publication evidence.
        invalidCycle(cycle, LocalDate.of(2026, 7, 10))?.let { return Result.Unsupported(it) }
        val history = account.previousFullYearActualKWh
        if (account.contractedKw.signum() <= 0 || (history != null && history.signum() < 0)) {
            return Result.Unsupported(Issue.INVALID_INPUT)
        }
        val load = account.contractedKw.setScale(0, RoundingMode.CEILING)
        if (load >= BigDecimal.TEN) return Result.Unsupported(Issue.UNSUPPORTED_LOAD)
        val floor = load * BigDecimal("0.75")
        val demand = when (val meter = account.demand) {
            Demand.ContractOnly, Demand.SelfReadingWithoutProof -> load
            Demand.ReaderMissedMaximum -> floor
            is Demand.Recorded -> {
                if (meter.maximumKw.signum() < 0) return Result.Unsupported(Issue.INVALID_INPUT)
                meter.maximumKw.max(floor)
            }
        }
        val ledger = Ledger(cycle)
        ledger.issues.add(Issue.UP_START_UNCONFIRMED)
        val fixedRate = when (account.category) {
            UpCategory.RURAL_LIFELINE, UpCategory.OTHER_LIFELINE -> {
                if (account.contractedKw.compareTo(BigDecimal.ONE) != 0 || cycle.kWh > 100.toBigDecimal() ||
                    (history != null && history > 1200.toBigDecimal())) return Result.Unsupported(Issue.CHECK_CATEGORY)
                if (history == null) return Result.Unsupported(Issue.NEED_HISTORY)
                ledger.slabs(Charge.ENERGY, 0 to 300)
                50
            }
            UpCategory.RURAL -> {
                ledger.slabs(Charge.ENERGY, 0 to 335, 100 to 385, 150 to 500, 300 to 550)
                90
            }
            UpCategory.OTHER_METERED -> {
                ledger.slabs(Charge.ENERGY, 0 to 550, 100 to 550, 150 to 600, 300 to 650)
                110
            }
        }.toBigDecimal()
        ledger.add(Charge.FIXED, fixedRate, demand)
        val rate = ledger.total()
        if (demand > load) ledger.add(Charge.EXCESS_DEMAND, fixedRate, demand - load)
        when (account.payment) {
            Payment.PREPAID -> ledger.add(Charge.PREPAID_REBATE, BigDecimal("-0.02"), rate)
            Payment.PROMPT_POSTPAID -> when (account.hasArrears) {
                null -> ledger.issues.add(Issue.NEED_PAYMENT_DETAILS)
                false -> if (bill.arrears != null && bill.arrears.signum() > 0) {
                    return Result.Unsupported(Issue.INVALID_INPUT)
                } else ledger.add(Charge.PROMPT_REBATE, BigDecimal("-0.01"), rate)
                true -> Unit
            }
            Payment.POSTPAID -> Unit
        }
        return ledger.finish(bill, account.licensee.name, account.category.name, listOf("UP26", "UP-PRESS"))
    }

    data class Rounding(val rounded: BigDecimal, val carryToNextBill: BigDecimal)

    /** Apply once to a complete positive bill, never to a provisional subtotal. */
    fun roundBill(amount: BigDecimal): Rounding {
        require(amount.signum() >= 0)
        val rounded = amount.setScale(0, RoundingMode.HALF_UP)
        return Rounding(rounded, amount - rounded)
    }
}
