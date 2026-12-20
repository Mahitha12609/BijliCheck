package bijlicheck.billing.prepaid

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal val india = ZoneId.of("Asia/Kolkata")

enum class Kind { PAYMENT, RECHARGE, DEDUCTION, ADJUSTMENT_CREDIT, ADJUSTMENT_DEBIT }
enum class Component { ENERGY, FIXED, TAX, OTHER, COMBINED }
enum class State { MATCHED, DIFFERENCE, INCOMPLETE, PENDING, DISPUTED }
enum class Warning { MISSING_EVENTS, CONFLICT, MISSING_CLOSING, SNAPSHOT_MISMATCH, AMBIGUOUS_ORDER }

/** A confirmed event. Reference is the provider transaction ID, never a delivery ID.
 * Use a persistent local ID for a manual record. linkId is the shared payment reference
 * confirmed on the two records, never an amount or guessed match.
 */
data class Event(
    val account: String, val kind: Kind, val reference: String, val amount: BigDecimal,
    val occurred: Instant, val received: Instant, val evidenceId: String,
    val linkId: String? = null, val component: Component = Component.COMBINED,
    val balanceAfter: BigDecimal? = null
) {
    init {
        require(account.isNotBlank() && reference.isNotBlank() && evidenceId.isNotBlank())
        require(amount.signum() > 0 && amount.stripTrailingZeros().scale() <= 2)
        require(linkId == null || (linkId.isNotBlank() && kind in setOf(Kind.PAYMENT, Kind.RECHARGE)))
        require(kind == Kind.DEDUCTION || component == Component.COMBINED)
        require(kind != Kind.PAYMENT || balanceAfter == null)
    }

    internal fun sameEntry(other: Event) =
        occurred == other.occurred && amount.compareTo(other.amount) == 0 &&
            linkId == other.linkId && component == other.component &&
            balanceAfter?.stripTrailingZeros() == other.balanceAfter?.stripTrailingZeros()
}

/** Balances immediately before local midnight at each endpoint. Negative balances are valid. */
data class Window(
    val account: String, val start: LocalDate, val endExclusive: LocalDate,
    val opening: BigDecimal, val closing: BigDecimal?, val historyComplete: Boolean
) {
    init { require(account.isNotBlank() && endExclusive > start) }
    internal fun includes(event: Event): Boolean {
        val day = event.occurred.atZone(india).toLocalDate()
        return day >= start && day < endExclusive
    }
}

data class Recharge(val payment: Event, val credits: List<Event>, val state: State)
data class Alert(val account: String, val reason: String, val key: String)
class Audit internal constructor(
    val window: Window, val entries: List<Event>, val recharges: List<Recharge>,
    val warnings: Set<Warning>, val expectedClosing: BigDecimal?, val difference: BigDecimal?,
    val state: State, val alerts: Set<Alert>
) {
    val deductions = entries.filter { it.kind == Kind.DEDUCTION }
    val byComponent = deductions.groupBy { it.component }.mapValues { (_, events) -> events.sumOf { it.amount } }
    val deducted = deductions.sumOf { it.amount }
    fun newAlerts(previouslyActive: Set<Alert>) = alerts - previouslyActive
}

object PrepaidGuard {
    /** Payments whose linked credit never appears within `limit` after they occurred.
     * Each return keeps its own evidence reference for follow-up. */
    fun missingRecharges(audit: Audit, asOf: Instant, limit: java.time.Duration = java.time.Duration.ofHours(24)) =
        audit.recharges.filter {
            it.state == State.PENDING && it.payment.occurred.plus(limit) <= asOf
        }
    /** Replay with all known records as of a given instant. Pass later credits even for older windows. */
    fun audit(window: Window, events: List<Event>, asOf: Instant): Audit {
        val warnings = mutableSetOf<Warning>()
        if (!window.historyComplete || asOf < window.endExclusive.atStartOfDay(india).toInstant()) {
            warnings.add(Warning.MISSING_EVENTS)
        }
        if (window.closing == null) warnings.add(Warning.MISSING_CLOSING)
        val groups = events.filter {
            it.account == window.account && it.received <= asOf && it.occurred <= asOf
        }.groupBy { it.kind to it.reference }
        val conflicts = mutableSetOf<String>()
        val unique = groups.values.mapNotNull { deliveries ->
            val first = deliveries.minBy { it.received }
            if (deliveries.all { first.sameEntry(it) }) first else {
                if (deliveries.any(window::includes)) warnings.add(Warning.CONFLICT)
                conflicts.addAll(deliveries.mapNotNull { it.linkId })
                null
            }
        }.sortedWith(compareBy({ it.occurred }, { it.kind }, { it.reference }))
        val entries = unique.filter(window::includes)
        val payments = unique.filter { it.kind == Kind.PAYMENT }.groupBy { it.linkId }
        val credits = unique.filter { it.kind == Kind.RECHARGE }.groupBy { it.linkId }
        val alerts = mutableSetOf<Alert>()
        val recharges = entries.filter { it.kind == Kind.PAYMENT }.map { payment ->
            val key = payment.linkId
            val candidates = if (key == null) emptyList() else credits[key].orEmpty()
            val state = when {
                key == null -> State.INCOMPLETE
                key in conflicts || payments[key]?.size != 1 || candidates.size > 1 -> State.DISPUTED
                candidates.isEmpty() -> State.PENDING
                candidates.single().occurred < payment.occurred -> State.DISPUTED
                candidates.single().amount.compareTo(payment.amount) != 0 -> State.DISPUTED
                else -> State.MATCHED
            }
            if (state == State.PENDING || state == State.DISPUTED) {
                alerts.add(Alert(window.account, state.name, payment.reference))
            }
            Recharge(payment, candidates, state)
        }

        var balance = window.opening
        // Simultaneous events have no reliable ordering for checking intermediate balances.
        for (batch in entries.filter { it.kind != Kind.PAYMENT }.groupBy { it.occurred }.values) {
            for (event in batch) {
                balance += when (event.kind) {
                    Kind.RECHARGE, Kind.ADJUSTMENT_CREDIT -> event.amount
                    Kind.DEDUCTION, Kind.ADJUSTMENT_DEBIT -> event.amount.negate()
                    Kind.PAYMENT -> error("Payment cannot alter utility balance")
                }
            }
            val after = batch.singleOrNull()?.balanceAfter
            if (batch.size > 1 && batch.any { it.balanceAfter != null }) warnings.add(Warning.AMBIGUOUS_ORDER)
            if (after != null && after.compareTo(balance) != 0) warnings.add(Warning.SNAPSHOT_MISMATCH)
        }
        val expected = balance.takeUnless { Warning.CONFLICT in warnings || Warning.MISSING_EVENTS in warnings }
        val delta = if (expected != null && window.closing != null) window.closing - expected else null
        val state = when {
            warnings.isNotEmpty() || delta == null -> State.INCOMPLETE
            delta.signum() != 0 -> State.DIFFERENCE
            else -> State.MATCHED
        }
        if (state == State.DIFFERENCE || Warning.SNAPSHOT_MISMATCH in warnings) {
            alerts.add(Alert(window.account, "BALANCE", window.start.toString() + "/" + window.endExclusive))
        }
        return Audit(window, entries, recharges, warnings, expected, delta, state, alerts)
    }
}
