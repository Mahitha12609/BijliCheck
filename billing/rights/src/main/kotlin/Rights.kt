package bijlicheck.billing.rights

import java.math.BigDecimal
import java.time.*
import java.time.temporal.ChronoUnit

private val india = ZoneId.of("Asia/Kolkata")
private fun Instant.day() = atZone(india).toLocalDate()
enum class Licensee { DVVNL, MVVNL, PVVNL, PuVVNL, KESCO, MSEDCL }
enum class Mode { PREPAID, POSTPAID }
enum class Cause { UNPAID_BILL, CREDIT_EXHAUSTION, OUTAGE, UNKNOWN, OTHER }
enum class Status { POSSIBLE_VIOLATION, NO_ISSUE_FOUND, UNABLE_TO_VERIFY, GUIDANCE }
data class Finding(val rule: String, val source: String, val status: Status, val detail: String)
data class Report(val findings: List<Finding>) {
    val status = when {
        findings.any { it.status == Status.POSSIBLE_VIOLATION } -> Status.POSSIBLE_VIOLATION
        findings.any { it.status == Status.UNABLE_TO_VERIFY } -> Status.UNABLE_TO_VERIFY
        else -> Status.NO_ISSUE_FOUND
    }
}

/** Caller confirms applicability from the source register for this licensee and interval. */
data class Coverage(val licensee: Licensee, val from: LocalDate, val untilExclusive: LocalDate,
                    val version: String = Rights.VERSION)
data class Event(val account: String, val licensee: Licensee?, val residential: Boolean?,
                 val at: Instant, val mode: Mode?, val cause: Cause, val coverage: Coverage?,
                 val smart: Boolean = false, val evidenceIds: List<String> = emptyList())

/** Null denotes missing evidence. False denotes an established negative fact.
 * holiday returns true for a verified public holiday, false for a verified ordinary date.
 * UP nextWorkingDay must come from the applicable official calendar.
 */
data class BillEvidence(
    val billDateOrUpDispatch: LocalDate? = null, val due: LocalDate? = null,
    val writtenNotice: Boolean? = null, val served: Instant? = null,
    val separateNotice: Boolean? = null, val digital: Boolean? = null, val delivered: Boolean? = null,
    val noticedCutoff: LocalDate? = null, val defaultConfirmed: Boolean? = null,
    val courtStay: Boolean? = null, val disputePending: Boolean? = null,
    val claimed: BigDecimal? = null, val monthlyAveragePaid: BigDecimal? = null,
    val protestDeposit: BigDecimal? = null, val firstDue: LocalDate? = null,
    val continuousArrears: Boolean? = null, val nextWorkingDay: LocalDate? = null
)

/** Distinct triggers. Use verified payment/recharge receipts, not unaffirmed bank debits.
 * centralWorkingTime must be measured from qualifying payment to restoredAt or observedAt
 * using a verified working calendar. An open event needs confirmation of continued cutoff.
 */
data class Restoration(val observedAt: Instant, val restoredAt: Instant? = null,
    val stillOffConfirmed: Boolean? = null, val rechargeCredited: Instant? = null,
    val qualifyingPayment: Instant? = null, val upCompleteApplication: Instant? = null,
    val centralWorkingTime: Duration? = null, val urban: Boolean? = null,
    val upPaymentRealised: Boolean? = null)

object Rights {
    const val VERSION = "domestic-2026-12-18"

