package bijlicheck.billing.prepaid

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

private val start = LocalDate.parse("2026-09-01")
private val end = start.plusMonths(1)
private val midnight = Instant.parse("2026-08-31T18:30:00Z")
private val cutoff = Instant.parse("2026-09-30T18:30:00Z")
private val window = Window("A", start, end, 500.toBigDecimal(), 580.toBigDecimal(), true)
private val credit = Event("A", Kind.RECHARGE, "r1", 200.toBigDecimal(), midnight, midnight, "sms1", "link")
private val deduction = Event("A", Kind.DEDUCTION, "d1", 120.toBigDecimal(),
    midnight.plusSeconds(60), midnight.plusSeconds(120), "sms2")
private val events = listOf(credit, deduction)
private val zero = BigDecimal.ZERO

private fun BigDecimal?.expect(value: String) {
    check(this?.compareTo(value.toBigDecimal()) == 0) { "Expected $value, got $this" }
}

private fun replay() {
    val original = PrepaidGuard.audit(window, events.reversed(), cutoff)
    check(original.state == State.MATCHED)
    original.expectedClosing.expect("580")
    val short = PrepaidGuard.audit(window.copy(closing = 550.toBigDecimal()), events, cutoff)
    short.difference.expect("-30")
    check(short.state == State.DIFFERENCE && short.alerts.size == 1)
    check(short.newAlerts(short.alerts).isEmpty())
    val duplicate = credit.copy(evidenceId = "again", received = midnight.plusSeconds(7), amount = "200.00".toBigDecimal())
    val mixed = events + listOf(duplicate, credit.copy(account = "B"),
        credit.copy(reference = "old", occurred = midnight.minusSeconds(1)),
        credit.copy(reference = "new", occurred = cutoff, received = cutoff))
    val deduplicated = PrepaidGuard.audit(window, mixed, cutoff)
    check(deduplicated.state == State.MATCHED && deduplicated.entries == original.entries)
    PrepaidGuard.audit(window, events + credit.copy(reference = "r2", linkId = "another"), cutoff)
        .expectedClosing.expect("780")
    val conflict = PrepaidGuard.audit(window, events + credit.copy(amount = 250.toBigDecimal()), cutoff)
    check(Warning.CONFLICT in conflict.warnings && conflict.expectedClosing == null)
    check(PrepaidGuard.audit(window.copy(historyComplete = false), events, cutoff).difference == null)
    check(PrepaidGuard.audit(window.copy(closing = null), events, cutoff).state == State.INCOMPLETE)
    check(PrepaidGuard.audit(window, events, midnight).state == State.INCOMPLETE)
    val broken = PrepaidGuard.audit(window, listOf(credit.copy(balanceAfter = 710.toBigDecimal()), deduction), cutoff)
    check(Warning.SNAPSHOT_MISMATCH in broken.warnings)
    val ambiguous = PrepaidGuard.audit(window, listOf(credit.copy(balanceAfter = 700.toBigDecimal()),
        deduction.copy(occurred = midnight)), cutoff)
    check(Warning.AMBIGUOUS_ORDER in ambiguous.warnings)
    val adjustments = listOf(credit.copy(kind = Kind.ADJUSTMENT_CREDIT, linkId = null),
        deduction.copy(kind = Kind.ADJUSTMENT_DEBIT))
    val adjusted = PrepaidGuard.audit(window, adjustments, cutoff)
    check(adjusted.state == State.MATCHED && adjusted.deducted.signum() == 0)
    check(runCatching { credit.copy(amount = "-1".toBigDecimal()) }.isFailure)
    check(runCatching { credit.copy(amount = "1.001".toBigDecimal()) }.isFailure)
}

private fun recharges() {
    val payment = credit.copy(kind = Kind.PAYMENT, reference = "p1", evidenceId = "bank")
    val late = credit.copy(occurred = cutoff.plusSeconds(120), received = cutoff.plusSeconds(200))
    val before = window.copy(closing = window.opening)
    val pending = PrepaidGuard.audit(before, listOf(payment, late), cutoff)
    check(pending.state == State.MATCHED && pending.recharges.single().state == State.PENDING)
    check(pending.alerts.size == 1 && pending.newAlerts(pending.alerts).isEmpty())
    val resolved = PrepaidGuard.audit(before, listOf(late, payment), cutoff.plusSeconds(300))
    check(resolved.recharges.single().state == State.MATCHED && resolved.alerts.isEmpty())
    resolved.expectedClosing.expect("500")
    fun status(vararg extra: Event) =
        PrepaidGuard.audit(window, listOf(payment) + extra, cutoff).recharges.single().state
    check(status(credit.copy(linkId = "wrong")) == State.PENDING)
    check(status(credit.copy(amount = 190.toBigDecimal())) == State.DISPUTED)
    check(status(credit, credit.copy(reference = "r2")) == State.DISPUTED)
    val missing = PrepaidGuard.audit(before, listOf(payment.copy(linkId = null)), cutoff)
    check(missing.recharges.single().state == State.INCOMPLETE)
}

private fun forecast() {
    val daily = (0L..29L).map { index ->
        val time = midnight.plusSeconds(index * 86400)
        deduction.copy(reference = "day$index", occurred = time, received = time, amount = 20.toBigDecimal())
    }
    val audit = PrepaidGuard.audit(window.copy(closing = 100.toBigDecimal()), daily.reversed() + credit, cutoff)
    val result = audit.forecast(end, true)
    result.daysLeft.expect("5")
    result.earliestDaysAtPeakSpend.expect("5")
    result.latestDaysAtMinimumSpend.expect("5")
    result.suggestedTopUp.expect("40")
    check(result.alert == null && audit.forecast(end, true, warningDays = 5).alert != null)
    check(audit.forecast(end.plusDays(1), true).status == ForecastStatus.STALE)
    check(audit.forecast(end, false).status == ForecastStatus.INCOMPLETE)
    val dormant = window.copy(closing = window.opening)
    check(PrepaidGuard.audit(dormant, emptyList(), cutoff).forecast(end, true).status == ForecastStatus.NO_SPEND)
    check(PrepaidGuard.audit(dormant.copy(start = end.minusDays(2)), emptyList(), cutoff)
        .forecast(end, true).status == ForecastStatus.SHORT_HISTORY)
    val exhausted = PrepaidGuard.audit(window.copy(opening = zero, closing = zero), emptyList(), cutoff)
    check(exhausted.forecast(end, true).status == ForecastStatus.EXHAUSTED)
    val expected = daily.indices.associate { start.plusDays(it.toLong()) to 20.toBigDecimal() }
    val findings = audit.checkDays(expected + (start to 15.toBigDecimal()))
    check(findings.size == 30 && findings.values.count { it.alert != null } == 1)
    findings.getValue(start).difference.expect("5")
    check(audit.checkDays(emptyMap()).values.all { it.state == State.INCOMPLETE })
    val uneven = PrepaidGuard.audit(window.copy(closing = 100.toBigDecimal()),
        listOf(deduction.copy(amount = 400.toBigDecimal())), cutoff).forecast(end, true)
    uneven.earliestDaysAtPeakSpend.expect("0.25")
    check(uneven.latestDaysAtMinimumSpend == null)
}

fun main() {
    replay()
    recharges()
    forecast()
    integration()
    smsScan()
    estimatesAndMismatch()
    println("Prepaid Guard replay, recharge matching, forecasts, text and tariff integration passed.")
}
