package bijlicheck.vision.bill

import bijlicheck.billing.tariff.ApAccount
import bijlicheck.billing.tariff.ApLicensee
import bijlicheck.billing.tariff.BillAmounts
import bijlicheck.billing.tariff.Charge
import bijlicheck.billing.tariff.Cycle
import bijlicheck.billing.tariff.Demand
import bijlicheck.billing.tariff.Issue
import bijlicheck.billing.tariff.MhAccount
import bijlicheck.billing.tariff.MhCategory
import bijlicheck.billing.tariff.Payment
import bijlicheck.billing.tariff.Phase
import bijlicheck.billing.tariff.TgAccount
import bijlicheck.billing.tariff.TgCategory
import bijlicheck.billing.tariff.UpAccount
import bijlicheck.billing.tariff.UpCategory
import bijlicheck.billing.tariff.UpLicensee
import bijlicheck.billing.xray.Basis
import bijlicheck.billing.xray.Bill
import bijlicheck.billing.xray.BillXray
import bijlicheck.billing.xray.Check
import bijlicheck.billing.xray.Evidence
import bijlicheck.billing.xray.Finding
import bijlicheck.billing.xray.Meter
import bijlicheck.billing.xray.Status
import bijlicheck.billing.xray.TrueUpDetail
import bijlicheck.vision.records.meterKey
import java.io.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Properties

/** What the bill says the connection is for. */
enum class Supply { HOME, VILLAGE, LOW_INCOME, SHOP }

/** The bill as the user confirmed it. [everyCharge] means no printed charge was left out. */
data class BillEntry(
    val text: Map<BillField, String> = emptyMap(),
    val utility: Utility? = null,
    val supply: Supply? = null,
    val threePhase: Boolean? = null,
    val corporationArea: Boolean? = null,
    val actualReading: Boolean? = null,
    val everyCharge: Boolean? = null
) : Serializable {
    fun number(field: BillField) = text[field]?.let(::parseNumber)
    fun date(field: BillField) = text[field]?.let(::parseDate)

    /** Filled in, but not in a form that can be used. */
    fun isWrong(field: BillField): Boolean {
        val typed = text[field].orEmpty()
        if (typed.isBlank() || field == BillField.METER || field == BillField.CATEGORY || field == BillField.TRUEUP_FY) return false
        if (field == BillField.FROM || field == BillField.TO || field == BillField.DUE) {
            val date = date(field) ?: return true
            return field == BillField.TO && date(BillField.FROM)?.let { it >= date } == true
        }
        val number = number(field) ?: return true
        return when (field) {
            BillField.MULTIPLIER, BillField.LOAD -> number.signum() <= 0
            BillField.PP_TRUE_UP, BillField.ROUNDING, BillField.FUEL, BillField.OTHER, BillField.ARREARS -> false
            else -> number.signum() < 0
        }
    }

    fun isMissing(field: BillField) = field in NEEDED && text[field].isNullOrBlank() &&
        !(utility == Utility.TGSPDCL && field == BillField.LOAD)

    val ready: Boolean
        get() = BillField.entries.none { isWrong(it) || isMissing(it) } && utility != null && supply != null &&
            actualReading != null && everyCharge != null &&
            (utility != Utility.MSEDCL || (threePhase != null && corporationArea != null))

    private companion object {
        val NEEDED = setOf(BillField.FROM, BillField.TO, BillField.UNITS, BillField.LOAD, BillField.PAYABLE)
    }
}

/** A reading from a meter photo the user saved earlier. [photo] is its file name without the ending. */
data class OwnReading(val serial: String, val date: LocalDate, val kwh: BigDecimal, val photo: String? = null)

enum class Note { ESTIMATED, OLD_DUES, LONG_PERIOD, NO_OWN_READING, OWN_READING, OWN_READING_CONFLICT }

sealed class Line {
    data class Engine(val finding: Finding) : Line()
    data class Own(val note: Note, val reading: OwnReading? = null, val billed: BigDecimal? = null,
                   val billedOn: LocalDate? = null, val amount: BigDecimal? = null) : Line()
}

/** [wrong] does not add up, [ask] needs an answer from the electricity company, [unchecked] could not be judged. */
data class BillResult(val wrong: List<Line>, val ask: List<Line>, val right: List<Line>, val unchecked: List<Line>)

