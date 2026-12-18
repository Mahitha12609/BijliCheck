package bijlicheck.billing.xray

import bijlicheck.billing.tariff.Charge
import java.math.BigDecimal

/** Suggestions only. The caller must review the fields and map them to a Bill. */
data class Suggestions(
    val sourceId: String,
    val values: Map<String, BigDecimal>,
    val original: Map<String, String>,
    val ambiguous: Set<String>
)

/** Parse labelled lines from local OCR, selectable PDF text or pasted messages.
 * Unknown labels are ignored. Never infer a complete charge breakdown from extracted text.
 */
object BillText {
    private val labels = mapOf(
        "previous reading" to "opening", "पिछली रीडिंग" to "opening",
        "current reading" to "closing", "present reading" to "closing", "वर्तमान रीडिंग" to "closing",
        "units consumed" to "kWh", "billed units" to "kWh", "खपत यूनिट" to "kWh",
        "mf" to "multiplier", "multiplying factor" to "multiplier",
        "energy charges" to Charge.ENERGY.name, "ऊर्जा शुल्क" to Charge.ENERGY.name,
        "fixed charges" to Charge.FIXED.name, "स्थिर शुल्क" to Charge.FIXED.name,
        "wheeling charges" to Charge.WHEELING.name,
        "arrears" to Charge.ARREARS.name, "बकाया" to Charge.ARREARS.name,
        "electricity duty" to "electricityDuty", "fuel adjustment" to Charge.FUEL.name,
        "amount payable" to "payable", "total payable" to "payable", "देय राशि" to "payable"
    )
    private val numeric = Regex(
        """(?i)(?:₹|rs\.?|inr)?\s*([+-]?(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d+)?)(?:\s*(kWh|units?))?"""
    )

    fun extract(sourceId: String, text: String): Suggestions {
        require(sourceId.isNotBlank())
        val values = mutableMapOf<String, BigDecimal>()
        val original = mutableMapOf<String, String>()
        val ambiguous = mutableSetOf<String>()
        for (part in text.split('\n', ';', '|')) {
            val entry = part.split(':', '=', limit = 2)
            if (entry.size != 2) continue
            val field = labels[entry.first().trim().lowercase()] ?: continue
            val raw = entry.last().trim()
            if (field in original) {
                original[field] = original.getValue(field) + "\n" + raw
                ambiguous.add(field)
                values.remove(field)
                continue
            }
            original[field] = raw
            val normalized = raw.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")
            val match = numeric.matchEntire(normalized)
            val energyField = field in setOf("opening", "closing", "kWh")
            val incompatible = (match?.groups?.get(2) != null && !energyField) ||
                ((energyField || field == "multiplier") && normalized.firstOrNull()?.isDigit() != true)
            val value = match?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull()
            if (value == null || incompatible) ambiguous.add(field) else values[field] = value
        }
        return Suggestions(sourceId, values, original, ambiguous)
    }
}
