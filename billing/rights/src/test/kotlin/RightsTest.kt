package bijlicheck.billing.rights

import java.time.*
import java.math.BigDecimal

private fun instant(text: String) = LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Kolkata")).toInstant()
private val at = instant("2026-09-24T00:00")
private val start = LocalDate.parse("2026-07-01")
private val end = LocalDate.parse("2027-01-01")
private fun event(utility: Licensee) = Event("A", utility, true, at, Mode.POSTPAID, Cause.UNPAID_BILL,
    Coverage(utility,start,end), evidenceIds = listOf("utility-event"))
private val mh = event(Licensee.MSEDCL)
private val up = event(Licensee.KESCO)
private val bill = BillEvidence(start, start.plusDays(24), true, instant("2026-09-08T23:59"),
    true, true, true, start.plusDays(30), true, false, false, firstDue = start.plusDays(24))
private fun report(e: Event = mh, b: BillEvidence = bill, r: Restoration? = null) =
    Rights.check(e,b,restoration = r,holiday = { false })
private val pass = Status.NO_ISSUE_FOUND
private val flag = Status.POSSIBLE_VIOLATION
private val unknown = Status.UNABLE_TO_VERIFY
private fun Report.expect(rule: String, expected: Status) {
    val f = findings.single { it.rule == rule }
    check(f.status == expected && f.source.isNotBlank()) { f.toString() }
}

fun main() {
    check(report().status == pass && report(up).status == pass)
    report(b = bill.copy(served = instant("2026-09-09T00:00"))).expect("notice", flag)
    report(b = bill.copy(served = null)).expect("notice", unknown)
    report(b = bill.copy(writtenNotice = false)).expect("notice", flag)
    report(b = bill.copy(delivered = false)).expect("delivery", flag)
    report(b = bill.copy(separateNotice = false)).expect("separate", flag)
    report(up,bill.copy(courtStay = true)).expect("stay", flag)
    report(up,bill.copy(noticedCutoff = at.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().plusDays(1))).expect("noticed-date", flag)
    val dispute = bill.copy(disputePending = true, claimed = 500.toBigDecimal(), monthlyAveragePaid = 100.toBigDecimal())
    report(b = dispute.copy(protestDeposit = 100.toBigDecimal())).expect("protest", flag)
    report(b = dispute.copy(protestDeposit = 99.toBigDecimal())).expect("protest", pass)
    report(b = dispute).expect("protest", unknown)
    val old = bill.copy(firstDue = start.minusYears(3))
    report(b = old.copy(continuousArrears = false)).expect("arrears", flag)
    report(b = old.copy(continuousArrears = true)).expect("arrears", pass)
    report(b = bill.copy(due = start.plusDays(20))).expect("bill-window", flag)
    report(up,bill.copy(due = start.plusDays(15))).expect("bill-window", pass)
    val sunday = LocalDate.parse("2026-09-20")
    val monday = instant("2026-09-21T12:00")
    report(mh.copy(at = monday), bill.copy(due = sunday)).expect("past-due", flag)
    report(up.copy(at = monday), bill.copy(due = sunday)).expect("past-due", unknown)
    Rights.check(up.copy(at = monday),bill.copy(due = sunday,nextWorkingDay = sunday.plusDays(2)))
        .expect("past-due",flag)
    for (bad in listOf(mh.copy(mode = null), mh.copy(cause = Cause.OUTAGE), mh.copy(cause = Cause.UNKNOWN),
        mh.copy(residential = null), mh.copy(evidenceIds = emptyList()), mh.copy(coverage = null),
        mh.copy(coverage = Coverage(Licensee.KESCO,start,end)), mh.copy(coverage = Coverage(Licensee.MSEDCL,start,end,"draft")),
        mh.copy(at = instant("2027-01-01T00:00")))) report(bad).expect("scope",unknown)
    val prepaid = up.copy(mode = Mode.PREPAID,cause = Cause.CREDIT_EXHAUSTION)
    check(Rights.check(prepaid,balanceAtCut = BigDecimal.ONE).findings.none { it.rule == "notice" })
    Rights.check(prepaid,balanceAtCut = BigDecimal.ONE).expect("exhaustion",flag)
    val paid = at.plusSeconds(300)
    val twoHours = Restoration(paid.plusSeconds(7200),stillOffConfirmed = true,rechargeCredited = paid)
    report(prepaid,r = twoHours).expect("prepaid-restore",pass)
    report(prepaid,r = twoHours.copy(observedAt = twoHours.observedAt.plusSeconds(1))).expect("prepaid-restore",flag)
    report(prepaid,r = twoHours.copy(stillOffConfirmed = null)).expect("prepaid-restore",unknown)
    val smart = report(up.copy(smart = true))
    smart.expect("smart-guidance",Status.GUIDANCE)
    check(smart.status == pass)
    val post = Restoration(paid.plusSeconds(9*3600),stillOffConfirmed = true,qualifyingPayment = paid,
        centralWorkingTime = Duration.ofHours(5),urban = true)
    report(r = post).expect("central-restore",pass)
    report(r = post).expect("state-restore",flag)
    report(r = post.copy(urban = false)).expect("state-restore",pass)
    report(r = post.copy(centralWorkingTime = Duration.ofHours(7))).expect("central-restore",flag)
    report(r = post.copy(centralWorkingTime = Duration.ofHours(10))).expect("central-restore",unknown)
    report(up,r = post.copy(upCompleteApplication = paid,upPaymentRealised = true)).expect("state-restore",pass)
    report(up,r = post.copy(upCompleteApplication = paid,upPaymentRealised = null)).expect("state-restore",unknown)
    // UP prepaid cutoff: grace and holiday rules, guidance for other areas.
    val cutAt = instant("2026-09-20T10:00")
    val cutDay = cutAt.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
    val noHoliday: (LocalDate) -> Boolean? = { false }
    check(Rights.cutCheck(Licensee.KESCO, cutAt, cutDay.minusDays(2), noHoliday).status == flag)
    val mondayCut = instant("2026-09-21T10:00")
    check(Rights.cutCheck(Licensee.KESCO, mondayCut, cutDay.minusDays(5), noHoliday).status == pass)
    check(Rights.cutCheck(Licensee.KESCO, mondayCut, null, noHoliday).status == unknown)
    check(Rights.cutCheck(Licensee.KESCO, cutAt, cutDay.minusDays(2), { true }).status == flag)
    check(Rights.cutCheck(null, cutAt, cutDay.minusDays(2), noHoliday).status == Status.GUIDANCE)
    check(Rights.cutCheck(Licensee.MSEDCL, cutAt, null, noHoliday).status == Status.GUIDANCE)
    println("Disconnection rights checks passed for both jurisdictions.")
}
