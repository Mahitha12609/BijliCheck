package bijlicheck.billing.savings

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import bijlicheck.billing.usage.History
import bijlicheck.billing.usage.Projection
import bijlicheck.billing.usage.forecast
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val zero = BigDecimal.ZERO
private val india = ZoneId.of("Asia/Kolkata")
enum class InputSource { MEASURED, LABEL_AND_RUNTIME_ESTIMATE }
enum class Action { REDUCE_RUNTIME, SHIFT_TO_SOLAR }
enum class Limit { NO_FORECAST, NO_FULL_DAYS, NO_APPLIANCE_DATA, MISSING_INPUT, INVALID_INPUT,
    NO_CHANGE_SELECTED, NO_TIME_RATE, NEED_TIME_PROFILE, EXCEEDS_FORECAST, INCOMPLETE_TARIFF, PROVISIONAL_UP }

/** Average active watts (or label approximation), equivalent full-power hours per day.
 * Feasible targets come from the household. Null means the action has not been proposed.
 * For a solar rebate account, reductions and shifts both come from outside solar hours.
 */
data class Appliance(val id: String, val name: String, val source: InputSource,
    val watts: BigDecimal?, val hours: BigDecimal?, val targetHours: BigDecimal? = null,
    val shiftHours: BigDecimal? = null, val outsideSolarHours: BigDecimal? = null)
data class Choice(val appliance: String, val action: Action)
data class Scenario(val choices: Set<Choice>, val savedKWh: BigDecimal?, val shiftedKWh: BigDecimal?,
    val revisedKWh: BigDecimal?, val revisedBill: Tariff?, val estimatedSavingINR: BigDecimal?,
    val limits: Set<Limit>)
data class Plan(val usage: Projection, val daysRemaining: Long, val appliances: List<Appliance>,
    val baselineBill: Tariff?, val ranked: List<Scenario>, val selected: Scenario,
    val limits: Set<Limit>)

object SavingPlan {
    /** amountsFor supplies projected cycle charges for each scenario, including taxes and FAC.
     * Unknown inputs propagate through the tariff engine. Do not insert zero for unknowns.
     */
    fun build(history: History, cycleStart: LocalDate, appliances: List<Appliance>,
              account: UpAccount, selected: Set<Choice> = emptySet(),
              amountsFor: (BigDecimal) -> BillAmounts = { BillAmounts() }): Plan =
        build(history, cycleStart, appliances, selected, false, null) { units, _ ->
            Uppcl.calculate(Cycle(cycleStart,cycleStart.plusMonths(1),units),account,amountsFor(units))
        }

    fun build(history: History, cycleStart: LocalDate, appliances: List<Appliance>,
              account: ApAccount, selected: Set<Choice> = emptySet(),
              amountsFor: (BigDecimal) -> BillAmounts = { BillAmounts() }): Plan =
        build(history, cycleStart, appliances, selected, false, null) { units, _ ->
            Apepdcl.calculate(Cycle(cycleStart,cycleStart.plusMonths(1),units),account,amountsFor(units))
        }

    /** solarEligible describes confirmed time-of-day eligibility. Zero baseline solar usage
     * alone does not establish eligibility. The profile must cover the full billing cycle.
     */
    fun build(history: History, cycleStart: LocalDate, appliances: List<Appliance>,
              account: MhAccount, solarEligible: Boolean, selected: Set<Choice> = emptySet(),
              amountsFor: (BigDecimal) -> BillAmounts = { BillAmounts() }): Plan =
        build(history, cycleStart, appliances, selected, solarEligible, account.eligibleSolarKWh) { units, solar ->
            Msedcl.calculate(Cycle(cycleStart,cycleStart.plusMonths(1),units),
                account.copy(eligibleSolarKWh = solar),amountsFor(units))
        }

