package bijlicheck.billing.tariff

import java.math.BigDecimal
import java.time.LocalDate

private val zero = BigDecimal.ZERO
private val settled = BillAmounts(zero, zero, zero, zero, zero, zero)
private val rural = UpAccount(UpLicensee.KESCO, UpCategory.RURAL, 2.toBigDecimal(),
    Demand.ContractOnly, Payment.POSTPAID)
private val home = MhAccount(MhCategory.RESIDENTIAL, 2.toBigDecimal(), Phase.SINGLE,
    false, Payment.POSTPAID, zero)

private fun month(units: String, date: String = "2026-09-01"): Cycle {
    val start = LocalDate.parse(date)
    return Cycle(start, start.plusMonths(1), units.toBigDecimal())
}

private fun up(units: String, account: UpAccount = rural) =
    Uppcl.calculate(month(units), account, settled) as Result.Calculation

private fun mh(units: String, account: MhAccount = home, bill: BillAmounts = settled) =
    Msedcl.calculate(month(units), account, bill) as Result.Calculation

private fun BigDecimal?.expect(value: String) {
    check(this != null && compareTo(value.toBigDecimal()) == 0) { "Expected $value, got $this" }
}

private fun Result.reject(reason: Issue) {
    check(this == Result.Unsupported(reason)) { "Expected $reason, got $this" }
}

private fun upCases() {
    val other = rural.copy(category = UpCategory.OTHER_METERED)
    val units = listOf("0","100","101","150","151","300","301")
    val ruralTotals = listOf("180","515","518.85","707.50","712.50","1457.50","1463")
    val otherTotals = listOf("220","770","775.50","1045","1051","1945","1951.50")
    units.forEachIndexed { i, kwh ->
        val result = up(kwh)
        result.subtotal.expect(ruralTotals[i])
        up(kwh, other).subtotal.expect(otherTotals[i])
        check(result.issues == setOf(Issue.UP_START_UNCONFIRMED))
        check(result.netBeforeUtilityRounding == null)
    }
    up("100.25").amount(Charge.ENERGY).expect("335.9625")
    up("10", rural.copy(demand = Demand.ReaderMissedMaximum)).amount(Charge.FIXED).expect("135")
    up("10", rural.copy(demand = Demand.SelfReadingWithoutProof)).amount(Charge.FIXED).expect("180")
    up("10", rural.copy(demand = Demand.Recorded(zero))).amount(Charge.FIXED).expect("135")
    val excess = up("100", rural.copy(demand = Demand.Recorded("2.5".toBigDecimal()), payment = Payment.PREPAID))
    excess.amount(Charge.EXCESS_DEMAND).expect("45")
    excess.amount(Charge.PREPAID_REBATE).expect("-11.20")
    val prompt = rural.copy(payment = Payment.PROMPT_POSTPAID, hasArrears = false)
    up("100", prompt).subtotal.expect("509.85")
    up("100", prompt.copy(hasArrears = true)).subtotal.expect("515")
    val life = rural.copy(category = UpCategory.RURAL_LIFELINE, contractedKw = BigDecimal.ONE,
        previousFullYearActualKWh = 1200.toBigDecimal())
    up("100", life).subtotal.expect("350")
    Uppcl.calculate(month("101"), life).reject(Issue.CHECK_CATEGORY)
    Uppcl.calculate(month("90"), life.copy(previousFullYearActualKWh = 1201.toBigDecimal())).reject(Issue.CHECK_CATEGORY)
    Uppcl.calculate(month("90"), life.copy(previousFullYearActualKWh = null)).reject(Issue.NEED_HISTORY)
    Uppcl.calculate(month("1"), rural.copy(contractedKw = BigDecimal.TEN)).reject(Issue.UNSUPPORTED_LOAD)
    Uppcl.calculate(month("1"), rural.copy(demand = Demand.Recorded((-1).toBigDecimal()))).reject(Issue.INVALID_INPUT)
    Uppcl.calculate(month("1","2026-05-01"), rural).reject(Issue.OUTSIDE_SCHEDULE)
    Uppcl.roundBill("13.49".toBigDecimal()).rounded.expect("13")
    Uppcl.roundBill("13.50".toBigDecimal()).carryToNextBill.expect("-0.50")
}

