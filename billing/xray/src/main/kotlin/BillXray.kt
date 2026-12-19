package bijlicheck.billing.xray

import bijlicheck.billing.tariff.*
import bijlicheck.billing.tariff.Result as Tariff
import java.math.BigDecimal
import java.time.LocalDate

data class Meter(val accountId: String, val serial: String, val register: String)

/** A reading at the billing cut-off, not just any photo on the same day. */
data class Reading(val meter: Meter, val date: LocalDate, val kWh: BigDecimal,
                   val evidenceId: String, val atCutoff: Boolean)

enum class Basis { ACTUAL, ESTIMATED, AVERAGE, UNKNOWN }

/** Signed INR components, aggregated by charge. Rebates and credits are negative.
 * A complete breakdown treats omitted components as zero. Include printed rounding separately.
 */
data class TrueUpDetail(val units: BigDecimal, val rate: BigDecimal)

data class Bill(
    val meter: Meter,
    val licensee: String,
    val category: String,
    val cycle: Cycle,
    val opening: BigDecimal?,
    val closing: BigDecimal?,
    val multiplier: BigDecimal?,
    val basis: Basis,
    val charges: Map<Charge, BigDecimal>,
    val breakdownComplete: Boolean,
    val printedRounding: BigDecimal?,
    val payable: BigDecimal?,
    val sourceId: String,
    val confirmed: Boolean,
    val originalExtractedFields: Map<String, String> = emptyMap(),
    val trueUpDetail: TrueUpDetail? = null
)

/** Independent account and ledger information. Never fill amounts from the disputed bill. */
data class Evidence(
    val meter: Meter,
    val multiplier: BigDecimal?,
    val readings: List<Reading>,
    val amounts: BillAmounts = BillAmounts()
)

enum class Status { MATCH, DIFFERENCE, REVIEW, UNSUPPORTED }
enum class Check {
    CONFIRM_INPUT, INVALID_INPUT, METER, LICENSEE, CATEGORY, BASIS, OPENING, CLOSING,
    MULTIPLIER, READING_GAP, BILLED_UNITS, INDEPENDENT_UNITS, BREAKDOWN,
    BILL_SUM, TARIFF, CHARGE, NET
}

data class Finding(
    val check: Check,
    val status: Status,
    val observed: String? = null,
    val expected: String? = null,
    val difference: BigDecimal? = null,
    val charge: Charge? = null,
    val issue: Issue? = null,
    val evidenceIds: List<String> = emptyList()
)

data class Report(
    val bill: Bill,
    val evidence: Evidence,
    val findings: List<Finding>,
    val tariff: Tariff?
) {
    val status = when {
        findings.any { it.status == Status.DIFFERENCE } -> Status.DIFFERENCE
        findings.any { it.status == Status.UNSUPPORTED } -> Status.UNSUPPORTED
        findings.isEmpty() || findings.any { it.status == Status.REVIEW } -> Status.REVIEW
        else -> Status.MATCH
    }
}

object BillXray {
    /** Internal consistency only. Neither the printed category nor any rate is independently verified. */
    fun verifyWithoutTariff(bill: Bill, evidence: Evidence): Report {
        val report = inspect(bill, evidence, bill.licensee, bill.category) {
            Tariff.Unsupported(Issue.OUTSIDE_SCHEDULE)
        }
        val checks = report.findings.filterNot { it.check == Check.CATEGORY || it.check == Check.LICENSEE }
        return report.copy(findings = if (checks.any { it.check == Check.TARIFF }) checks else
            checks + Finding(Check.TARIFF, Status.UNSUPPORTED, issue = Issue.OUTSIDE_SCHEDULE))
    }

    fun verify(bill: Bill, evidence: Evidence, account: UpAccount) =
        inspect(bill, evidence, account.licensee.name, account.category.name) {
            Uppcl.calculate(it, account, evidence.amounts)
        }