    private fun build(history: History, start: LocalDate, appliances: List<Appliance>, selected: Set<Choice>,
                      solar: Boolean, solarUnits: BigDecimal?,
                      price: (BigDecimal,BigDecimal?) -> Tariff): Plan {
        val projection = history.forecast(start)
        val units = projection.projectedKWh
        val local = history.asOf.atZone(india)
        val first = local.toLocalDate().plusDays(if (local.toLocalTime() == LocalTime.MIDNIGHT) 0 else 1)
        val days = ChronoUnit.DAYS.between(first,start.plusMonths(1)).coerceAtLeast(0)
        val base = units?.let { price(it,solarUnits) }
        val inputs = appliances.associateBy { it.id }
        val limits = buildSet {
            if (units == null) add(Limit.NO_FORECAST)
            if (days == 0L) add(Limit.NO_FULL_DAYS)
            if (appliances.isEmpty()) add(Limit.NO_APPLIANCE_DATA)
            if (inputs.size != appliances.size || inputs.keys.any(String::isBlank)) add(Limit.INVALID_INPUT)
            if (!solar && solarUnits != null && solarUnits.signum() != 0) add(Limit.INVALID_INPUT)
        }
        fun scenario(choices: Set<Choice>): Scenario {
            fun blocked(limit: Limit) = Scenario(choices,null,null,null,null,null,limits+limit)
            if (limits.isNotEmpty()) return blocked(limits.first())
            if (choices.isEmpty()) return blocked(Limit.NO_CHANGE_SELECTED)
            var saved = zero
            var shifted = zero
            var active = zero
            for ((id, group) in choices.groupBy { it.appliance }) {
                val a = inputs[id] ?: return blocked(Limit.INVALID_INPUT)
                val watts = a.watts ?: return blocked(Limit.MISSING_INPUT)
                val hours = a.hours ?: return blocked(Limit.MISSING_INPUT)
                if (watts.signum() <= 0 || hours.signum() <= 0 || hours > 24.toBigDecimal())
                    return blocked(Limit.INVALID_INPUT)
                val factor = watts.movePointLeft(3)*days.toBigDecimal()
                active += hours*factor
                var reduced = zero
                if (group.any { it.action == Action.REDUCE_RUNTIME }) {
                    val target = a.targetHours ?: return blocked(Limit.MISSING_INPUT)
                    if (target.signum() < 0 || target >= hours) return blocked(Limit.INVALID_INPUT)
                    reduced = hours-target
                    saved += reduced*factor
                }
                val outside = if (solar) a.outsideSolarHours ?: return blocked(Limit.NEED_TIME_PROFILE) else hours
                if (outside > hours || outside < reduced || outside.signum() < 0) return blocked(Limit.INVALID_INPUT)
                if (group.any { it.action == Action.SHIFT_TO_SOLAR }) {
                    if (!solar) return blocked(Limit.NO_TIME_RATE)
                    val move = a.shiftHours ?: return blocked(Limit.MISSING_INPUT)
                    if (move.signum() <= 0 || move > outside || move + hours - outside > 8.toBigDecimal())
                        return blocked(Limit.INVALID_INPUT)
                    shifted += move.min(outside-reduced)*factor
                }
            }
            val remaining = projection.dailyRate!! * days.toBigDecimal()
            if (active > remaining || saved > units!!) return blocked(Limit.EXCEEDS_FORECAST)
            val revised = units-saved
            if (solar && (solarUnits == null || solarUnits+shifted > revised)) return blocked(Limit.NEED_TIME_PROFILE)
            val after = price(revised,solarUnits?.plus(shifted))
            val calculations = listOfNotNull(base as? Tariff.Calculation,after as? Tariff.Calculation)
            val issues = calculations.flatMap { it.issues }.toSet()
            val status = when {
                calculations.size != 2 || (issues - Issue.UP_START_UNCONFIRMED).isNotEmpty() -> setOf(Limit.INCOMPLETE_TARIFF)
                issues.isNotEmpty() -> setOf(Limit.PROVISIONAL_UP)
                else -> emptySet()
            }
            val amount = if (Limit.INCOMPLETE_TARIFF in status) null else calculations[0].subtotal-calculations[1].subtotal
            return Scenario(choices,saved,shifted,revised,after,amount,status)
        }
        val candidates = appliances.flatMap { a -> buildList {
            if (a.targetHours != null) add(Choice(a.id,Action.REDUCE_RUNTIME))
            if (a.shiftHours != null && solar) add(Choice(a.id,Action.SHIFT_TO_SOLAR))
        } }.distinct().map { scenario(setOf(it)) }.sortedWith(
            compareByDescending<Scenario> { it.estimatedSavingINR }.thenBy { it.choices.single().appliance }
                .thenBy { it.choices.single().action })
        return Plan(projection,days,appliances.toList(),base,candidates,scenario(selected.toSet()),limits)
    }
}
