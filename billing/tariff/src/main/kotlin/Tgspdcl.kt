package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.time.LocalDate

/** TGSPDCL LT-I domestic tariff 2026-27 (Telangana). */
object Tgspdcl {
    fun calculate(cycle: Cycle, account: TgAccount, bill: BillAmounts = BillAmounts()): Result {
        invalidCycle(cycle, LocalDate.of(2026, 4, 1))?.let { return Result.Unsupported(it) }
        if (account.contractedKw.signum() <= 0) return Result.Unsupported(Issue.INVALID_INPUT)
        val category = account.category ?: when {
            cycle.kWh <= 100.toBigDecimal() -> TgCategory.LT_I_A
            cycle.kWh <= 200.toBigDecimal() -> TgCategory.LT_I_B_i
            else -> TgCategory.LT_I_B_ii
        }
        val ledger = Ledger(cycle)
        // Energy slabs in paise
        when (category) {
            TgCategory.LT_I_A -> ledger.slabs(Charge.ENERGY, 0 to 195, 50 to 310)
            TgCategory.LT_I_B_i -> ledger.slabs(Charge.ENERGY, 0 to 340, 100 to 480)
            TgCategory.LT_I_B_ii -> ledger.slabs(Charge.ENERGY, 0 to 510, 200 to 770, 300 to 900, 400 to 950, 800 to 1000)
        }
        // Fixed charge: Rs 10 per kW. Use max(contracted, recorded MD) when available.
        val demandKw = account.recordedMd?.let { maxOf(account.contractedKw, it) } ?: account.contractedKw
        ledger.add(Charge.FIXED, 10.toBigDecimal(), demandKw)
        if (account.recordedMd != null && account.recordedMd > account.contractedKw) {
            ledger.issues.add(Issue.MD_EXCEEDS_CONTRACTED)
        }
        // Customer charge by unit slabs
        val customer = when {
            cycle.kWh <= 50.toBigDecimal() -> 40
            cycle.kWh <= 100.toBigDecimal() -> 70
            else -> 90
        }.toBigDecimal()
        ledger.add(Charge.CUSTOMER, customer)
        // Electricity duty: Rs 0.06 per unit
        ledger.add(Charge.ELECTRICITY_DUTY, BigDecimal("0.06"), cycle.kWh)
        // True-up is not derivable from the tariff — never include in expected amounts
        return ledger.finish(bill, "TGSPDCL", category.name, listOf("TG-RATES-2026"))
    }

    /** Round a positive bill total to the nearest rupee (HALF_UP). */
    fun roundTotal(amount: BigDecimal): BigDecimal {
        require(amount.signum() >= 0)
        return amount.setScale(0, java.math.RoundingMode.HALF_UP)
    }

    /** Build the one-line maths string for a slab-based charge, e.g. "50×1.95 + 10×3.10 = 128.50". */
    fun slabMaths(lines: List<Line>): String {
        if (lines.isEmpty()) return ""
        val parts = lines.map {
            val q = it.quantity.stripTrailingZeros().toPlainString()
            val r = it.unitRate.toPlainString()  // paise rates always have 2 dp: "1.95", "3.10"
            "$q×$r"
        }
        val total = lines.sumOf { it.amount }.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
        return "${parts.joinToString(" + ")} = $total"
    }
}