    fun verify(bill: Bill, evidence: Evidence, account: ApAccount) =
        inspect(bill, evidence, account.licensee.name, "DOMESTIC") {
            Apepdcl.calculate(it, account, evidence.amounts)
        }

    fun verify(bill: Bill, evidence: Evidence, account: MhAccount) =
        inspect(bill, evidence, "MSEDCL", account.category.name) {
            Msedcl.calculate(it, account, evidence.amounts)
        }

    fun verify(bill: Bill, evidence: Evidence, account: TgAccount): Report {
        val category = account.category?.name ?: when {
            bill.cycle.kWh <= 100.toBigDecimal() -> "LT_I_A"
            bill.cycle.kWh <= 200.toBigDecimal() -> "LT_I_B_i"
            else -> "LT_I_B_ii"
        }
        return inspect(bill, evidence, "TGSPDCL", category) {
            Tgspdcl.calculate(it, account, evidence.amounts)
        }
    }

    private fun inspect(
        bill: Bill, evidence: Evidence, licensee: String, category: String,
        calculate: (Cycle) -> Tariff
    ): Report {
        val checks = mutableListOf<Finding>()
        fun report(result: Tariff? = null) = Report(
            bill.copy(charges = bill.charges.toMap(), originalExtractedFields = bill.originalExtractedFields.toMap()),
            evidence.copy(readings = evidence.readings.toList()), checks.toList(), result
        )
        fun stop(check: Check): Report {
            checks.add(Finding(check, Status.REVIEW))
            return report()
        }
        fun compare(check: Check, actual: BigDecimal?, expected: BigDecimal?,
                    charge: Charge? = null, ids: List<String> = emptyList(), provisional: Boolean = false) {
            val delta = if (actual != null && expected != null) actual - expected else null
            val status = when {
                delta == null || provisional -> Status.REVIEW
                delta.signum() == 0 -> Status.MATCH
                check in setOf(Check.CHARGE, Check.NET) && delta.abs() < BigDecimal("0.01") -> Status.REVIEW
                else -> Status.DIFFERENCE
            }
            checks.add(Finding(check, status, actual?.toPlainString(), expected?.toPlainString(), delta, charge,
                evidenceIds = ids))
        }
        fun identity(check: Check, actual: String, expected: String): Boolean {
            val status = when {
                actual.isBlank() -> Status.REVIEW
                actual != expected -> Status.DIFFERENCE
                else -> Status.MATCH
            }
            checks.add(Finding(check, status, actual, expected))
            return status == Status.MATCH
        }

        if (!bill.confirmed) return stop(Check.CONFIRM_INPUT)
        val cycle = bill.cycle
        val meter = bill.meter
        if (cycle.start >= cycle.endExclusive || bill.sourceId.isBlank() ||
            listOf(meter.accountId, meter.serial, meter.register).any { it.isBlank() } ||
            listOfNotNull(bill.opening, bill.closing, cycle.kWh).any { it.signum() < 0 } ||
            listOfNotNull(bill.multiplier, evidence.multiplier).any { it.signum() <= 0 }) {
            return stop(Check.INVALID_INPUT)
        }
        if (meter != evidence.meter) return stop(Check.METER)
        val sameUtility = identity(Check.LICENSEE, bill.licensee, licensee)
        identity(Check.CATEGORY, bill.category, category)
        if (!bill.breakdownComplete || bill.printedRounding == null) {
            checks.add(Finding(Check.BREAKDOWN, Status.REVIEW))
        } else {
            compare(Check.BILL_SUM, bill.payable, bill.charges.values.sumOf { it } + bill.printedRounding)
        }
        if (!sameUtility) return report()
        if (bill.basis != Basis.ACTUAL) {
            checks.add(Finding(Check.BASIS, Status.REVIEW, bill.basis.name))
            return report()
        }
        compare(Check.MULTIPLIER, bill.multiplier, evidence.multiplier)
        fun reference(check: Check, date: LocalDate, billed: BigDecimal?): BigDecimal? {
            val candidates = evidence.readings.filter { it.meter == meter && it.date == date && it.atCutoff }
            val value = candidates.map { it.kWh.stripTrailingZeros() }.distinct().singleOrNull()
                ?.takeIf { it.signum() >= 0 && candidates.all { item -> item.evidenceId.isNotBlank() } }
            compare(check, billed, value, ids = candidates.map { it.evidenceId })
            return value
        }
        val start = reference(Check.OPENING, cycle.start, bill.opening)
        val end = reference(Check.CLOSING, cycle.endExclusive, bill.closing)
        val printedDelta = if (bill.opening != null && bill.closing != null) bill.closing - bill.opening else null
        if (printedDelta != null && printedDelta.signum() < 0) return stop(Check.READING_GAP)
        val printedUnits = bill.multiplier?.let { printedDelta?.multiply(it) }
        compare(Check.BILLED_UNITS, cycle.kWh, printedUnits)
        if (start != null && end != null && end < start) return stop(Check.READING_GAP)
        val independent = if (start != null && end != null && evidence.multiplier != null) {
            (end - start) * evidence.multiplier
        } else null
        compare(Check.INDEPENDENT_UNITS, cycle.kWh, independent)
        // Without two comparable readings, only check prices at the printed consumption.
        val tariff = calculate(cycle.copy(kWh = independent ?: cycle.kWh))
        when (tariff) {
            is Tariff.Unsupported -> checks.add(Finding(Check.TARIFF, Status.UNSUPPORTED, issue = tariff.reason))
            is Tariff.Calculation -> {
                val issues = tariff.issues
                for (issue in issues) checks.add(Finding(Check.TARIFF, Status.REVIEW, issue = issue))
                val expected = tariff.lines.groupBy { it.charge }.mapValues { entry -> entry.value.sumOf { it.amount } }
                for (charge in expected.keys + bill.charges.keys) {
                    val observed = bill.charges[charge] ?: if (bill.breakdownComplete) BigDecimal.ZERO else null
                    val target = expected[charge] ?: if (issues.isEmpty()) BigDecimal.ZERO else null
                    if (observed?.signum() == 0 && target?.signum() == 0) continue
                    if (charge == Charge.TRUE_UP) {
                        val detail = bill.trueUpDetail
                        if (detail != null) {
                            val expectedTrueUp = detail.units * detail.rate
                            compare(Check.CHARGE, observed, expectedTrueUp, Charge.TRUE_UP)
                        } else {
                            checks.add(Finding(Check.CHARGE, Status.REVIEW, observed?.toPlainString(), null, charge = Charge.TRUE_UP))
                        }
                        continue
                    }
                    val provisional = when (charge) {
                        Charge.TAXES, Charge.OTHER, Charge.FUEL, Charge.ARREARS,
                        Charge.CREDITS, Charge.PRIOR_ROUNDING -> false
                        else -> Issue.UP_START_UNCONFIRMED in issues || Issue.AP_RATES_UNCONFIRMED in issues ||
                            Issue.CHECK_DISCOUNT_COMBINATION in issues ||
                            (Issue.MH_RATE_CONFLICT in issues && charge != Charge.FIXED)
                    }
                    compare(Check.CHARGE, observed, target, charge, provisional = provisional)
                }
                // The engine returns pre-rounding amounts. Printed rounding is not independently verified.
                // Include true-up (not independently calculable) in the net comparison when present.
                val printedNet = bill.printedRounding?.let { bill.payable?.subtract(it) }
                val netForCompare = tariff.netBeforeUtilityRounding?.let { net ->
                    bill.charges[Charge.TRUE_UP]?.let { net + it } ?: net
                }
                compare(Check.NET, printedNet, netForCompare)
                if (bill.printedRounding != null && bill.printedRounding.signum() != 0) {
                    checks.add(Finding(Check.BREAKDOWN, Status.REVIEW))
                }
            }
        }
        return report(tariff)
    }
}
