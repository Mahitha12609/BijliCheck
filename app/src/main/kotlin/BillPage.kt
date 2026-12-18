package bijlicheck.vision.bill

import bijlicheck.vision.text.Box
import bijlicheck.vision.text.PageText
import bijlicheck.vision.text.Word
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate

/** Lines of a bill that the checks need. The name, address and consumer number are never taken from the page. */
enum class BillField { METER, FROM, TO, OPENING, CLOSING, MULTIPLIER, UNITS, LOAD,
    FIXED, ENERGY, WHEELING, FUEL, TAXES, OTHER, ARREARS, CREDITS, ROUNDING, PAYABLE }

enum class Utility { MSEDCL, PVVNL, PuVVNL, MVVNL, DVVNL, KESCO }

/** Suggestions for the user to compare with the bill. Anything unclear is left out. */
data class BillPage(
    val values: Map<BillField, String> = emptyMap(),
    val utility: Utility? = null,
    val actualReading: Boolean? = null
)

private fun pattern(text: String) = Regex(text, RegexOption.IGNORE_CASE)

private const val READING = """(?:meter\s+)?(?:reading|rdg)\b(?!\s*date)"""
private val LABELS = mapOf(
    BillField.METER to pattern("""\bmeter\s*(?:serial\s*)?(?:no|number)\b"""),
    BillField.FROM to pattern("""\b(?:previous|prev|last)\.?\s+(?:meter\s+)?(?:reading|rdg)\s+date\b"""),
    BillField.TO to pattern("""\b(?:current|present|curr)\.?\s+(?:meter\s+)?(?:reading|rdg)\s+date\b"""),
    BillField.OPENING to pattern("""\b(?:previous|prev|last)\.?\s+$READING"""),
    BillField.CLOSING to pattern("""\b(?:current|present|curr)\.?\s+$READING"""),
    BillField.MULTIPLIER to pattern("""\b(?:multiplying|multiplication)\s+factor\b|\bMF\b"""),
    BillField.UNITS to pattern("""\b(?:units?\s+(?:consumed|billed)|(?:billed|total)\s+units?|(?:total\s+)?consumption)\b"""),
    BillField.LOAD to pattern("""\b(?:sanctioned|contracted|contract|connected)\s+(?:load|demand)\b"""),
    BillField.FIXED to pattern("""\bfixed\s+charges?\b"""),
    BillField.ENERGY to pattern("""\benergy\s+charges?\b"""),
    BillField.WHEELING to pattern("""\bwheeling\s+charges?\b"""),
    BillField.FUEL to pattern("""\b(?:fuel\s+(?:adjustment|surcharge)(?:\s+charges?)?|F\.?A\.?C\.?|FPPAS?)(?=\s|$)"""),
    BillField.TAXES to pattern("""\belectricity\s+duty\b"""),
    BillField.ARREARS to pattern("""\b(?:(?:previous|net|principal)\s+)?arrears?\b"""),
    BillField.ROUNDING to pattern("""\bround(?:ing)?\s*(?:off|ed)?\b"""),
    BillField.PAYABLE to pattern("""\b(?:(?:net\s+|total\s+)?(?:amount\s+payable|payable(?:\s+amount)?)|total\s+bill\s+amount|net\s+bill\s+amount)\b""")
)

/** Labels that end the previous value, although their own value is not used. */
private val OTHER_LABELS = pattern("""\b(?:bill|due|consumer|account|issue)\s+(?:no|number|date|month)\b|\bafter\s+due\b""")
private val LATE = pattern("""\b(?:after|late|if\s+paid)\b""")

private val UTILITIES = mapOf(
    Utility.MSEDCL to pattern("""\bMSEDCL\b|\bmahavitaran\b|\bmahadiscom\b|\bmaharashtra\s+state\s+electricity\b"""),
    Utility.PVVNL to pattern("""\bPVVNL\b|\bpaschimanchal\b"""),
    Utility.PuVVNL to pattern("""\bPuVVNL\b|\bpurvanchal\b"""),
    Utility.MVVNL to pattern("""\bMVVNL\b|\bmadhyanchal\b"""),
    Utility.DVVNL to pattern("""\bDVVNL\b|\bdakshinanchal\b"""),
    Utility.KESCO to pattern("""\bKESCO\b|\bkanpur\s+electricity\b""")
)
private val ESTIMATED = pattern("""\b(?:estimated|average|avg|provisional|assessed)\s+(?:bill|billing|reading|units?)\b|\b(?:reading|meter|bill)\s+(?:status|type|basis|remark)\s*[:-]?\s*(?:estimated|average|avg|provisional|assessed|locked|faulty|RNA|RNT|IDF|ADF)\b""")
private val ACTUAL = pattern("""\b(?:reading|meter|bill)\s+(?:status|type|basis|remark)\s*[:-]?\s*(?:actual|normal|ok)\b""")

private val NUMBER = Regex("""(?:₹|Rs\.?)?([+-]?(?:\d+|\d{1,3}(?:,\d{2,3})*,\d{3})(?:\.\d{1,4})?)(?:/-)?""", RegexOption.IGNORE_CASE)
private val MONEY = setOf(BillField.FIXED, BillField.ENERGY, BillField.WHEELING, BillField.FUEL, BillField.TAXES,
    BillField.ARREARS, BillField.ROUNDING, BillField.PAYABLE)
private val DATES = setOf(BillField.FROM, BillField.TO)

private class Label(val field: BillField?, val first: Int, val last: Int, val box: Box)

fun readBillPage(page: PageText): BillPage {
    val found = mutableMapOf<BillField, MutableSet<String>>()
    val rows = page.rows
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
    val values = found.filterValues { it.size == 1 }.mapValues { it.value.single() }
    val lines = rows.map { row -> row.joinToString(" ") { it.text } }
    val estimated = lines.any(ESTIMATED::containsMatchIn)
    return BillPage(
        values,
        UTILITIES.filterValues { name -> lines.any(name::containsMatchIn) }.keys.singleOrNull(),
        if (estimated) false else if (lines.any(ACTUAL::containsMatchIn)) true else null
    )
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
    val numbers = words.mapNotNull { NUMBER.matchEntire(it.text.trim(':', '='))?.groupValues?.get(1)?.replace(",", "") }
    val number = numbers.singleOrNull() ?: if (field in MONEY) amount(numbers) else null
    return number?.takeIf { field == BillField.ROUNDING || field == BillField.FUEL || !it.startsWith("-") }?.removePrefix("+")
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
