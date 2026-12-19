package bijlicheck.vision.bill

import bijlicheck.vision.text.Box
import bijlicheck.vision.text.PageText
import bijlicheck.vision.text.Word
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate

/** Lines of a bill that the checks need. The name, address and consumer number are never taken from the page. */
enum class BillField { METER, FROM, TO, OPENING, CLOSING, MULTIPLIER, UNITS, LOAD,
    FIXED, CUSTOMER, ENERGY, WHEELING, FUEL, TAXES, OTHER, ARREARS, CREDITS, ROUNDING, PAYABLE, CATEGORY, PP_TRUE_UP, RECORDED_MD, TRUEUP_FY }

enum class Utility {
    MSEDCL, PVVNL, PuVVNL, MVVNL, DVVNL, KESCO, APEPDCL, APSPDCL, APCPDCL, TGSPDCL;

    val andhra get() = this == APEPDCL || this == APSPDCL || this == APCPDCL
}

/** Suggestions for the user to compare with the bill. Anything unclear is left out. */
data class BillPage(
    val values: Map<BillField, String> = emptyMap(),
    val utility: Utility? = null,
    val actualReading: Boolean? = null,
    val uncertain: Set<BillField> = emptySet()
)

private fun pattern(text: String) = Regex(text, RegexOption.IGNORE_CASE)

private const val CHARGES = """(?:charges?|chrg)\b"""
private const val READING = """(?:meter\s+)?(?:reading|rdg)\b(?!\s*date)"""
private val LABELS = mapOf(
    BillField.METER to pattern("""\bmeter\s*(?:serial\s*)?(?:no|number)\b|\bM\s?No\b|\bnew\s+m[ti]r\s+no\b"""),
    BillField.FROM to pattern("""\b(?:previous|prev|last)\.?\s+(?:meter\s+)?(?:reading|rdg)\s+date\b"""),
    BillField.TO to pattern("""\b(?:current|present|curr)\.?\s+(?:meter\s+)?(?:reading|rdg)\s+date\b"""),
    BillField.OPENING to pattern("""\b(?:previous|prev|last)\.?\s+$READING"""),
    BillField.CLOSING to pattern("""\b(?:current|present|curr)\.?\s+$READING"""),
    BillField.MULTIPLIER to pattern("""\b(?:multiplying|multiplication)\s+factor\b|\bMF\b"""),
    BillField.UNITS to pattern("""\b(?:units?\s+(?:consumed|billed)|(?:billed|total)\s+units?|(?:total\s+)?consumption)\b"""),
    BillField.LOAD to pattern("""\b(?:sanctioned|contracted|contract|connected)\s+(?:load|demand)\b|\bcon[ti]rac[ti]ed\s+load\b"""),
    BillField.FIXED to pattern("""\bfixed\s+$CHARGES"""),
    BillField.ENERGY to pattern("""\benergy\s+$CHARGES"""),
    BillField.CUSTOMER to pattern("""\bcust(?:omer)?\.?\s+$CHARGES"""),
    BillField.WHEELING to pattern("""\bwheeling\s+charges?\b"""),
    BillField.FUEL to pattern("""\b(?:fuel\s+(?:adjustment|surcharge)(?:\s+charges?)?|F\.?A\.?C\.?|FPPAS?)(?=\s|$)"""),
    BillField.TAXES to pattern("""\belectricity\s+duty\b|^ED\b(?!\s*int)"""),
    BillField.ARREARS to pattern("""\b(?:(?:previous|net|principal)\s+)?arrears?\b"""),
    BillField.CREDITS to pattern("""\b[gc]ov[ti]\.?\s+su[bp]s[il]dy\b"""),
    BillField.ROUNDING to pattern("""\bloss\s*/\s*gain\b|\bround(?:ing)?\s*(?:off|ed)?\b"""),
    BillField.PAYABLE to pattern("""\b(?:(?:net\s+|total\s+)?(?:amount\s+payable|payable(?:\s+amount)?)|total\s+bill\s+amount|net\s+bill\s+amount)\b|\bne?t\s+bill\b(?!\s+am)"""),
    BillField.RECORDED_MD to pattern("""\brecorded\s+MD\b|\bMD\s*\(?recorded\)?""")
)

/** Labels that end the previous value, although their own value is not used. */
private val OTHER_LABELS = pattern("""\b(?:bill|due|consumer|account|issue)\s+(?:no|number|date|month)\b|\bafter\s+due\b""")
private val LATE = pattern("""\b(?:after|late|if\s+paid)\b""")