private fun mhCases() {
    val samples = mapOf("0" to "130","100" to "686","101" to "698.40","300" to "3166",
        "301" to "3182.63","500" to "6492","501" to "6511.13")
    samples.forEach { (units, amount) ->
        val result = mh(units)
        result.subtotal.expect(amount)
        if (units.toInt() > 300) {
            check(result.netBeforeUtilityRounding == null && result.issues == setOf(Issue.MH_RATE_CONFLICT))
        } else result.netBeforeUtilityRounding.expect(amount)
    }
    check(mh("300.01").netBeforeUtilityRounding == null)
    val urban = home.copy(urbanDivision = true, phase = Phase.THREE, sanctionedKw = BigDecimal.TEN)
    mh("0", urban).subtotal.expect("445")
    mh("0", urban.copy(sanctionedKw = "10.1".toBigDecimal())).subtotal.expect("660")
    val bpl = home.copy(category = MhCategory.BPL, sanctionedKw = "0.25".toBigDecimal(),
        previousFullYearKWh = 360.toBigDecimal())
    mh("30", bpl).subtotal.expect("79.40")
    Msedcl.calculate(month("1"), bpl.copy(previousFullYearKWh = 361.toBigDecimal())).reject(Issue.CHECK_CATEGORY)
    mh("100", home.copy(eligibleSolarKWh = 20.toBigDecimal())).subtotal.expect("669")
    val charges = settled.copy(fuelAdjustment = 4.toBigDecimal(), dutyAndTaxes = 10.toBigDecimal(),
        arrears = 100.toBigDecimal(), credits = 30.toBigDecimal())
    mh("100", home.copy(payment = Payment.PREPAID), charges).subtotal.expect("762")
    val prompt = home.copy(payment = Payment.PROMPT_POSTPAID, paymentDaysFromIssue = 7)
    mh("100", prompt, charges).subtotal.expect("763.10")
    mh("100", prompt.copy(paymentDaysFromIssue = 8), charges).subtotal.expect("770")
    mh("100", home.copy(digitalPayment = true), charges).amount(Charge.DIGITAL_DISCOUNT).expect("-1.725")
    mh("20000", home.copy(digitalPayment = true)).amount(Charge.DIGITAL_DISCOUNT).expect("-500")
    check(Issue.CHECK_DISCOUNT_COMBINATION in mh("1", prompt.copy(digitalPayment = true)).issues)
    check(Issue.NEED_TOD_DATA in mh("1", home.copy(eligibleSolarKWh = null)).issues)
    val absentSolar = mh("1", prompt.copy(eligibleSolarKWh = null))
    check(absentSolar.lines.none { it.charge == Charge.PROMPT_REBATE })
    val absentFuel = mh("100", home.copy(payment = Payment.PREPAID), settled.copy(fuelAdjustment = null))
    check(Issue.NEED_FUEL in absentFuel.issues && absentFuel.lines.none { it.charge == Charge.PREPAID_REBATE })
    val partial = mh("10", bill = BillAmounts())
    check(partial.netBeforeUtilityRounding == null && partial.issues.size == 6)
    Msedcl.calculate(month("-1"), home).reject(Issue.INVALID_INPUT)
    Msedcl.calculate(month("1"), home.copy(eligibleSolarKWh = 2.toBigDecimal())).reject(Issue.INVALID_INPUT)
    Msedcl.calculate(month("1"), home.copy(sanctionedKw = 20.toBigDecimal())).reject(Issue.UNSUPPORTED_LOAD)
    Msedcl.calculate(month("1","2027-03-02"), home).reject(Issue.OUTSIDE_SCHEDULE)
    Msedcl.calculate(month("1","2026-03-31"), home).reject(Issue.OUTSIDE_SCHEDULE)
    Msedcl.calculate(month("1").copy(endExclusive = LocalDate.parse("2026-10-04")), home)
        .reject(Issue.NON_MONTHLY_CYCLE)
    check(Msedcl.calculate(month("1","2026-04-01"), home) is Result.Calculation)
    check(Msedcl.calculate(month("1","2027-03-01"), home) is Result.Calculation)
}

