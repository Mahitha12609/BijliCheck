package bijlicheck.billing.prepaid

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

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
