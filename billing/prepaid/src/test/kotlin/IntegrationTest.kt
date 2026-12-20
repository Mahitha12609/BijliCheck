package bijlicheck.billing.prepaid

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

internal fun smsScan() {
    val free = PrepaidText.scan(
        "Dear customer, your recharge of Rs 500 was credited on 12-Dec-2026. " +
            "Closing Balance: Rs 512.5. Units used: 8. Ref: TXN12345. UPPCL"
    )
    check(free?.kind == Kind.RECHARGE && free.amount == "500".toBigDecimal())
    check(free?.balance == "512.5".toBigDecimal())
    check(free?.units == "8".toBigDecimal())
    check(free?.occurred == LocalDate.parse("2026-12-12"))
    check(free?.reference == "TXN12345")
    val cut = PrepaidText.scan("Deducted Rs 45. Balance: Rs -8")
    check(cut?.kind == Kind.DEDUCTION && cut?.amount == "45".toBigDecimal() && cut?.balance == (-8).toBigDecimal())
    val paid = PrepaidText.scan("Your payment of INR 200 was successful on 05/12/2026. Txn ID: AB12CD34")
    check(paid?.kind == Kind.PAYMENT && paid?.reference == "AB12CD34" && paid?.occurred == LocalDate.parse("2026-12-05"))
    val none = PrepaidText.scan("Thank you for using UPPCL services")
    check(none == null)
    check(PrepaidText.scan("") == null)
    val strict = PrepaidText.suggest("कटौती: ₹३०; शेष राशि: -२०")
    check(strict?.amount == "30".toBigDecimal())
}

internal fun estimatesAndMismatch() {
    val zero = BigDecimal.ZERO
    val payments = listOf(
        Event("A", Kind.PAYMENT, "p1", 200.toBigDecimal(), Instant.parse("2026-09-01T06:00:00Z"),
            Instant.parse("2026-09-01T06:00:01Z"), "bank", "link1"),
        Event("A", Kind.PAYMENT, "p2", 200.toBigDecimal(), Instant.parse("2026-09-05T06:00:00Z"),
            Instant.parse("2026-09-05T06:00:01Z"), "bank2", "link2")
    )
    val credit = Event("A", Kind.RECHARGE, "r1", 200.toBigDecimal(), Instant.parse("2026-09-02T05:00:00Z"),
        Instant.parse("2026-09-02T05:00:01Z"), "sms1", "link1")
    val window = Window("A", LocalDate.parse("2026-09-01"), LocalDate.parse("2026-09-08"), zero, zero, true)
    val asOf = Instant.parse("2026-09-08T00:00:00Z")
    val audit = PrepaidGuard.audit(window, payments + credit, asOf)
    val missing = PrepaidGuard.missingRecharges(audit, asOf)
    check(missing.size == 1 && missing.single().payment.reference == "p2")
    check(PrepaidGuard.missingRecharges(audit, Instant.parse("2026-09-05T07:00:00Z")).isEmpty())
    // Balances: 500 on the 1st, 300 on the 6th, 280 on the 9th -> 220 spent over 8 days,
    // 27.5/day, 280 lasts 10.18 days, runs out on the 20th, no top-up needed for 7 days.
    val estimate = estimateBalances(
        mapOf(
            LocalDate.parse("2026-12-01") to 500.toBigDecimal(),
            LocalDate.parse("2026-12-06") to 300.toBigDecimal(),
            LocalDate.parse("2026-12-09") to 280.toBigDecimal()
        ), LocalDate.parse("2026-12-09"))
    check(estimate != null && estimate.status == ForecastStatus.READY)
    estimate!!.averageRupeesPerDay?.let { check(it.compareTo("27.5".toBigDecimal()) == 0) { "avg $it" } }
    estimate.daysLeft?.let { check(it.compareTo("10.19".toBigDecimal()) == 0) { "daysLeft $it" } }
    estimate.runOutOn?.let { check(it == LocalDate.parse("2026-12-20")) { "runOut $it" } }
    estimate.suggestedTopUp?.let { check(it.compareTo("0".toBigDecimal()) == 0) { "topUp $it" } }
    check(estimateBalances(mapOf(LocalDate.parse("2026-12-09") to 280.toBigDecimal()),
        LocalDate.parse("2026-12-09")) == null)
    check(estimateBalances(emptyMap(), LocalDate.parse("2026-12-09")) == null)
    // Readings that only rise (recharges) give no spend estimate.
    check(estimateBalances(mapOf(
        LocalDate.parse("2026-12-01") to 100.toBigDecimal(),
        LocalDate.parse("2026-12-06") to 400.toBigDecimal()), LocalDate.parse("2026-12-06")) == null)
    val stale = estimateBalances(mapOf(
        LocalDate.parse("2026-11-10") to 500.toBigDecimal(),
        LocalDate.parse("2026-11-20") to 400.toBigDecimal()), LocalDate.parse("2026-12-09"))
    check(stale?.status == ForecastStatus.STALE)
    // Tolerance: 11% above a Rs 100 expected charge is significant, 9% is not.
    fun dedu(observed: String, expected: String) = DeductionCheck(State.DIFFERENCE, observed.toBigDecimal(),
        expected.toBigDecimal(), difference = observed.toBigDecimal() - expected.toBigDecimal())
    check(dedu("111", "100").significant())
    check(!dedu("109", "100").significant())
    check(!dedu("100", "100").significant())
    check(!DeductionCheck(State.DIFFERENCE, 100.toBigDecimal()).significant())
}