    /** Prepaid cutoff from user-entered records. UP: no cut within the 3-day grace after the
     * balance reaches zero, and none on Sundays or public holidays. Other areas: guidance
     * until their state rules are added. A null answer means that fact was not recorded. */
    fun cutCheck(licensee: Licensee?, cutAt: Instant, zeroBalanceSince: LocalDate?,
                 holiday: (LocalDate) -> Boolean? = { null }): Finding {
        val inUp = licensee in setOf(Licensee.DVVNL, Licensee.MVVNL, Licensee.PVVNL, Licensee.PuVVNL, Licensee.KESCO)
        if (!inUp) return Finding("prepaid-cut", "UP-SOP 16.11.1", Status.GUIDANCE,
            "Prepaid cutoff rules for this area are not added yet.")
        val day = cutAt.day()
        val isHoliday = holiday(day)
        val graceDays = zeroBalanceSince?.let { ChronoUnit.DAYS.between(it, day) }
        val withinGrace = graceDays?.let { it <= 3 }
        val violated = day.dayOfWeek == DayOfWeek.SUNDAY || isHoliday == true || withinGrace == true
        val status = when {
            violated -> Status.POSSIBLE_VIOLATION
            withinGrace == null || isHoliday == null -> Status.UNABLE_TO_VERIFY
            else -> Status.NO_ISSUE_FOUND
        }
        return Finding("prepaid-cut", "UP-SOP 16.11.1", status,
            "Cut on $day: days since zero balance ${graceDays ?: "not recorded"} (3-day grace), " +
                "holiday ${isHoliday ?: "not recorded"}.")
    }

