package bijlicheck.billing.prepaid

import java.math.BigDecimal

/** Candidate values only. Confirm the source, meter account, time and reference before posting. */
data class Suggestion(val kind: Kind, val amount: BigDecimal, val reference: String?,
                      val closingBalance: BigDecimal?)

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
}
