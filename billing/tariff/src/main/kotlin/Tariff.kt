package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.time.LocalDate

/** One normal monthly cycle in local billing dates. All amounts are INR. */
data class Cycle(val start: LocalDate, val endExclusive: LocalDate, val kWh: BigDecimal)

enum class Payment { POSTPAID, PREPAID, PROMPT_POSTPAID }
enum class Phase { SINGLE, THREE }
enum class ApLicensee { APEPDCL, APSPDCL, APCPDCL }
enum class UpLicensee { DVVNL, MVVNL, PVVNL, PuVVNL, KESCO }
enum class UpCategory { RURAL, OTHER_METERED, RURAL_LIFELINE, OTHER_LIFELINE }
enum class MhCategory { RESIDENTIAL, BPL }

sealed class Demand {
    object ContractOnly : Demand()
    object ReaderMissedMaximum : Demand()
    object SelfReadingWithoutProof : Demand()
    data class Recorded(val maximumKw: BigDecimal) : Demand()
}

/** Use the confirmed supply category. Prompt payment requires no arrears. */
data class UpAccount(
    val licensee: UpLicensee,
    val category: UpCategory,
    val contractedKw: BigDecimal,
    val demand: Demand,
    val payment: Payment,
    val previousFullYearActualKWh: BigDecimal? = null,
    val hasArrears: Boolean? = null
)

/** A metered home in Andhra Pradesh. */
data class ApAccount(val licensee: ApLicensee, val contractedKw: BigDecimal)

/** BPL requires verified individual status and an established full-year history.
 * Enter zero eligible solar units only when no time-of-day rebate applies.
 */
data class MhAccount(
    val category: MhCategory,
    val sanctionedKw: BigDecimal,
    val phase: Phase,
    val urbanDivision: Boolean,
    val payment: Payment,
    val eligibleSolarKWh: BigDecimal?,
    val previousFullYearKWh: BigDecimal? = null,
    val digitalPayment: Boolean = false,
    val paymentDaysFromIssue: Int? = null
)

/** Externally established period amounts. Null means unknown. Credits are positive. */
data class BillAmounts(
    val fuelAdjustment: BigDecimal? = null,
    val dutyAndTaxes: BigDecimal? = null,
    val otherCurrentCharges: BigDecimal? = null,
    val arrears: BigDecimal? = null,
    val credits: BigDecimal? = null,
    val previousRounding: BigDecimal? = null
)

enum class Charge {
    FIXED, CUSTOMER, URBAN, EXTRA_LOAD, ENERGY, ENERGY_LESS_SUBSIDY, WHEELING, EXCESS_DEMAND, SOLAR_REBATE,
    PREPAID_REBATE, PROMPT_REBATE, DIGITAL_DISCOUNT, FUEL, TAXES, OTHER,
    ARREARS, CREDITS, PRIOR_ROUNDING, ELECTRICITY_DUTY, TRUE_UP
}

enum class TgCategory { LT_I_A, LT_I_B_i, LT_I_B_ii }

data class TgAccount(val contractedKw: BigDecimal, val category: TgCategory? = null, val recordedMd: BigDecimal? = null)

data class Line(
    val charge: Charge,
    val quantity: BigDecimal,
    val unitRate: BigDecimal,
    val slabStartExclusiveKWh: Int? = null
) {
    val amount: BigDecimal get() = quantity * unitRate
}

enum class Issue {
    INVALID_INPUT, NON_MONTHLY_CYCLE, OUTSIDE_SCHEDULE, UNSUPPORTED_LOAD,
    CHECK_CATEGORY, NEED_HISTORY, UP_START_UNCONFIRMED, AP_RATES_UNCONFIRMED, MH_RATE_CONFLICT,
    NEED_TOD_DATA, NEED_PAYMENT_DETAILS, NEED_FUEL, NEED_TAXES, NEED_OTHER_CHARGES,
    NEED_ARREARS, NEED_CREDITS, NEED_PRIOR_ROUNDING, CHECK_DISCOUNT_COMBINATION,
    MD_EXCEEDS_CONTRACTED
}

