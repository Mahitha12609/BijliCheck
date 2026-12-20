package bijlicheck.billing.prepaid

import java.math.BigDecimal
import java.time.LocalDate

/** Candidate values only. Confirm the source, meter account, time and reference before posting. */
data class Suggestion(val kind: Kind, val amount: BigDecimal, val reference: String?,
                      val closingBalance: BigDecimal?)

/** Freeform scan of a pasted SMS. Anything not clearly labelled stays null and is
 * confirmed by the user on screen. Never treated as a confirmed event on its own. */
data class SmsScan(
    val kind: Kind?, val amount: BigDecimal?, val occurred: LocalDate?,
    val balance: BigDecimal?, val units: BigDecimal?, val reference: String?
) {
    val empty get() = kind == null && occurred == null && balance == null && units == null
}

object PrepaidText {
    private val money = Regex(
        """(?i)(?:₹|INR|Rs\.?)?\s*(-?(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,2})?)"""
    )
    private fun amount(value: String): BigDecimal? {
        val digits = value.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")
        return money.matchEntire(digits)?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull()
    }

    /** Supported messages contain one labelled transaction and optional balance and reference.
     * Return null for mixed messages or unknown fields so they can be entered manually.
     */
    fun suggest(text: String): Suggestion? {
        var transaction: Pair<Kind, BigDecimal>? = null
        var balance: BigDecimal? = null
        var reference: String? = null
        for (line in text.split(';', '\n', '|').filter { it.isNotBlank() }) {
            val fields = line.split(':', '=', limit = 2)
            if (fields.size != 2) return null
            val value = fields[1].trim()
            val kind = when (fields[0].trim().lowercase()) {
                "recharge credited", "recharge successful", "रिचार्ज जमा" -> Kind.RECHARGE
                "amount deducted", "deduction", "कटौती" -> Kind.DEDUCTION
                "payment successful", "भुगतान सफल" -> Kind.PAYMENT
                "balance", "closing balance", "शेष राशि" -> {
                    if (balance != null) return null
                    balance = amount(value) ?: return null
                    continue
                }
                "ref", "transaction id", "संदर्भ" -> {
                    if (reference != null || !value.matches(Regex("""[a-zA-Z0-9_/-]+"""))) return null
                    reference = value
                    continue
                }
                else -> return null
            }
            if (transaction != null) return null
            val paid = amount(value) ?: return null
            if (paid.signum() <= 0) return null
            transaction = kind to paid
        }
        val (kind, paid) = transaction ?: return null
        if (kind == Kind.PAYMENT && balance != null) return null
        return Suggestion(kind, paid, reference, balance)
    }

    private val datePattern = Regex(
        """(?i)\b(\d{1,2})[/-](\d{1,2}|[a-z]{3,9})[/-](\d{2,4})\b"""
    )
    private val recharged = Regex(
        """(?i)(recharge|top[- ]?up|जमा|रिचार्ज)[^.\n]{0,60}?([₹]?[ ]?)(\d[\d,]*(?:\.\d{1,2})?)"""
    )
    private val chargeable = Regex(
        """(?i)(deduct|debited|deduction|कटौती)[^.\n]{0,40}?([₹ ]?)(\d[\d,]*(?:\.\d{1,2})?)"""
    )
    private val balanced = Regex(
        """(?i)balance[^.\n]{0,30}?([-₹ ]?)([\d,]+(?:\.\d{1,2})?)"""
    )
    private val united = Regex(
        """(?i)(\d[\d,]*(?:\.\d+)?)[ ]?(?:unit|kwh|यूनिट)s?\b|(?:unit|kwh|यूनिट)s?\b[^.।\n]{0,20}?(\d[\d,]*(?:\.\d+)?)"""
    )
    private val referred = Regex(
        """(?i)\b(ref|txn|transaction|reference|id)[ ]?[:#-]?[ ]?([a-z0-9][a-z0-9_/ -]{3,23})"""
    )

    private fun decimal(text: String): BigDecimal? = text.replace(",", "").trim().toBigDecimalOrNull()

    private fun dateOf(text: String): LocalDate? {
        val m = datePattern.find(text) ?: return null
        fun monthOf(part: String): Int? = part.toIntOrNull()?.takeIf { it in 1..12 }
            ?: listOf("jan", "feb", "mar", "apr", "may", "jun",
                "jul", "aug", "sep", "oct", "nov", "dec").indexOfFirst {
                it.startsWith(part.lowercase().take(3))
            }.takeIf { it >= 0 }?.plus(1)
        val (first, second, yearPart) = m.destructured
        val day = first.toIntOrNull()?.takeIf { it in 1..31 }
        val month = monthOf(second)
        val year = yearPart.toInt().let { if (it < 100) it + 2000 else it }
        return if (day != null && month != null) runCatching {
            LocalDate.of(year, month, day)
        }.getOrNull() else null
    }

    private fun labelled(text: String, pattern: Regex): Pair<BigDecimal, Int>? {
        val m = pattern.find(text) ?: return null
        decimal(m.groupValues.last())?.let { return it to m.range.first }
        return null
    }

    /** Tolerant freeform scan: one event amount (labelled recharge/deduction/payment),
     * one dated balance and up to one units figure, each only where clearly worded.
     * Returns null when nothing recognizable is present, so manual entry takes over. */
    fun scan(text: String): SmsScan? {
        if (text.isBlank()) return null
        val charge = labelled(text, recharged)?.let { (value, at) -> Triple(Kind.RECHARGE, value, at) }
            ?: labelled(text, chargeable)?.let { (value, at) -> Triple(Kind.DEDUCTION, value, at) }
        val payment = Regex("""(?i)\bpay(?:ment)?[^.\n]{0,60}?(successful|done|received|सफल)\b""")
            .let { if (it.containsMatchIn(text)) true else false }
        val kind = when {
            charge != null -> charge.first
            payment -> Kind.PAYMENT
            else -> null
        }
        val amount = charge?.second
        val balance = balanced.find(text)?.groupValues?.let { g ->
            val sign = if (g[1].contains('-')) -1 else 1
            decimal(g[2])?.multiply(sign.toBigDecimal())
        }
        val unitsAndAt = united.find(text)?.let { m ->
            val group = m.groupValues[1].ifBlank { m.groupValues[2] }
            decimal(group) to m.range.first
        }
        val ref = referred.find(text)?.groupValues?.get(2)?.trim()?.takeUnless { it.isBlank() }
        val date = dateOf(text)
        val result = SmsScan(kind, amount, date, balance, unitsAndAt?.first, ref)
        return result.takeUnless { it.empty } ?: null
    }
}