internal fun integration() {
    val zero = BigDecimal.ZERO
    val first = Cutoff("A", "meter", LocalDate.parse("2026-09-01"), 1000.toBigDecimal())
    val last = Cutoff("A", "meter", first.date.plusMonths(1), 1050.toBigDecimal())
    val amounts = BillAmounts(zero, zero, zero, zero, zero, zero)
    val readings = MeterPeriod(first, last, 2.toBigDecimal(), amounts)
    val account = MhAccount(MhCategory.RESIDENTIAL, 2.toBigDecimal(), Phase.SINGLE, false, Payment.PREPAID, zero)
    val time = Instant.parse("2026-09-30T11:30:00Z")
    // 100 units: 396 energy + 160 wheeling - 7.92 prepaid rebate + 130 fixed.
    val variable = Event("A", Kind.DEDUCTION, "1", "548.08".toBigDecimal(), time, time, "a")
    val fixed = variable.copy(reference = "2", amount = 130.toBigDecimal(), component = Component.FIXED)
    val period = Window("A", first.date, last.date, 1000.toBigDecimal(), "321.92".toBigDecimal(), true)
    fun replay(extra: Int) = PrepaidGuard.audit(period.copy(closing = period.closing!! - extra.toBigDecimal()),
        listOf(variable.copy(amount = variable.amount + extra.toBigDecimal()), fixed),
        Instant.parse("2026-10-01T00:00:00Z"))
    val ledger = replay(0)
    check(ledger.byComponent[Component.FIXED] == 130.toBigDecimal())
    check(readings.check(ledger, account).state == State.MATCHED)
    val excess = replay(25)
    check(excess.state == State.MATCHED)
    val mismatch = readings.check(excess, account)
    check(mismatch.state == State.DIFFERENCE && mismatch.difference?.compareTo(25.toBigDecimal()) == 0)
    check(mismatch.alert != null)
    check(readings.check(ledger, account.copy(payment = Payment.POSTPAID)).state == State.INCOMPLETE)
    for (bad in listOf(last.copy(date = last.date.minusDays(1)), last.copy(kWh = zero),
        last.copy(meter = "other"), last.copy(account = "B"), last.copy(kWh = 1200.toBigDecimal()))) {
        check(MeterPeriod(first, bad, 2.toBigDecimal(), amounts)
            .check(ledger, account).state == State.INCOMPLETE)
    }
    val up = UpAccount(UpLicensee.PVVNL, UpCategory.RURAL, 2.toBigDecimal(), Demand.ContractOnly, Payment.PREPAID)
    val upResult = readings.check(ledger, up)
    check(upResult.state == State.INCOMPLETE && Issue.UP_START_UNCONFIRMED in
        (upResult.calculation as Tariff.Calculation).issues)
    check(MeterPeriod(first, last, BigDecimal.ONE, BillAmounts()).check(ledger, account).expected == null)
    val sms = PrepaidText.suggest("Recharge credited: ₹1,200.50 | Ref: X1 | Balance: 1300")
    check(sms?.amount == "1200.50".toBigDecimal() && sms.kind == Kind.RECHARGE)
    check(PrepaidText.suggest("कटौती: ₹२०; शेष राशि: -५")?.closingBalance == (-5).toBigDecimal())
    check(PrepaidText.suggest("Payment successful: INR 200")?.kind == Kind.PAYMENT)
    for (invalid in listOf("Recharge pending: 200", "Deduction: 50; Deduction: 50",
        "Deduction: 1,23", "Deduction: 0", "Payment successful: 100; Balance: 250")) {
        check(PrepaidText.suggest(invalid) == null)
    }
}