    fun check(event: Event, bill: BillEvidence = BillEvidence(), balanceAtCut: BigDecimal? = null,
              restoration: Restoration? = null, holiday: (LocalDate) -> Boolean? = { null }): Report {
        val out = mutableListOf<Finding>()
        fun test(rule: String, source: String, compliant: Boolean?, detail: String) {
            out += Finding(rule, source, when(compliant) {
                true -> Status.NO_ISSUE_FOUND
                false -> Status.POSSIBLE_VIOLATION
                null -> Status.UNABLE_TO_VERIFY
            }, detail)
        }
        val day = event.at.day()
        val coverage = event.coverage
        val prepaid = event.mode == Mode.PREPAID && event.cause == Cause.CREDIT_EXHAUSTION
        val postpaid = event.mode == Mode.POSTPAID && event.cause == Cause.UNPAID_BILL
        if (coverage == null || event.account.isBlank() || event.evidenceIds.none { it.isNotBlank() } ||
            event.licensee != coverage.licensee || coverage.version != VERSION ||
            day < coverage.from || day >= coverage.untilExclusive || event.residential != true ||
            !(prepaid || postpaid)) {
            test("scope", "IN56 / IN9", null, "Confirm account, mode, residential service, event cause, evidence and dated coverage.")
            return Report(out)
        }
        val mh = event.licensee == Licensee.MSEDCL
        if (prepaid) {
            test("exhaustion", if (mh) "IN9 / MH-CODE 17.3" else "IN9", balanceAtCut?.let { it.signum() <= 0 },
                "Confirmed usable balance at cutoff: ${balanceAtCut ?: "unknown"}")
        } else {
            test("default", "IN56(1)", bill.defaultConfirmed, "Nonpayment at cutoff must be established.")
            val clear = bill.served?.let { ChronoUnit.DAYS.between(it.day(), day) - 1 }
            val notice = when {
                bill.writtenNotice == false -> false
                bill.writtenNotice != true || clear == null -> null
                else -> clear >= 15
            }
            test("notice", if (mh) "IN56(1) / MH-CODE 16.5.10" else "IN56(1) / UP-13 9.3–9.4", notice,
                "Require 15 clear local dates after valid service. Observed: ${clear ?: "unknown"}.")
            if (mh) {
                test("separate", "MH-CODE 16.5.10", bill.separateNotice, "Separate notice may accompany the bill.")
                if (bill.digital != false) test("delivery", "MH-CODE 16.5.10",
                    if (bill.digital == true) bill.delivered else null, "Confirm delivery for digital service.")
            } else {
                test("stay", "UP-CODE 4.36(a)", bill.courtStay?.not(), "Check for a stay of the amount in the notice.")
                test("noticed-date", "UP-CODE 4.36(a)", bill.noticedCutoff?.let { day >= it }, "Compare with the noticed cutoff date.")
            }
            val due = bill.due
            val span = bill.billDateOrUpDispatch?.let { start -> due?.let { ChronoUnit.DAYS.between(start,it) } }
            test("bill-window", if (mh) "MH-CODE 16.5.1" else "UP-CODE 6.1(g)",
                span?.let { it >= (if (mh) 21 else 15) }, "Observed bill-to-due interval: ${span ?: "unknown"} days.")
            val effectiveDue = due?.let {
                when (if (it.dayOfWeek == DayOfWeek.SUNDAY) true else holiday(it)) {
                    true -> if (mh) it.plusDays(1) else bill.nextWorkingDay?.takeIf { next -> next > it }
                    false -> it
                    null -> null
                }
            }
            test("past-due", if (mh) "MH-CODE 16.5.2" else "UP-CODE 6.10", effectiveDue?.let { day > it },
                "Holiday-adjusted due date: ${effectiveDue ?: "unknown"}.")
            val amounts = listOfNotNull(bill.claimed, bill.monthlyAveragePaid, bill.protestDeposit)
            val dispute = when {
                bill.disputePending == false -> true
                bill.disputePending != true || amounts.size != 3 || amounts.any { it.signum() < 0 } -> null
                else -> amounts[2] < amounts[0].min(amounts[1])
            }
            test("protest", "IN56(1) proviso", dispute, "Pending dispute and sufficient payment under protest protect against cutoff.")
            val oldDebt = bill.firstDue?.takeIf { it <= day }?.let { day > it.plusYears(2) }
            test("arrears", "IN56(2)", when(oldDebt) { true -> bill.continuousArrears; false -> true; null -> null },
                "For older debt check when it first fell due and continuous arrears history.")
        }
        if (!mh && event.smart) {
            val local = event.at.atZone(india)
            val protected = local.hour >= 18 || local.hour < 8 || day.dayOfWeek == DayOfWeek.SUNDAY ||
                (day.dayOfWeek == DayOfWeek.SATURDAY && day.dayOfMonth in 8..14) || holiday(day) == true
            if (prepaid || (protected && day >= LocalDate.of(2026,5,27)))
                out += Finding("smart-guidance", if (prepaid) "UP-APR" else "UP-MAY", Status.GUIDANCE,
                    if (prepaid) "Historical FAQ described initial 30 days and subsequent 3-day emergency credit. Confirm applicability."
                    else "Utility FAQ identifies this time as protected. Confirm applicable utility practice.")
        }
        if (restoration != null) {
            val r = restoration
            val end = r.restoredAt ?: r.observedAt
            val timeline = end >= event.at && end <= r.observedAt && end.day() < coverage.untilExclusive &&
                (r.restoredAt != null || r.stillOffConfirmed == true)
            fun elapsed(trigger: Instant?) = trigger?.takeIf { timeline && it >= event.at && it <= end }
                ?.let { Duration.between(it,end) }
            fun limit(rule: String, source: String, measured: Duration?, hours: Long?) {
                test(rule, source, measured?.let { duration -> hours?.let { duration <= Duration.ofHours(it) } },
                    "Elapsed: ${measured ?: "unknown"}. Limit: ${hours ?: "unknown"} hours.")
            }
            if (prepaid) {
                val elapsed = elapsed(r.rechargeCredited)
                if (!mh) limit("prepaid-restore", "UP-SOP 16.11.1 / UP26 3.12.11", elapsed, 2)
                test("resume", if (mh) "MH-CODE 17.3 / IN9(3)" else "IN9(3)",
                    if (elapsed == null || r.restoredAt == null) null else true,
                    "Supply should resume on recharge. Confirm restoration time and cause of any delay.")
            } else {
                val elapsed = elapsed(r.qualifyingPayment)
                limit("central-restore", "IN9(2)", r.centralWorkingTime?.takeIf {
                    elapsed != null && !it.isNegative && it <= elapsed }, 6)
                if (!mh) limit("state-restore", "UP-CODE 4.39(c–d)", elapsed(r.upCompleteApplication)
                    ?.takeIf { r.upPaymentRealised == true }, 24)
                else if (r.qualifyingPayment == null || r.qualifyingPayment < event.at.atZone(india).plusMonths(6).toInstant())
                    limit("state-restore", "MH-CODE Annexure II item 4", elapsed, r.urban?.let { if(it) 8 else 24 })
                else test("state-restore", "MH-CODE Annexure II item 4", null, "Six-month scope exceeded.")
            }
        }
        return Report(out)
    }
}
