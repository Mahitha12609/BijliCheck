package bijlicheck.vision.meter

import bijlicheck.vision.text.Word
import java.math.BigDecimal
import java.util.Properties

enum class Subject { METER, BILL, UNCLEAR }

/** What a meter shows. [kwh] is the display, the rest is its label. Null means unknown, never a guess. */
data class MeterDetails(
    val serial: String? = null,
    val impPerKwh: Int? = null,
    val phases: Int? = null,
    val make: String? = null,
    val kwh: BigDecimal? = null
)

/** [details] are suggestions for the user to check against the label. */
data class MeterLabel(val subject: Subject, val details: MeterDetails = MeterDetails())

private fun pattern(text: String) = Regex(text, RegexOption.IGNORE_CASE)

// Text recognition often reads the i of "imp" as l, 1 or |, and a W as VV.
private const val IMP = """(?:[il1|]mp(?:ulses?|s)?|pulses?)"""
private const val KWH = """k(?:w|vv)h"""
private const val COUNT = """(\d{1,2},?\d{3}|\d{3})"""
private const val IMP_PER_KWH = """$IMP[ \t]*\.?[ \t]*(?:/|per|[il1|])?[ \t]*$KWH"""

private val PULSE_UNIT = pattern(IMP_PER_KWH)
private val PULSES = listOf(
    pattern("""(?<![\d.,])$COUNT[ \t]*$IMP_PER_KWH"""),
    // Narrow labels print the number on a line of its own, above the unit.
    Regex("""^[ \t]*$COUNT[ \t]*\n[ \t]*$IMP_PER_KWH""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)),
    pattern("""$IMP_PER_KWH[ \t]*[:=]\s*$COUNT(?!\d)"""),
    pattern("""$KWH[ \t]*=[ \t]*$COUNT[ \t]*$IMP""")
)
private val SERIAL = pattern(
    """\b(?:(?:meter|mtr)\s*(?:serial|sr|sl|s)?|serial|sr|sl|s)\s*\.?\s*(?:number|n[o0])[\s.:#-]*([A-Z]{0,4}[ -]?\d{5,12}[A-Z]?)\b"""
)
private val ONE_PHASE = pattern("""\b(?:1|one|single)[\s-]*(?:phase|ph\b|[øφ])|\b1\s?p\s?2\s?w\b""")
private val THREE_PHASE = pattern("""\b(?:3|three)[\s-]*(?:phase|ph\b|[øφ])|\b3\s?p\s?[34]\s?w\b""")
private val MAKES = mapOf(
    "Allied Engineering Works" to pattern("""\ballied engineering|\bAEW\b"""),
    "Avon" to pattern("""\bavon\b"""),
    "Elster" to pattern("""\belster\b"""),
    "Genus" to pattern("""\bgenus\b"""),
    "Holley" to pattern("""\bholley\b"""),
    "HPL" to pattern("""\bHPL\b"""),
    "Itron" to pattern("""\bitron\b"""),
    "Kimbal" to pattern("""\bkimbal\b"""),
    "L&T" to pattern("""\bL\s?&\s?T\b|\blarsen\b"""),
    "Landis+Gyr" to pattern("""\blandis\b"""),
    "Secure" to pattern("""\bsecure\b""")
)

// Indian and IEC standards that apply to electricity meters only.
private val STANDARD = pattern("""\bIS\s*[:-]?\s*(?:13779|14697|15884|15959|16444)\b|\bIEC\s*[:-]?\s*6205\d""")
private val METER_WORDS = listOf(
    pattern("""\b(?:static|smart|electronic|energy|prepayment|watt[\s-]?hour)\s+(?:\w+\s+)?meter\b"""),
    pattern("""\b[234]\s?-?\s?wire\b|\b[13]\s?p\s?[234]\s?w\b"""),
    pattern("""\bcl(?:ass)?\b[\s.:]*[012]\.\d""")
)
private val BILL_WORDS = listOf(
    pattern("""\bdue date\b"""), pattern("""\bbill (?:no|date|period|amount|month)"""),
    pattern("""\barrears?\b"""), pattern("""\bfixed charges?\b"""),
    pattern("""\bamount payable\b|\bpayable amount\b""")
)

/** Finds a meter's identity in text recognised from a photo. Conflicting values are left blank. */
fun readMeterLabel(text: String): MeterLabel {
    fun found(patterns: List<Regex>) = patterns.count { it.containsMatchIn(text) }

    val make = MAKES.filterValues { it.containsMatchIn(text) }.keys.singleOrNull()
    val subject = when {
        PULSE_UNIT.containsMatchIn(text) || STANDARD.containsMatchIn(text) -> Subject.METER
        found(BILL_WORDS) >= 2 -> Subject.BILL
        found(METER_WORDS) + (if (make != null) 1 else 0) >= 2 -> Subject.METER
        else -> Subject.UNCLEAR
    }
    // A bill prints a meter number too, but it is the utility's claim, not a look at the meter.
    if (subject == Subject.BILL) return MeterLabel(subject)

    val one = ONE_PHASE.containsMatchIn(text)
    val three = THREE_PHASE.containsMatchIn(text)
    return MeterLabel(
        subject,
        MeterDetails(
            serial = SERIAL.findAll(text).map { it.groupValues[1].uppercase().replace(Regex("[ -]"), "") }
                .distinct().singleOrNull(),
            impPerKwh = PULSES.flatMap { it.findAll(text) }.map { it.groupValues[1].replace(",", "").toInt() }
                .distinct().singleOrNull(),
            phases = if (one == three) null else if (one) 1 else 3,
            make = make
        )
    )
}

private val SERIAL_CAPTION = pattern("""(?:(?:meter|mtr)|serial|sr|sl|s)\W{0,2}n[o0]\W{0,2}""")
private val SERIAL_NUMBER = Regex("""\d{6,12}""")

/** Some labels print the number above its caption, with a barcode between them. Null unless there is just one. */
internal fun serialAboveCaption(rows: List<List<Word>>): String? = rows.flatten().filter { SERIAL_CAPTION.matches(it.text) }.flatMap { caption ->
    rows.flatten().filter {
        SERIAL_NUMBER.matches(it.text) && it.box.bottom <= caption.box.top && caption.box.top - it.box.bottom < it.box.height * 2.5 &&
            it.box.left < caption.box.right && it.box.right > caption.box.left
    }.map { it.text }
}.distinct().singleOrNull()

private val KWH_SIGN = pattern("""$KWH\W?""")
private val PLAIN_DECIMAL = Regex("""\d{1,8}\.\d{1,3}""")

/** The kWh sign of a display, not the one in a pulse rate such as 3200 imp/kWh. */
internal fun kwhSign(row: List<Word>): Word? =
    if (PULSE_UNIT.containsMatchIn(row.joinToString(" ") { it.text })) null
    else row.singleOrNull { KWH_SIGN.matches(it.text) }

/**
 * Displays also show voltage, load, date and kVAh in turn, so a number counts only with a kWh sign beside it.
 * Null if there is no such number, or more than one.
 */
fun displayReading(rows: List<List<Word>>, segments: List<SegmentNumber>): BigDecimal? {
    val answers = rows.flatMap { row ->
        val sign = kwhSign(row)?.box ?: return@flatMap emptyList()
        val shown = segments.filter { (_, box) ->
            sign.middle in (box.top - box.height / 2)..(box.bottom + box.height / 2) &&
                sign.left in box.left..(box.right + box.height * 3)
        }.map { it.digits }
        // Dot matrix displays look like print. The point must have been seen, as it is easily lost.
        shown.ifEmpty {
            listOfNotNull(row.lastOrNull { it.box.right <= sign.left }?.text?.takeIf(PLAIN_DECIMAL::matches))
        }
    }
    return answers.distinct().singleOrNull()?.let(::parseReading)
}

/** Null if [text] is not a reading a meter could show. */
fun parseReading(text: String): BigDecimal? =
    text.trim().takeIf { Regex("""\d{1,9}(\.\d{1,3})?""").matches(it) }?.toBigDecimal()

/** Null if [text] is not a pulse rate a household meter could have. */
fun parsePulseRate(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 100..99_999 }

/** Keeps what the phone read next to what the user confirmed, so corrections stay visible. */
fun meterRecord(read: MeterLabel?, confirmed: MeterDetails) = Properties().apply {
    fun put(prefix: String, details: MeterDetails) {
        details.serial?.let { setProperty("$prefix.serial", it) }
        details.impPerKwh?.let { setProperty("$prefix.impPerKwh", it.toString()) }
        details.phases?.let { setProperty("$prefix.phases", it.toString()) }
        details.make?.let { setProperty("$prefix.make", it) }
        details.kwh?.let { setProperty("$prefix.kwh", it.toPlainString()) }
    }
    read?.let {
        setProperty("read.subject", it.subject.name)
        put("read", it.details)
    }
    put("confirmed", confirmed)
}
