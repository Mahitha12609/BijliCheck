package bijlicheck.vision.bill

import bijlicheck.vision.bill.BillField.*

private fun receipt(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
private val usageRow = receipt("""^\s*(present|previous|pres|prev)\b[. :]*(?:rdg\.?\s*)?(\d{1,2}[-/.](?:\d{1,2}|[a-z]{3})[-/.](?:\d{4}|\d{2}))\s+(.+)$""")
private val meterLine = receipt("""\b(?:meter|mtr)\.?\s*(?:no|number)\s*[:.#-]*\s*([a-z]{0,4}\d{5,12}[a-z]?)(?=\s|\(|/|$)""")
private val category = receipt("""\bcat(?:egory)?[. :\-]*(?:LT[ -]*)?([0-9I]+)\s*[- ]?([A-Z])\s*[- ]*(domestic)\b""")
private val moneyLines = mapOf(
    ENERGY to """energy\s+ch(?:arges?|gs?\.?)""",
    FIXED to """fixed\s+ch(?:arges?|gs?\.?)""",
    CUSTOMER to """cust(?:omer)?\.?\s+ch(?:arges?|gs?\.?)""",
    TAXES to """(?:electricity\s+duty|elec\.?\s+duty|ED)""",
    PP_TRUE_UP to """P\.?\s*P\.?\s*true[\s-]*up(?:\s+ch(?:arges?|gs?\.?))?""",
    ROUNDING to """loss\s*/\s*gain""",
    FUEL to """FSA\s*/\s*FCA(?:\s+charges?)?""",
    CREDITS to """(?:govt\.?\s+)?subsidy""",
    OTHER to """(?:adjustment|other charges?|interest on ED|surcharge|ACD due)"""
).mapValues { receipt("""^${it.value}\s*[:=]?\s*(.*)$""") }

private val finalDue = receipt("""^(?:total\s+(?:amount\s+)?due|(?:net|total)\s+payable)\s*[:=]?\s*(.*)$""")
private val subtotal = receipt("""^bill\s+amount\s*[:=]?\s*(.*)$""")
private val arrear = receipt("""^arrears(?:\s+(?:as on|after)\s+\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4})?\s*[:=]?\s*(.*)$""")
private val load = receipt("""\b(?:contracted|contract|sanctioned)\s+load\s*[:=]?\s*(\d+(?:\.\d+)?)\s*kW\b""")
private val recordedMd = receipt("""\brecorded\s+MD\s*[:=]?\s*(\d+(?:[Oo0.]\d{1,2})?)\s*KW\b""")
private val mf = receipt("""\bM\.?\s*F\.?\s*[:=]?\s*(\d+(?:\.\d+)?)\b""")
private val units = receipt("""^(?:billed\s+)?units\s*[:=]?\s*(\d+(?:\.\d+)?)(?=\s|$)""")
private val statusHeader = receipt("""date\s+(?:sts|status)\.?\s+(?:rdg|reading)""")

internal fun looksLikeTelangana(lines: List<String>) =
    lines.any { moneyLines.getValue(PP_TRUE_UP).containsMatchIn(it) } &&
        lines.any { usageRow.matches(it) } && lines.any { category.containsMatchIn(it) }

// Never use the historical FY units beneath a true-up line as this cycle's consumption.
internal fun readTelangana(lines: List<String>, values: MutableMap<BillField, String>, uncertain: MutableSet<BillField>) {
    val fields = mutableMapOf<BillField, MutableSet<String>>()
    val due = mutableListOf<String?>()
    val amounts = mutableListOf<String?>()
    val sums = mutableMapOf<BillField, MutableList<String?>>()
    val duePeriods = mutableListOf<String>()
    val status = lines.any { statusHeader.containsMatchIn(it) }
    fun put(field: BillField, value: String?) {
        if (value == null) uncertain += field
        else fields.getOrPut(field) { mutableSetOf() }.add(value)
    }
    fun money(raw: String): String? {
        val token = raw.replace(Regex("""(?i)^(?:rs\.?|₹)\s*"""), "")
            .replace(Regex("""^([+-])\s+"""), "$1")
            .replace(Regex("""\s*\.\s*"""), ".")
        val signed = if (token.startsWith('(') && token.endsWith(')')) "-" + token.drop(1).dropLast(1) else token
        return signed.removePrefix("+").takeIf { parseNumber(it) != null &&
            Regex("""-?(?:\d+|\d{1,3}(?:,\d{2,3})*,\d{3})(?:\.\d{1,2})?""").matches(it) }
    }
    var pendingTrueUpAmount: String? = null
    for (raw in lines) {
        val line = raw.trim().replace('−', '-').replace('–', '-')
            .replace(Regex("""\s*([/.])\s*"""), "$1")
        // Capture FY-xxxx-xx Units N @PP from the line right after the PP TRUEUP line.
        if (pendingTrueUpAmount != null) {
            val fyMatch = Regex("""FY-\d{4}-\d{2,4}\s+Units\s+(\d+)\s+@(\d+)P""", RegexOption.IGNORE_CASE).find(line)
            if (fyMatch != null) {
                put(TRUEUP_FY, "${pendingTrueUpAmount} ${fyMatch.value}")
            }
            pendingTrueUpAmount = null
        }
        meterLine.find(line)?.let { put(METER, it.groupValues[1].uppercase()) }
        if (receipt("""^(?:meter|mtr)\.?\s*(?:no|number)""").containsMatchIn(line) &&
            meterLine.find(line) == null) uncertain.add(METER)
        category.find(line)?.let {
            val (digits, suffix, _) = it.destructured
            put(CATEGORY, digits.uppercase().replace('I', '1') + suffix.uppercase() + " Domestic")
        }
        load.find(line)?.let { put(LOAD, it.groupValues[1]) }
        recordedMd.find(line)?.let { put(RECORDED_MD, it.groupValues[1].replace('O', '0').replace('o', '0')) }
        mf.find(line)?.let { put(MULTIPLIER, it.groupValues[1]) }
        units.find(line)?.let { put(UNITS, it.groupValues[1]) }
        usageRow.matchEntire(line)?.let {
            val (label, date, tail) = it.destructured
            val present = label.startsWith("pres", true)
            put(if (present) TO else FROM, parseDate(date)?.let(::showDate))
            val parts = tail.trim().split(Regex("""\s+"""))
            val reading = when {
                parts.size == 2 && parts.first().length <= 3 -> parts.last()
                parts.size == 1 && (!status || parts.first().length > 2) -> parts.first()
                else -> null
            }
            put(if (present) CLOSING else OPENING, reading?.takeIf { parseNumber(it) != null })
        }
        finalDue.matchEntire(line)?.let { due += money(it.groupValues[1]) }
        subtotal.matchEntire(line)?.let { amounts += money(it.groupValues[1]) }
        arrear.matchEntire(line)?.let {
            val rawAmount = it.groupValues[1]
            if (rawAmount.isNotBlank()) {
                val period = line.removeSuffix(rawAmount).lowercase()
                duePeriods += when {
                    "as on" in period -> "before"
                    "after" in period -> "after"
                    else -> "total"
                }
                sums.getOrPut(ARREARS) { mutableListOf() } += money(rawAmount)
            }
        }
        for ((field, regex) in moneyLines) {
            val match = regex.matchEntire(line) ?: continue
            val number = money(match.groupValues[1])
            if (field == PP_TRUE_UP && number != null) {
                pendingTrueUpAmount = number
            }
            if (field == OTHER) sums.getOrPut(field) { mutableListOf() } += number
            else put(field, number)
        }
    }
    // Dated components are intentionally different. Never add a combined total to either component.
    if (duePeriods.size == 2 && duePeriods.toSet() == setOf("before", "after")) {
        uncertain.remove(ARREARS)
    } else if (duePeriods.size > 1 || duePeriods.singleOrNull() in setOf("before", "after")) {
        uncertain.add(ARREARS)
    }
    for ((field, parts) in sums) {
        put(field, if (null in parts) null else parts.filterNotNull().sumOf { requireNotNull(parseNumber(it)) }.toPlainString())
    }
    val totals = due.ifEmpty { amounts }
    if (totals.isNotEmpty()) put(PAYABLE, totals.distinct().singleOrNull())
    for ((field, candidates) in fields) {
        val value = candidates.singleOrNull()
        if (value != null && field !in uncertain) values[field] = value else uncertain += field
    }
    uncertain.forEach(values::remove)
}