private val UTILITIES = mapOf(
    Utility.TGSPDCL to pattern("""\bT[ .-]*[GS][ .-]*S[ .-]*P[ .-]*D[ .-]*C[ .-]*L\b|\bsouthern\s+power\s+distribution\s+company.{0,32}telangana\b|\btelangana\s+(?:state\s+)?southern\s+power"""),
    Utility.MSEDCL to pattern("""\bMSEDCL\b|\bmahavitaran\b|\bmahadiscom\b|\bmaharashtra\s+state\s+electricity\b"""),
    Utility.PVVNL to pattern("""\bPVVNL\b|\bpaschimanchal\b"""),
    Utility.PuVVNL to pattern("""\bPuVVNL\b|\bpurvanchal\b"""),
    Utility.MVVNL to pattern("""\bMVVNL\b|\bmadhyanchal\b"""),
    Utility.DVVNL to pattern("""\bDVVNL\b|\bdakshinanchal\b"""),
    Utility.APEPDCL to pattern("""\bAPEPDCL\b"""),
    Utility.APSPDCL to pattern("""\bAPSPDCL\b"""),
    Utility.APCPDCL to pattern("""\bAPCPDCL\b"""),
    Utility.KESCO to pattern("""\bKESCO\b|\bkanpur\s+electricity\b""")
)
// "Average units" is left out, as bills with a true reading print the usual use next to it.
private val ESTIMATED = pattern("""\b(?:estimated|average|avg|provisional|assessed)\s+(?:bill|billing|reading)\b|\b(?:estimated|provisional|assessed)\s+units?\b|\b(?:reading|meter|bill)\s+(?:status|type|basis|remark)\s*[:-]?\s*(?:estimated|average|avg|provisional|assessed|locked|faulty|RNA|RNT|IDF|ADF)\b""")
private val ACTUAL = pattern("""\b(?:reading|meter|bill)\s+(?:status|type|basis|remark)\s*[:-]?\s*(?:actual|normal|ok)\b""")

private val NUMBER = Regex("""(?:₹|Rs\.?)?([+-]?(?:\d+|\d{1,3}(?:,\d{2,3})*,\d{3})(?:\.\d{1,4})?)(?:/-)?""", RegexOption.IGNORE_CASE)
private val MONEY = setOf(BillField.CUSTOMER, BillField.CREDITS, BillField.FIXED, BillField.ENERGY, BillField.WHEELING, BillField.FUEL, BillField.TAXES,
    BillField.ARREARS, BillField.ROUNDING, BillField.PAYABLE)
private val DATES = setOf(BillField.FROM, BillField.TO)

private class Label(val field: BillField?, val first: Int, val last: Int, val box: Box)

fun readBillPage(page: PageText): BillPage {
    val found = mutableMapOf<BillField, MutableSet<String>>()
    val rows = page.rows.map(::mend)
    rows.forEachIndexed { index, row ->
        val labels = labels(row)
        labels.forEachIndexed { i, label ->
            if (label.field == null) return@forEachIndexed
            val beside = row.subList(label.last + 1, labels.getOrNull(i + 1)?.first ?: row.size)
            val value = value(label.field, beside) ?: if (beside.any { NUMBER.matches(it.text) }) null else {
                // In a table, the value is under its heading.
                rows.drop(index + 1).takeWhile { it.first().box.top - label.box.bottom < label.box.height * 5 }
                    .filter { labels(it).isEmpty() }
                    .firstNotNullOfOrNull { below ->
                        value(label.field, below.filter { it.box.left < label.box.right && it.box.right > label.box.left })
                    }
            }
            if (value != null) found.getOrPut(label.field) { mutableSetOf() }.add(value)
        }
    }
    // Two different values for one line mean that one of them is something else.
    val values = found.mapNotNull { (field, all) ->
        (if (field == BillField.METER) oneSerial(all) else all.singleOrNull())?.let { field to it }
    }.toMap().plus(readAndhraRows(rows)).toMutableMap()
    checkPayable(rows, values)
    checkMultiplier(values)
    val lines = rows.map { row -> row.joinToString(" ") { it.text } }
    val estimated = lines.any(ESTIMATED::containsMatchIn)
    val names = UTILITIES.filterValues { name -> lines.any(name::containsMatchIn) }.keys
    val thermal = names.isEmpty() && looksLikeTelangana(lines)
    // A photographed top edge sometimes clips the first character of the heading.
    val utility = if (thermal && lines.take(4).any { pattern("""^\s*[I1]?GSPDCL\b""").containsMatchIn(it) })
        Utility.TGSPDCL else names.singleOrNull()
    val uncertain = found.filter { (field, options) -> options.size > 1 && field !in values }.keys.toMutableSet()
    if (utility == Utility.TGSPDCL || thermal) {
        readTelangana(lines, values, uncertain)
        checkMultiplier(values)
    }
    if (BillField.MULTIPLIER in found && BillField.MULTIPLIER !in values) uncertain.add(BillField.MULTIPLIER)
    return BillPage(values, utility, if (estimated) false else if (lines.any(ACTUAL::containsMatchIn)) true else null, uncertain)
}

