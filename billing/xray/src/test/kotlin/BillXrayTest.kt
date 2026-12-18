package bijlicheck.billing.xray

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.LocalDate

private val zero = BigDecimal.ZERO
private val one = BigDecimal.ONE
private val meter = Meter("A", "M1", "import-kWh")
private val month = Cycle(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-10-01"), 150.toBigDecimal())
private val home = MhAccount(MhCategory.RESIDENTIAL, 2.toBigDecimal(), Phase.SINGLE,
    false, Payment.POSTPAID, zero)
private val opening = Reading(meter, month.start, 1000.toBigDecimal(), "photo1", true)
private val closing = Reading(meter, month.endExclusive, 1150.toBigDecimal(), "photo2", true)
private val evidence = Evidence(meter, one, listOf(opening, closing),
    BillAmounts(zero, 10.toBigDecimal(), zero, zero, 20.toBigDecimal(), zero))
// Energy = 100 x 3.96 + 50 x 10.80. Wheeling = 150 x 1.60.
private val items = mapOf(Charge.ENERGY to 936.toBigDecimal(), Charge.FIXED to 130.toBigDecimal(),
    Charge.WHEELING to 240.toBigDecimal(), Charge.TAXES to 10.toBigDecimal(), Charge.CREDITS to (-20).toBigDecimal())
private val bill = Bill(meter, "MSEDCL", "RESIDENTIAL", month, opening.kWh, closing.kWh, one,
    Basis.ACTUAL, items, true, zero, 1296.toBigDecimal(), "manual-1", true, mapOf("closing" to "1750"))

private fun verify(input: Bill = bill, refs: Evidence = evidence) = BillXray.verify(input, refs, home)
private fun Report.find(key: Check, kind: Charge? = null) = findings.single { it.check == key && it.charge == kind }
private fun Finding.delta(amount: String) {
    check(status == Status.DIFFERENCE && difference?.compareTo(amount.toBigDecimal()) == 0) { toString() }
}

private fun arithmetic() {
    val correct = verify()
    check(correct.status == Status.MATCH) { correct.toString() }
    check(correct.bill.originalExtractedFields["closing"] == "1750")
    check(correct.find(Check.CLOSING).evidenceIds == listOf("photo2"))
    check((correct.tariff as Tariff.Calculation).sourceIds.contains("MH26"))
    val inflated = verify(bill.copy(cycle = month.copy(kWh = 180.toBigDecimal())))
    inflated.find(Check.BILLED_UNITS).delta("30")
    inflated.find(Check.INDEPENDENT_UNITS).delta("30")
    check(inflated.find(Check.NET).status == Status.MATCH)
    val extra = verify(bill.copy(charges = items + (Charge.ENERGY to 986.toBigDecimal()),
        payable = 1346.toBigDecimal()))
    extra.find(Check.CHARGE, Charge.ENERGY).delta("50")
    extra.find(Check.NET).delta("50")
    check(extra.find(Check.BILL_SUM).status == Status.MATCH)
    check(extra.find(Check.CHARGE, Charge.ENERGY).explain(Language.HINDI).contains("ऊर्जा"))
    check(extra.find(Check.NET).explain(Language.ENGLISH).contains("1346"))
    verify(bill.copy(payable = 1290.toBigDecimal())).find(Check.BILL_SUM).delta("-6")
    verify(bill.copy(charges = items - Charge.CREDITS)).find(Check.CHARGE, Charge.CREDITS).delta("20")
    verify(bill.copy(multiplier = 2.toBigDecimal())).find(Check.MULTIPLIER).delta("1")
    verify(bill.copy(closing = 1160.toBigDecimal())).find(Check.CLOSING).delta("10")
    check(verify(bill.copy(category = "BPL")).find(Check.CATEGORY).status == Status.DIFFERENCE)
    check(verify(bill.copy(licensee = "KESCO")).tariff == null)
    val rounding = verify(bill.copy(payable = 1297.toBigDecimal(), printedRounding = one))
    check(rounding.status == Status.REVIEW && rounding.find(Check.NET).status == Status.MATCH)
}

private fun safeguards() {
    check(verify(bill.copy(confirmed = false)).tariff == null)
    check(verify(bill.copy(multiplier = zero)).find(Check.INVALID_INPUT).status == Status.REVIEW)
    check(verify(bill.copy(closing = one)).find(Check.READING_GAP).status == Status.REVIEW)
    check(verify(bill.copy(breakdownComplete = false, charges = emptyMap())).status == Status.REVIEW)
    check(verify(bill.copy(meter = meter.copy(accountId = "B"))).tariff == null)
    for (basis in listOf(Basis.ESTIMATED, Basis.AVERAGE, Basis.UNKNOWN)) {
        val estimated = verify(bill.copy(basis = basis, closing = 2000.toBigDecimal()))
        check(estimated.status == Status.REVIEW && estimated.tariff == null)
    }
    for (wrong in listOf(closing.copy(date = closing.date.minusDays(1)), closing.copy(atCutoff = false),
        closing.copy(meter = meter.copy(serial = "M2")), closing.copy(meter = meter.copy(register = "export")),
        closing.copy(meter = meter.copy(accountId = "B")))) {
        val report = verify(refs = evidence.copy(readings = listOf(opening, wrong.copy(kWh = 2000.toBigDecimal()))))
        check(report.status == Status.REVIEW && report.find(Check.CLOSING).expected == null)
    }
    val conflict = verify(refs = evidence.copy(readings = listOf(opening, closing, closing.copy(kWh = one))))
    check(conflict.status == Status.REVIEW)
    val noLedger = verify(bill.copy(charges = items + (Charge.ARREARS to 25.toBigDecimal()), payable = 1321.toBigDecimal()),
        evidence.copy(amounts = evidence.amounts.copy(arrears = null)))
    check(noLedger.status == Status.REVIEW && noLedger.find(Check.CHARGE, Charge.ARREARS).expected == null)
    check(noLedger.find(Check.NET).status == Status.REVIEW)
    val long = verify(bill.copy(cycle = month.copy(endExclusive = month.endExclusive.plusDays(6))))
    check(long.status == Status.UNSUPPORTED && long.find(Check.TARIFF).issue == Issue.NON_MONTHLY_CYCLE)
    val high = verify(bill.copy(cycle = month.copy(kWh = 301.toBigDecimal()), closing = 1301.toBigDecimal()),
        evidence.copy(readings = listOf(opening, closing.copy(kWh = 1301.toBigDecimal()))))
    check(high.find(Check.TARIFF).issue == Issue.MH_RATE_CONFLICT)
    check(high.find(Check.NET).expected == null && high.find(Check.CHARGE, Charge.ENERGY).status == Status.REVIEW)
}

private fun upCases() {
    val up = UpAccount(UpLicensee.PVVNL, UpCategory.RURAL, 2.toBigDecimal(), Demand.ContractOnly, Payment.POSTPAID)
    val printed = bill.copy(licensee = "PVVNL", category = "RURAL", payable = "697.50".toBigDecimal(),
        charges = items - Charge.WHEELING + mapOf(Charge.ENERGY to "527.50".toBigDecimal(), Charge.FIXED to 180.toBigDecimal()))
    val result = BillXray.verify(printed, evidence, up)
    check(result.status == Status.REVIEW && result.find(Check.TARIFF).issue == Issue.UP_START_UNCONFIRMED)
    check(result.find(Check.CHARGE, Charge.ENERGY).difference?.signum() == 0)
    check(result.find(Check.NET).expected == null)
    BillXray.verify(printed.copy(cycle = month.copy(kWh = 180.toBigDecimal())), evidence, up)
        .find(Check.INDEPENDENT_UNITS).delta("30")
}

private fun extraction() {
    val draft = BillText.extract("pdf-1",
        "Previous Reading: 1,000 kWh\nवर्तमान रीडिंग: १७५०\nBilled units: 150 | देय राशि: ₹1,296.00")
    check(draft.values["opening"] == 1000.toBigDecimal())
    check(draft.values["closing"] == 1750.toBigDecimal())
    check(draft.values["payable"] == "1296.00".toBigDecimal())
    val pending = bill.copy(sourceId = draft.sourceId, originalExtractedFields = draft.original,
        confirmed = false, closing = draft.values["closing"])
    check(verify(pending).status == Status.REVIEW)
    val corrected = verify(pending.copy(confirmed = true, closing = closing.kWh))
    check(corrected.status == Status.MATCH && corrected.bill.originalExtractedFields["closing"] == "१७५०")
    val bad = BillText.extract("sms", "MF: 1; MF: 2; Billed units: Rs 100; Amount payable: 1,23.50; Arrears: 4 kWh")
    check(bad.values.isEmpty() && bad.ambiguous == setOf("multiplier", "kWh", "payable", "ARREARS"))
    check(BillText.extract("empty", "").values.isEmpty())
}

fun main() {
    extraction()
    arithmetic()
    safeguards()
    upCases()
    println("Bill X-ray arithmetic, evidence, tariff safeguards and bilingual explanations passed.")
}
