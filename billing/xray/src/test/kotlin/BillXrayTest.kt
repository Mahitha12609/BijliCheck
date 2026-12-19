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

private fun tgCases() {
    val start = LocalDate.parse("2026-11-06")
    val end = start.plusMonths(1)  // 2026-12-06, exactly 30 days
    val settled = BillAmounts(zero, zero, zero, zero, zero, zero)
    // ---- M3: 40 units, LT-I(A) ----
    val m3Meter = Meter("6301664", "M3", "import-kWh")
    val m3Charges = mapOf(
        Charge.ENERGY to "78.00".toBigDecimal(), Charge.FIXED to "10.00".toBigDecimal(),
        Charge.CUSTOMER to "40.00".toBigDecimal(), Charge.ELECTRICITY_DUTY to "2.40".toBigDecimal(),
        Charge.TRUE_UP to "30.00".toBigDecimal())
    val m3Sum = m3Charges.values.sumOf { it }  // 160.40
    val m3Rounding = "160".toBigDecimal() - m3Sum  // -0.40
    val m3Bill = Bill(m3Meter, "TGSPDCL", "LT_I_A", Cycle(start, end, 40.toBigDecimal()),
        "5161".toBigDecimal(), "5201".toBigDecimal(), one, Basis.ACTUAL, m3Charges,
        true, m3Rounding, "160".toBigDecimal(), "tg-m3", true)
    val m3Opening = Reading(m3Meter, start, "5161".toBigDecimal(), "m3-start", true)
    val m3Closing = Reading(m3Meter, end, "5201".toBigDecimal(), "m3-end", true)
    val m3Evidence = Evidence(m3Meter, one, listOf(m3Opening, m3Closing), settled)
    val m3Account = TgAccount(1.toBigDecimal())

    val m3Report = BillXray.verify(m3Bill, m3Evidence, m3Account)
    // All charges pass except true_up
    check(m3Report.status == Status.REVIEW) { "M3 expected REVIEW, got ${m3Report.status}" }
    m3Report.findings.filter { it.check == Check.CHARGE }.forEach { f ->
        when (f.charge) {
            Charge.TRUE_UP -> check(f.status == Status.REVIEW) { "M3 true_up expected REVIEW, got ${f.status}" }
            else -> check(f.status == Status.MATCH) { "M3 ${f.charge} expected MATCH, got ${f.status}" }
        }
    }
    // Verdict line checks
    val m3EnergyMaths = "40×1.95 = 78.00"
    check(m3Report.find(Check.CHARGE, Charge.ENERGY).verdictLine(Language.ENGLISH, m3EnergyMaths) ==
        "PASS ($m3EnergyMaths)")
    check(m3Report.find(Check.CHARGE, Charge.TRUE_UP).verdictLine(Language.ENGLISH) ==
        "CANNOT_VERIFY — True-up")
    check(m3Report.find(Check.CHARGE, Charge.TRUE_UP).verdictLine(Language.HINDI).contains("सत्यापित नहीं"))
    // Category check
    check(m3Report.find(Check.CATEGORY).status == Status.MATCH)
    // NET passes (tariff net + true_up = bill net)
    check(m3Report.find(Check.NET).status == Status.MATCH)

    // ---- M1: 60 units, LT-I(A) ----
    val m1Meter = Meter("3805890", "M1", "import-kWh")
    val m1Charges = mapOf(
        Charge.ENERGY to "128.50".toBigDecimal(), Charge.FIXED to "50.00".toBigDecimal(),
        Charge.CUSTOMER to "70.00".toBigDecimal(), Charge.ELECTRICITY_DUTY to "3.60".toBigDecimal(),
        Charge.TRUE_UP to "14.50".toBigDecimal())
    val m1Sum = m1Charges.values.sumOf { it }  // 266.60
    val m1Rounding = "267".toBigDecimal() - m1Sum  // 0.40
    val m1Bill = Bill(m1Meter, "TGSPDCL", "LT_I_A", Cycle(start, end, 60.toBigDecimal()),
        "3736".toBigDecimal(), "3796".toBigDecimal(), one, Basis.ACTUAL, m1Charges,
        true, m1Rounding, "267".toBigDecimal(), "tg-m1", true)
    val m1Opening = Reading(m1Meter, start, "3736".toBigDecimal(), "m1-start", true)
    val m1Closing = Reading(m1Meter, end, "3796".toBigDecimal(), "m1-end", true)
    val m1Evidence = Evidence(m1Meter, one, listOf(m1Opening, m1Closing), settled)
    val m1Account = TgAccount(5.toBigDecimal())

    val m1Report = BillXray.verify(m1Bill, m1Evidence, m1Account)
    m1Report.findings.filter { it.check == Check.CHARGE }.forEach { f ->
        when (f.charge) {
            Charge.TRUE_UP -> check(f.status == Status.REVIEW) { "M1 true_up expected REVIEW" }
            else -> check(f.status == Status.MATCH) { "M1 ${f.charge} expected MATCH, got ${f.status}" }
        }
    }
    check(m1Report.find(Check.CATEGORY).status == Status.MATCH)
    check(m1Report.find(Check.NET).status == Status.MATCH)
    // Billed units: 3796-3736=60
    check(m1Report.find(Check.BILLED_UNITS).status == Status.MATCH)
    val m1EnergyMaths = "50×1.95 + 10×3.10 = 128.50"
    check(m1Report.find(Check.CHARGE, Charge.ENERGY).verdictLine(Language.ENGLISH, m1EnergyMaths) ==
        "PASS ($m1EnergyMaths)")

    // ---- M2: 158 units, LT-I(B)(i), fixed charge FLAG ----
    val m2Meter = Meter("6301189", "M2", "import-kWh")
    val m2Charges = mapOf(
        Charge.ENERGY to "618.40".toBigDecimal(), Charge.FIXED to "19.40".toBigDecimal(),
        Charge.CUSTOMER to "90.00".toBigDecimal(), Charge.ELECTRICITY_DUTY to "9.48".toBigDecimal(),
        Charge.TRUE_UP to "102.00".toBigDecimal())
    val m2Sum = m2Charges.values.sumOf { it }  // 839.28
    val m2Rounding = "839".toBigDecimal() - m2Sum  // -0.28
    val m2Bill = Bill(m2Meter, "TGSPDCL", "LT_I_B_i", Cycle(start, end, 158.toBigDecimal()),
        "15294".toBigDecimal(), "15452".toBigDecimal(), one, Basis.ACTUAL, m2Charges,
        true, m2Rounding, "839".toBigDecimal(), "tg-m2", true)
    val m2Opening = Reading(m2Meter, start, "15294".toBigDecimal(), "m2-start", true)
    val m2Closing = Reading(m2Meter, end, "15452".toBigDecimal(), "m2-end", true)
    val m2Evidence = Evidence(m2Meter, one, listOf(m2Opening, m2Closing), settled)
    val m2Account = TgAccount(1.toBigDecimal(), null, "3.48".toBigDecimal())

    val m2Report = BillXray.verify(m2Bill, m2Evidence, m2Account)
    // MD exceeds contracted → peak-load tip (REVIEW), not FLAG
    check(m2Report.status == Status.REVIEW) { "M2 expected REVIEW (tip), got ${m2Report.status}" }
    m2Report.findings.filter { it.check == Check.CHARGE }.forEach { f ->
        when (f.charge) {
            Charge.FIXED -> {
                check(f.status == Status.REVIEW) { "M2 fixed expected REVIEW (tip), got ${f.status}" }
                check(f.difference?.abs()?.compareTo("15.40".toBigDecimal()) == 0) { "M2 fixed delta expected 15.40, got ${f.difference}" }
            }
            Charge.TRUE_UP -> check(f.status == Status.REVIEW) { "M2 true_up expected REVIEW" }
            else -> check(f.status == Status.MATCH) { "M2 ${f.charge} expected MATCH, got ${f.status}" }
        }
    }
    check(m2Report.find(Check.CATEGORY).status == Status.MATCH)
    // Fixed: peak-load tip (REVIEW), not FLAG — MD > contracted
    val m2FixedVerdict = m2Report.find(Check.CHARGE, Charge.FIXED).verdict
    check(m2FixedVerdict == "CANNOT_VERIFY") { "M2 fixed verdict expected CANNOT_VERIFY (tip), got $m2FixedVerdict" }
    // TARIFF issue confirms peak-load tip
    check(m2Report.findings.any { it.check == Check.TARIFF && it.issue == Issue.MD_EXCEEDS_CONTRACTED }) { "M2 should have MD_EXCEEDS_CONTRACTED issue" }
    // Energy: PASS with slab maths
    val m2EnergyMaths = "100×3.40 + 58×4.80 = 618.40"
    check(m2Report.find(Check.CHARGE, Charge.ENERGY).verdictLine(Language.ENGLISH, m2EnergyMaths) ==
        "PASS ($m2EnergyMaths)")
    check(m2Report.find(Check.CHARGE, Charge.ENERGY).verdictLine(Language.HINDI, m2EnergyMaths) ==
        "पास ($m2EnergyMaths)")
    // Billed units: 15452-15294=158
    check(m2Report.find(Check.BILLED_UNITS).status == Status.MATCH)
    // Total arithmetic (BILL_SUM) still correct
    check(m2Report.find(Check.BILL_SUM).status == Status.MATCH)
    // NET is provisional (tariff has issues)
    check(m2Report.find(Check.NET).status == Status.REVIEW)

    // ---- Planted error 1: M3 with current_reading 5221 (units mismatch) ----
    val pe1Bill = m3Bill.copy(closing = "5221".toBigDecimal(),
        cycle = m3Bill.cycle.copy(kWh = 40.toBigDecimal()))
    val pe1Report = BillXray.verify(pe1Bill, m3Evidence, m3Account)
    val pe1Billed = pe1Report.find(Check.BILLED_UNITS)
    check(pe1Billed.status == Status.DIFFERENCE) { "PE1 BILLED_UNITS expected DIFFERENCE" }
    check(pe1Billed.difference?.abs()?.compareTo("20".toBigDecimal()) == 0) { "PE1 units delta expected ±20 (bill 40 vs readings 60), got ${pe1Billed.difference}" }

    // ---- Planted error 2: M1 with energy 148.50 (overcharge) ----
    val pe2Charges = m1Charges + (Charge.ENERGY to "148.50".toBigDecimal())
    val pe2Sum = pe2Charges.values.sumOf { it }
    val pe2Bill = m1Bill.copy(charges = pe2Charges, payable = Tgspdcl.roundTotal(pe2Sum),
        printedRounding = Tgspdcl.roundTotal(pe2Sum) - pe2Sum)
    val pe2Report = BillXray.verify(pe2Bill, m1Evidence, m1Account)
    val pe2Energy = pe2Report.find(Check.CHARGE, Charge.ENERGY)
    check(pe2Energy.status == Status.DIFFERENCE) { "PE2 energy expected DIFFERENCE" }
    check(pe2Energy.difference?.compareTo("20.00".toBigDecimal()) == 0) { "PE2 energy delta expected 20.00, got ${pe2Energy.difference}" }

    // ---- Planted error 3: M2 with 36-day billing cycle ----
    val pe3Start = LocalDate.parse("2026-11-01")
    val pe3End = pe3Start.plusDays(36)  // 36 days, non-monthly
    val pe3Cycle = Cycle(pe3Start, pe3End, 158.toBigDecimal())
    val pe3Bill = m2Bill.copy(cycle = pe3Cycle, opening = null, closing = null)
    val pe3Opening = Reading(m2Meter, pe3Start, "15294".toBigDecimal(), "pe3-start", true)
    val pe3Closing = Reading(m2Meter, pe3End, "15452".toBigDecimal(), "pe3-end", true)
    val pe3Evidence = Evidence(m2Meter, one, listOf(pe3Opening, pe3Closing), settled)
    val pe3Report = BillXray.verify(pe3Bill, pe3Evidence, m2Account)
    check(pe3Report.find(Check.TARIFF).status == Status.UNSUPPORTED) { "PE3 expected UNSUPPORTED tariff" }
    check(pe3Report.find(Check.TARIFF).issue == Issue.NON_MONTHLY_CYCLE) { "PE3 expected NON_MONTHLY_CYCLE" }

    // ---- Planted error 4: M3 with category LT-II on bill ----
    val pe4Bill = m3Bill.copy(category = "LT_II")
    val pe4Report = BillXray.verify(pe4Bill, m3Evidence, m3Account)
    check(pe4Report.find(Check.CATEGORY).status == Status.DIFFERENCE) { "PE4 CATEGORY expected DIFFERENCE" }

    println("TGSPDCL 3-bill xray + 4 planted-error tests passed (${m3Report.findings.size + m1Report.findings.size + m2Report.findings.size} findings across bills).")
}

fun main() {
    extraction()
    arithmetic()
    safeguards()
    upCases()
    tgCases()
    println("Bill X-ray arithmetic, evidence, tariff safeguards, bilingual explanations and TGSPDCL passed.")
}