private val CHARGES = mapOf(
    BillField.FIXED to Charge.FIXED, BillField.CUSTOMER to Charge.CUSTOMER, BillField.ENERGY to Charge.ENERGY, BillField.WHEELING to Charge.WHEELING,
    BillField.FUEL to Charge.FUEL, BillField.TAXES to Charge.TAXES, BillField.OTHER to Charge.OTHER,
    BillField.ARREARS to Charge.ARREARS, BillField.CREDITS to Charge.CREDITS
)

/** Bills print these as one fixed charge. */
private val FIXED_PARTS = setOf(Charge.FIXED, Charge.URBAN, Charge.EXTRA_LOAD)

/** Amounts the app has no independent record of, so asking for one would only repeat the charge lines. */
internal val NO_RECORD = setOf(
    Issue.NEED_FUEL, Issue.NEED_TAXES, Issue.NEED_OTHER_CHARGES, Issue.NEED_ARREARS, Issue.NEED_CREDITS,
    Issue.NEED_PRIOR_ROUNDING
)
private val READINGS = setOf(Check.OPENING, Check.CLOSING, Check.INDEPENDENT_UNITS)
private val PAISA = BigDecimal("0.01")

/** A shop tariff on the bill is checked against home rates, as this app is for homes. */
internal fun BillEntry.maharashtraAccount(): MhAccount? {
    val load = number(BillField.LOAD)
    if (utility != Utility.MSEDCL || load == null) return null
    return MhAccount(
        if (supply == Supply.LOW_INCOME) MhCategory.BPL else MhCategory.RESIDENTIAL, load,
        if (threePhase == true) Phase.THREE else Phase.SINGLE, corporationArea == true, Payment.POSTPAID, null
    )
}

internal fun BillEntry.upAccount(): UpAccount? {
    val load = number(BillField.LOAD)
    if (utility == null || UpLicensee.entries.none { it.name == utility.name } || load == null) return null
    val category = when (supply) {
        Supply.VILLAGE -> UpCategory.RURAL
        Supply.LOW_INCOME -> UpCategory.OTHER_LIFELINE
        else -> UpCategory.OTHER_METERED
    }
    return UpAccount(UpLicensee.valueOf(utility.name), category, load, Demand.ContractOnly, Payment.POSTPAID)
}

internal fun BillEntry.andhraAccount(): ApAccount? {
    val load = number(BillField.LOAD)
    return if (utility?.andhra == true && load != null) ApAccount(ApLicensee.valueOf(utility.name), load) else null
}