private fun tgCases() {
    val home = TgAccount(1.toBigDecimal())
    fun tg(units: String, account: TgAccount = home): Result.Calculation {
        val start = LocalDate.parse("2026-11-06")
        return Tgspdcl.calculate(Cycle(start, start.plusMonths(1), units.toBigDecimal()), account) as Result.Calculation
    }
    // LT-I(A): 0-50 @1.95, 51-100 @3.10
    tg("40").amount(Charge.ENERGY).expect("78.00")    // 40 x 1.95
    tg("60").amount(Charge.ENERGY).expect("128.50")   // 50 x 1.95 + 10 x 3.10
    tg("100").amount(Charge.ENERGY).expect("252.50")  // 50 x 1.95 + 50 x 3.10
    // LT-I(B)(i): 0-100 @3.40, 101-200 @4.80
    tg("101").amount(Charge.ENERGY).expect("344.80")  // 100 x 3.40 + 1 x 4.80
    tg("158").amount(Charge.ENERGY).expect("618.40")  // 100 x 3.40 + 58 x 4.80
    tg("200").amount(Charge.ENERGY).expect("820.00")  // 100 x 3.40 + 100 x 4.80
    // LT-I(B)(ii): 0-200 @5.10, 201-300 @7.70, 301-400 @9.00, 401-800 @9.50, 801+ @10.00
    tg("201").amount(Charge.ENERGY).expect("1027.70") // 200 x 5.10 + 1 x 7.70
    tg("300").amount(Charge.ENERGY).expect("1790.00") // 200 x 5.10 + 100 x 7.70
    tg("350").amount(Charge.ENERGY).expect("2240.00") // 200x5.10 + 100x7.70 + 50x9.00
    tg("500").amount(Charge.ENERGY).expect("3640.00") // 200x5.10 + 100x7.70 + 100x9.00 + 100x9.50
    tg("1000").amount(Charge.ENERGY).expect("8490.00") // 200x5.10 + 100x7.70 + 100x9.00 + 400x9.50 + 200x10.00
    // Fixed charge: kW x 10
    tg("100").amount(Charge.FIXED).expect("10")
    tg("100", TgAccount(5.toBigDecimal())).amount(Charge.FIXED).expect("50")
    // Customer charge by slabs
    tg("40").amount(Charge.CUSTOMER).expect("40")   // 0-50
    tg("60").amount(Charge.CUSTOMER).expect("70")   // 51-100
    tg("158").amount(Charge.CUSTOMER).expect("90")  // 101-200
    // Electricity duty: units x 0.06
    tg("40").amount(Charge.ELECTRICITY_DUTY).expect("2.40")
    tg("60").amount(Charge.ELECTRICITY_DUTY).expect("3.60")
    tg("158").amount(Charge.ELECTRICITY_DUTY).expect("9.48")
    // Category auto-detection
    check(tg("40").category == "LT_I_A")
    check(tg("100").category == "LT_I_A")
    check(tg("101").category == "LT_I_B_i")
    check(tg("200").category == "LT_I_B_i")
    check(tg("201").category == "LT_I_B_ii")
    // Explicit category override
    val forced = tg("40", TgAccount(1.toBigDecimal(), TgCategory.LT_I_B_i))
    check(forced.category == "LT_I_B_i")
    forced.amount(Charge.ENERGY).expect("136.00")  // 40 x 3.40
    // Rounding
    Tgspdcl.roundTotal("266.60".toBigDecimal()).expect("267")
    Tgspdcl.roundTotal("160.40".toBigDecimal()).expect("160")
    Tgspdcl.roundTotal("839.28".toBigDecimal()).expect("839")
    // Slab maths helper
    val energyLines = (tg("60") as Result.Calculation).lines.filter { it.charge == Charge.ENERGY }
    check(Tgspdcl.slabMaths(energyLines) == "50×1.95 + 10×3.10 = 128.50")
    // Edge cases: invalid
    val st = LocalDate.parse("2026-11-06")
    Tgspdcl.calculate(Cycle(st, st.plusMonths(1), "0".toBigDecimal()), home) as Result.Calculation
    Tgspdcl.calculate(Cycle(st, st.plusMonths(1), "0".toBigDecimal()),
        TgAccount((-1).toBigDecimal())).reject(Issue.INVALID_INPUT)
    // Reject non-monthly
    val tgStart = LocalDate.parse("2026-11-01")
    Tgspdcl.calculate(Cycle(tgStart, tgStart.plusDays(36), 158.toBigDecimal()), home)
        .reject(Issue.NON_MONTHLY_CYCLE)
    println("TGSPDCL tariff checks passed (energy slabs, fixed, customer, duty, rounding, categories).")
}

fun main() {
    upCases()
    mhCases()
    tgCases()
    // Compare every adjacent unit with the independently listed marginal component price.
    var previous = mh("0").subtotal
    for (unit in 1..1000) {
        val current = mh(unit.toString()).subtotal
        (current - previous).expect(when (unit) {
            in 1..100 -> "5.56"
            in 101..300 -> "12.40"
            in 301..500 -> "16.63"
            else -> "19.13"
        })
        previous = current
    }
    for (category in listOf(UpCategory.RURAL, UpCategory.OTHER_METERED)) {
        val account = rural.copy(category = category)
        previous = up("0", account).subtotal
        for (unit in 1..1000) {
            val current = up(unit.toString(), account).subtotal
            val isRural = category == UpCategory.RURAL
            (current - previous).expect(when {
                unit <= 100 -> if (isRural) "3.35" else "5.50"
                unit <= 150 -> if (isRural) "3.85" else "5.50"
                unit <= 300 -> if (isRural) "5.00" else "6.00"
                else -> if (isRural) "5.50" else "6.50"
            })
            previous = current
        }
    }
    println("UPPCL and MSEDCL checks passed, including 3,000 marginal prices.")
}