private val LOAD = Regex("""(\d+(?:\.[\dOo]{1,2})?)KW""", RegexOption.IGNORE_CASE)
private val GLUED = Regex("""([A-Za-z][A-Za-z ]*:)(\S+)""")
private val COMMA_PAISE = Regex("""[+-]?\d+,\d{2}""")
private val WHOLE_PART = Regex("""[+-]?\d[\d,]*[.,]""")
private val DAY_PART = Regex("""\d{1,2}[-/]""")
private val MONTH_PART = Regex("""\d{1,2}[-/]\d{4}""")

/** Narrow printers leave a gap after a point or dash, which the recogniser takes for a new word. */
private fun mend(row: List<Word>): List<Word> {
    val words = mutableListOf<Word>()
    for (piece in row.flatMap(::split)) {
        // A dash is at times read as a dash and a bracket.
        val word = piece.copy(text = piece.text.replace("-(", "-"))
        val last = words.lastOrNull()
        val text = word.text.replace("(", "")
        val fits = last != null && word.box.left - last.box.right < word.box.height &&
            (WHOLE_PART.matches(last.text) && Regex("""\d{2}""").matches(text) || DAY_PART.matches(last.text) && MONTH_PART.matches(text))
        if (fits) words[words.lastIndex] = Word(last!!.text + text, last.box.copy(right = word.box.right)) else words += word
    }
    // No Indian number groups its last two digits, so a comma there is a misread point.
    return words.map { if (COMMA_PAISE.matches(it.text)) it.copy(text = it.text.replace(',', '.')) else it }
}

/** "MF:1.0" is a label and its value. */
private fun split(word: Word): List<Word> {
    val (label, value) = GLUED.matchEntire(word.text)?.destructured ?: return listOf(word)
    val at = word.box.left + (word.box.right - word.box.left) * label.length / word.text.length
    return listOf(Word(label, word.box.copy(right = at)), Word(value, word.box.copy(left = at)))
}

/** A bill may print the meter number twice. A first digit read as a letter once does not spoil the other. */
private fun oneSerial(all: Set<String>): String? = all.singleOrNull() ?: all.filter { it.all(Char::isDigit) }.singleOrNull()
    ?.takeIf { plain -> all.all { it.length == plain.length && it.drop(1) == plain.drop(1) } }

private val READING_ROW = pattern("""^(pres|prev)\s+k\S{1,3}\b""")
private val FUEL_ROW = pattern("""^FPPCA""")
private val ARREARS_ROW = pattern("""^arrears\W*$""")
private val NET_ROW = pattern("""^ne?t\s+bill\b""")
private val AFTER_SUBSIDY = pattern("""^bill\s+aft\s+sub\b""")
private val PLAIN_MONEY = Regex("""[+-]?\d+\.\d\d""")

private fun List<Word>.line() = joinToString(" ") { it.text }
private fun List<Word>.money(): BigDecimal? = map { it.text }.filter(PLAIN_MONEY::matches).singleOrNull()?.toBigDecimal()

/** Lines that the narrow bills of Andhra Pradesh lay out in their own way. */
private fun readAndhraRows(rows: List<List<Word>>): Map<BillField, String> {
    val values = mutableMapOf<BillField, String>()
    for (row in rows) {
        val which = READING_ROW.find(row.line())?.groupValues?.get(1)?.lowercase() ?: continue
        val (reading, date) = if (which == "pres") BillField.CLOSING to BillField.TO else BillField.OPENING to BillField.FROM
        // Reading, date and a status code.
        val at = row.indexOfFirst { parseDate(it.text) != null }
        if (at < 1) continue
        values[date] = showDate(parseDate(row[at].text)!!)
        row[at - 1].text.takeIf { Regex("\\d{1,7}(\\.\\d)?").matches(it) }?.let { values[reading] = it }
    }
    // Fuel adjustments of several years are listed one by one. One that cannot be read would make the sum wrong.
    val fuel = rows.filter { FUEL_ROW.containsMatchIn(it.line()) }.map { it.money() }
    if (fuel.isNotEmpty() && null !in fuel) values[BillField.FUEL] = fuel.sumOf { it!! }.toPlainString()
    // Arrears from before and after April stand under their heading.
    val heading = rows.indexOfFirst { ARREARS_ROW.matches(it.line()) }
    val end = rows.indexOfFirst { NET_ROW.containsMatchIn(it.line()) }
    if (heading >= 0 && end in heading + 2..heading + 4) {
        val parts = rows.subList(heading + 1, end).map { it.money() }
        if (null !in parts) values[BillField.ARREARS] = parts.sumOf { it!! }.toPlainString()
    }
    return values
}