sealed class Result {
    data class Unsupported(val reason: Issue) : Result()

    /** Sum only the returned lines. A subtotal can be provisional or incomplete.
     * Net is available only when no required input or calculation is disputed.
     */
    class Calculation internal constructor(
        val cycle: Cycle,
        val licensee: String,
        val category: String,
        val sourceIds: List<String>,
        val lines: List<Line>,
        val issues: Set<Issue>
    ) : Result() {
        fun amount(charge: Charge) = lines.filter { it.charge == charge }.sumOf { it.amount }
        val subtotal = lines.sumOf { it.amount }
        /** Net before rounding. Null when substantive issues exist; advisory issues like
         * MD_EXCEEDS_CONTRACTED leave it intact. */
        val netBeforeUtilityRounding = subtotal.takeIf {
            issues.none { it in setOf(Issue.UP_START_UNCONFIRMED, Issue.AP_RATES_UNCONFIRMED,
                Issue.MH_RATE_CONFLICT, Issue.CHECK_CATEGORY, Issue.CHECK_DISCOUNT_COMBINATION,
                Issue.NEED_FUEL, Issue.NEED_TAXES, Issue.NEED_OTHER_CHARGES,
                Issue.NEED_ARREARS, Issue.NEED_CREDITS, Issue.NEED_PRIOR_ROUNDING) }
        }
    }
}

internal fun invalidCycle(cycle: Cycle, earliest: LocalDate): Issue? = when {
    cycle.kWh.signum() < 0 || cycle.endExclusive <= cycle.start -> Issue.INVALID_INPUT
    cycle.start < earliest || cycle.endExclusive > LocalDate.of(2027, 4, 1) -> Issue.OUTSIDE_SCHEDULE
    cycle.endExclusive != cycle.start.plusMonths(1) -> Issue.NON_MONTHLY_CYCLE
    else -> null
}

internal class Ledger(val cycle: Cycle) {
    private val lines = mutableListOf<Line>()
    val issues = mutableSetOf<Issue>()
    fun total() = lines.sumOf { it.amount }
    fun totalEnergy() = lines.filter { it.charge == Charge.ENERGY }.sumOf { it.amount }

    fun add(charge: Charge, amount: BigDecimal, quantity: BigDecimal = BigDecimal.ONE) {
        lines.add(Line(charge, quantity, amount))
    }

    // Each pair is the exclusive lower bound and the marginal price in paise.
    fun slabs(charge: Charge, vararg rates: Pair<Int, Int>) {
        rates.forEachIndexed { i, (start, paise) ->
            val upper = rates.getOrNull(i + 1)?.first?.toBigDecimal() ?: cycle.kWh
            val used = cycle.kWh.min(upper) - start.toBigDecimal()
            if (used.signum() > 0) lines.add(Line(charge, used, paise.toBigDecimal().movePointLeft(2), start))
        }
    }

    fun finish(bill: BillAmounts, licensee: String, category: String, sources: List<String>): Result {
        if (listOfNotNull(bill.credits, bill.arrears).any { it.signum() < 0 }) {
            return Result.Unsupported(Issue.INVALID_INPUT)
        }
        fun include(charge: Charge, amount: BigDecimal?, missing: Issue) {
            if (amount == null) issues.add(missing) else add(charge, amount)
        }
        include(Charge.FUEL, bill.fuelAdjustment, Issue.NEED_FUEL)
        include(Charge.TAXES, bill.dutyAndTaxes, Issue.NEED_TAXES)
        include(Charge.OTHER, bill.otherCurrentCharges, Issue.NEED_OTHER_CHARGES)
        include(Charge.ARREARS, bill.arrears, Issue.NEED_ARREARS)
        include(Charge.CREDITS, bill.credits?.negate(), Issue.NEED_CREDITS)
        include(Charge.PRIOR_ROUNDING, bill.previousRounding, Issue.NEED_PRIOR_ROUNDING)
        return Result.Calculation(cycle, licensee, category, sources, lines.toList(), issues.toSet())
    }
}