/** [entry] must be ready. [sourceId] names the bill photo. */
fun checkBill(entry: BillEntry, sourceId: String, own: List<OwnReading>): BillResult {
    require(entry.ready)
    val utility = entry.utility!!
    val from = entry.date(BillField.FROM)!!
    val to = entry.date(BillField.TO)!!
    val units = entry.number(BillField.UNITS)!!
    val payable = entry.number(BillField.PAYABLE)!!
    val charges = CHARGES.mapNotNull { (field, charge) ->
        val mapped = when {
            utility == Utility.TGSPDCL && charge == Charge.TAXES -> Charge.ELECTRICITY_DUTY
            else -> charge
        }
        entry.number(field)?.let { mapped to if (mapped == Charge.CREDITS) it.negate() else it }
    }.toMap().toMutableMap().apply {
        entry.number(BillField.PP_TRUE_UP)?.let { amount ->
            val key = if (utility == Utility.TGSPDCL) Charge.TRUE_UP else Charge.OTHER
            this[key] = (this[key] ?: BigDecimal.ZERO) + amount
        }
    }.let { printed ->
        // Andhra bills print energy at full cost and then a subsidy. The rates are for what is left.
        val subsidy = printed[Charge.CREDITS]
        val energy = printed[Charge.ENERGY]
        if (!utility.andhra || subsidy == null || energy == null) printed else printed - Charge.CREDITS + (Charge.ENERGY to energy + subsidy)
    }
    // Bills are rounded, some to the nearest ten rupees. A small gap with no rounding line is not an error.
    // Only a printed loss/gain or round-off under one rupee is rounding; anything bigger was read wrong.
    val gap = payable - charges.values.fold(BigDecimal.ZERO, BigDecimal::add)
    val rounding = entry.number(BillField.ROUNDING)?.takeIf { it.abs() < BigDecimal.ONE }
        // A rounding line read unusably large still shows one exists; a remainder under a rupee is that line.
        ?: gap.takeIf { BillField.ROUNDING in entry.text && it.abs() < BigDecimal.ONE }
        ?: BigDecimal.ZERO.takeIf { gap.signum() == 0 || gap.abs() >= BigDecimal.TEN }
    val trueUp = parseTrueUp(entry.text[BillField.TRUEUP_FY] ?: entry.text[BillField.PP_TRUE_UP])
    // The connection is the user's only one here, so the consumer number is not needed.
    val meter = Meter("home", serial(entry).ifEmpty { "not given" }, "import-kWh")
    fun bill(licensee: String, category: String) = Bill(
        meter, licensee, if (entry.supply == Supply.SHOP) "SHOP" else category, Cycle(from, to, units),
        entry.number(BillField.OPENING), entry.number(BillField.CLOSING), entry.number(BillField.MULTIPLIER),
        if (entry.actualReading == true) Basis.ACTUAL else Basis.ESTIMATED, charges, entry.everyCharge == true,
        rounding, payable, sourceId, confirmed = true, trueUpDetail = trueUp
    )
    // Taxes, dues and credits printed on the bill are its own claims, so they are not used as evidence.
    val evidence = Evidence(meter, null, emptyList(), BillAmounts())
    val report = if (utility == Utility.TGSPDCL) {
        val load = entry.number(BillField.LOAD)
        val md = entry.number(BillField.RECORDED_MD)
        if (load != null && load.signum() > 0) {
            val tgCategory = entry.text[BillField.CATEGORY]?.let { cat ->
                val short = cat.split(" ").firstOrNull()?.uppercase()
                    ?.replace("1A", "I_A")?.replace("1-B", "I_B_i")?.replace("1B", "I_B_i") ?: ""
                try { TgCategory.valueOf("LT_$short") } catch (_: IllegalArgumentException) { null }
            }
            val categoryName = tgCategory?.name ?: when {
                units <= 100.toBigDecimal() -> "LT_I_A"
                units <= 200.toBigDecimal() -> "LT_I_B_i"
                else -> "LT_I_B_ii"
            }
            BillXray.verify(bill(utility.name, categoryName), evidence, TgAccount(load, tgCategory, md))
        } else {
            BillXray.verifyWithoutTariff(bill(utility.name, entry.supply!!.name), evidence)
        }
    } else if (utility == Utility.MSEDCL) {
        val account = entry.maharashtraAccount()!!
        BillXray.verify(bill("MSEDCL", account.category.name), evidence, account)
    } else if (utility.andhra) {
        BillXray.verify(bill(utility.name, "DOMESTIC"), evidence, entry.andhraAccount()!!)
    } else {
        val account = entry.upAccount()!!
        BillXray.verify(bill(utility.name, account.category.name), evidence, account)
    }

    val wrong = mutableListOf<Line>()
    val ask = mutableListOf<Line>()
    val right = mutableListOf<Line>()
    val unchecked = mutableListOf<Line>()
    val subsidised = utility.andhra && entry.number(BillField.CREDITS) != null
    for (each in joinFixed(report.findings)) {
        // This figure is not printed on the bill, so it must not be called the energy charge.
        val finding = if (subsidised && each.charge == Charge.ENERGY) each.copy(charge = Charge.ENERGY_LESS_SUBSIDY) else each
        if (finding.check in READINGS || finding.check == Check.BASIS || finding.issue in NO_RECORD) continue
        if (finding.check == Check.TARIFF && finding.issue == Issue.NON_MONTHLY_CYCLE && from.plusMonths(1) < to) continue
        // The user gave both sides of these, so a match says nothing about the bill.
        if (finding.check == Check.LICENSEE || (finding.check == Check.CATEGORY && finding.status == Status.MATCH)) continue
        val line = Line.Engine(finding)
        val difference = finding.difference
        when {
            finding.status == Status.DIFFERENCE -> wrong.add(line)
            finding.status == Status.MATCH -> right.add(line)
            difference == null -> unchecked.add(line)
            difference.abs() < PAISA -> unchecked.add(line)
            else -> ask.add(line)
        }
    }
    if (entry.actualReading == false) ask.add(0, Line.Own(Note.ESTIMATED))
    charges[Charge.ARREARS]?.takeIf { it.signum() > 0 }?.let { ask.add(Line.Own(Note.OLD_DUES, amount = it)) }
    if (from.plusMonths(1) < to) ask.add(Line.Own(Note.LONG_PERIOD, amount = ChronoUnit.DAYS.between(from, to).toBigDecimal()))
    compareWithOwn(entry, from, to, units, own, wrong, ask, right, unchecked)
    return BillResult(wrong, ask, right, unchecked)
}