/** A multiplier of 1.0 that lost its point looks like 10. The units show which it was, but the user fills it in. */
private fun checkMultiplier(values: MutableMap<BillField, String>) {
    fun number(field: BillField) = values[field]?.toBigDecimalOrNull()
    val used = (number(BillField.CLOSING) ?: return) - (number(BillField.OPENING) ?: return)
    if (values[BillField.MULTIPLIER] == "10" && number(BillField.UNITS)?.compareTo(used) == 0) values.remove(BillField.MULTIPLIER)
}

/** The total is printed large, and a lost digit would pass unnoticed. The lines above it say what it must be. */
private fun checkPayable(rows: List<List<Word>>, values: MutableMap<BillField, String>) {
    val before = rows.filter { AFTER_SUBSIDY.containsMatchIn(it.line()) }.map { it.money() }.singleOrNull() ?: return
    val total = before + (values[BillField.ARREARS]?.toBigDecimal() ?: return)
    val read = values[BillField.PAYABLE] ?: return
    if (read.toBigDecimal().compareTo(total) == 0) return
    if (total.toPlainString().endsWith(read)) values[BillField.PAYABLE] = total.toPlainString() else values.remove(BillField.PAYABLE)
}

private fun labels(row: List<Word>): List<Label> {
    val starts = mutableListOf<Int>()
    val line = buildString {
        for (word in row) {
            if (isNotEmpty()) append(' ')
            starts.add(length)
            append(word.text.trimEnd(':', '-', '='))
        }
    }
    fun label(field: BillField?, match: MatchResult): Label {
        val first = starts.indexOfLast { it <= match.range.first }
        val last = starts.indexOfLast { it <= match.range.last }
        return Label(field, first, last, Box(row[first].box.left, row[first].box.top, row[last].box.right, row[first].box.bottom))
    }
    return (LABELS.flatMap { (field, name) ->
        name.findAll(line).filterNot { field == BillField.PAYABLE && LATE.containsMatchIn(line) }.map { label(field, it) }
    } + OTHER_LABELS.findAll(line).map { label(null, it) }).sortedBy { it.first }
}

private fun value(field: BillField, words: List<Word>): String? {
    if (field in DATES) return words.mapNotNull { parseDate(it.text) }.singleOrNull()?.let(::showDate)
    if (field == BillField.METER) {
        return words.map { it.text.trim(':', '-').uppercase() }.filter { Regex("""[A-Z]{0,4}\d{5,12}[A-Z]?""").matches(it) }.singleOrNull()
    }
    if (field == BillField.LOAD) {
        // Run together with its unit, and with the zeros read as letters.
        LOAD.matchEntire(words.joinToString("") { it.text }.trim(':'))?.let { return it.groupValues[1].replace('O', '0').replace('o', '0') }
    }
    if (field == BillField.RECORDED_MD) {
        LOAD.matchEntire(words.joinToString("") { it.text }.trim(':'))?.let { return it.groupValues[1].replace('O', '0').replace('o', '0') }
    }
    val numbers = words.mapNotNull { NUMBER.matchEntire(it.text.trim(':', '='))?.groupValues?.get(1)?.replace(",", "") }
    val number = numbers.singleOrNull() ?: if (field in MONEY) amount(numbers) else null
    return number?.takeIf { field == BillField.ROUNDING || field == BillField.FUEL || field == BillField.ARREARS || !it.startsWith("-") }?.removePrefix("+")
}

/** Charge lines often show units and a rate before the amount, as in 150 @ 1.60 240.00. */
private fun amount(numbers: List<String>): String? {
    if (numbers.size == 3) {
        val (units, rate, total) = numbers.map { it.toBigDecimal() }
        if ((units * rate - total).abs() < BigDecimal("0.01")) return numbers.last()
    }
    return numbers.filter { Regex("""[+-]?\d+\.\d\d""").matches(it) }.singleOrNull()
}

/** Accepts day, month, year with a two or four digit year, as printed on Indian bills. */
fun parseDate(text: String): LocalDate? {
    val parts = Regex("""(\d{1,2})[-/.](\d{1,2}|[A-Za-z]{3})[-/.](\d{4}|\d{2})""").matchEntire(text.trim())?.groupValues ?: return null
    val month = parts[2].toIntOrNull()
        ?: (listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(parts[2].lowercase()) + 1)
    val year = parts[3].toInt().let { if (it < 100) 2000 + it else it }
    return try {
        LocalDate.of(year, month, parts[1].toInt())
    } catch (_: DateTimeException) {
        null
    }
}

fun showDate(date: LocalDate) = "%02d-%02d-%d".format(java.util.Locale.ROOT, date.dayOfMonth, date.monthValue, date.year)

fun parseNumber(text: String): BigDecimal? =
    text.trim().replace(",", "").takeIf { Regex("""-?\d{1,9}(\.\d{1,4})?""").matches(it) }?.toBigDecimal()