/** Parse "FY-xxxx-xx Units N @50P" (P = paise) from a true-up line or TRUEUP_FY field. */
internal fun parseTrueUp(raw: String?): TrueUpDetail? {
    if (raw == null) return null
    val unitsMatch = Regex("""Units\s+(\d+)\s+@(\d+)P""", RegexOption.IGNORE_CASE).find(raw) ?: return null
    val units = unitsMatch.groupValues[1].toBigDecimalOrNull() ?: return null
    val rate = unitsMatch.groupValues[2].toBigDecimalOrNull()?.movePointLeft(2) ?: return null
    return TrueUpDetail(units, rate)
}

private fun serial(entry: BillEntry) = plainSerial(entry.text[BillField.METER].orEmpty())
internal fun plainSerial(text: String) = text.uppercase().filter { it.isLetterOrDigit() }

private fun joinFixed(findings: List<Finding>): List<Finding> {
    val parts = findings.filter { it.check == Check.CHARGE && it.charge in FIXED_PARTS }
    val fixed = parts.firstOrNull { it.charge == Charge.FIXED }
    if (parts.size < 2 || fixed?.observed == null) return findings
    fun sum(value: (Finding) -> String?) =
        parts.mapNotNull { value(it)?.toBigDecimal() }.fold(BigDecimal.ZERO, BigDecimal::add)
    val observed = sum { it.observed }
    val expected = sum { it.expected }
    val joined = fixed.copy(
        status = when {
            fixed.status == Status.REVIEW -> Status.REVIEW
            observed.compareTo(expected) == 0 -> Status.MATCH
            else -> Status.DIFFERENCE
        },
        observed = observed.toPlainString(), expected = expected.toPlainString(), difference = observed - expected
    )
    return findings.mapNotNull { if (it === fixed) joined else it.takeIf { it !in parts } }
}

/**
 * A meter only counts up. A photo taken after the billed reading must not show less than it, and one taken
 * before must not show more. On the same day, a difference of up to a day's use is normal.
 */
private fun compareWithOwn(
    entry: BillEntry, from: LocalDate, to: LocalDate, units: BigDecimal, own: List<OwnReading>,
    wrong: MutableList<Line>, ask: MutableList<Line>, right: MutableList<Line>, unchecked: MutableList<Line>
) {
    val readings = own.filter { entry.meterKey != null && it.serial.meterKey() == entry.meterKey }
    val daily = units.divide(ChronoUnit.DAYS.between(from, to).toBigDecimal(), 3, RoundingMode.UP)
    var compared = false
    for ((field, date) in listOf(BillField.OPENING to from, BillField.CLOSING to to)) {
        val billed = entry.number(field) ?: continue
        val conflict = readings.firstOrNull {
            (it.date > date && it.kwh < billed) || (it.date < date && it.kwh > billed)
        }
        val sameDay = readings.firstOrNull { it.date == date }
        fun line(note: Note, reading: OwnReading) = Line.Own(note, reading, billed, date)
        if (conflict != null) wrong.add(line(Note.OWN_READING_CONFLICT, conflict))
        else if (sameDay != null) {
            val close = (sameDay.kwh - billed).abs() <= daily
            (if (close) right else ask).add(line(Note.OWN_READING, sameDay))
        }
        compared = compared || conflict != null || sameDay != null
    }
    if (!compared) unchecked.add(0, Line.Own(Note.NO_OWN_READING))
}

/** Keeps what the phone read next to what the user confirmed, and what the checks found. */
fun billRecord(read: BillPage?, entry: BillEntry, result: BillResult) = Properties().apply {
    read?.values?.forEach { (field, value) -> setProperty("read.${field.name.lowercase()}", value) }
    read?.utility?.let { setProperty("read.utility", it.name) }
    entry.text.filterValues { it.isNotBlank() }
        .forEach { (field, value) -> setProperty("confirmed.${field.name.lowercase()}", value.trim()) }
    for ((name, value) in mapOf(
        "utility" to entry.utility, "supply" to entry.supply, "threePhase" to entry.threePhase,
        "corporationArea" to entry.corporationArea, "actualReading" to entry.actualReading,
        "everyCharge" to entry.everyCharge
    )) if (value != null) setProperty("confirmed.$name", value.toString())
    setProperty("result.wrong", result.wrong.size.toString())
    setProperty("result.ask", result.ask.size.toString())
}
