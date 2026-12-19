package bijlicheck.vision.truth

import java.io.Serializable
import kotlin.math.roundToInt

/** What an appliance label says. Null means not found, or more than one answer. */
data class ApplianceLabel(val watts: IntRange? = null, val volts: IntRange? = null) : Serializable {
    // IntRange cannot be saved with the screen, so the ends are written out.
    private fun writeReplace(): Any = Saved(watts?.first, watts?.last, volts?.first, volts?.last)

    private class Saved(val w0: Int?, val w1: Int?, val v0: Int?, val v1: Int?) : Serializable {
        private fun readResolve(): Any = ApplianceLabel(range(w0, w1), range(v0, v1))
        private fun range(from: Int?, to: Int?) = if (from != null && to != null) from..to else null
    }
}

private const val NUMBER = """(\d{1,2},\d{3}|\d{1,5}(?:\.\d{1,3})?)"""
private const val DASH = """\s*(?:-|–|—|~|to)\s*"""

// Text recognition sometimes reads a W as VV. The lookahead keeps out Wh, kWh and VA.
private val POWER = Regex("""(?<![\d.,])(?:$NUMBER\s*(?:k?w)?$DASH)?$NUMBER\s*(k)?\s?(?:watts?|w|vv)(?![a-z])""", RegexOption.IGNORE_CASE)
private val VOLTS = Regex("""(?<![\d.,])(?:(\d{3})\s*v?$DASH)?(\d{3})\s*(?:volts?|v)(?![a-z])""", RegexOption.IGNORE_CASE)

/** Small appliances drown in whatever else is on, and few homes have anything bigger on one plug or switch. */
private val TESTABLE = 500..6000
private val HOME_VOLTS = 200..260
private val SUPPLY = 150..280

fun readApplianceLabel(text: String): ApplianceLabel = ApplianceLabel(
    POWER.findAll(text).mapNotNull { found ->
        val (from, to, kilo) = found.destructured
        fun watts(number: String) = (number.replace(",", "").toDouble() * if (kilo.isEmpty()) 1 else 1000).roundToInt()
        range(if (from.isEmpty()) null else watts(from), watts(to), TESTABLE)
    }.distinct().singleOrNull(),
    VOLTS.findAll(text).mapNotNull { found ->
        val (from, to) = found.destructured
        range(from.toIntOrNull(), to.toInt(), HOME_VOLTS)
    }.distinct().singleOrNull()
)

private fun range(from: Int?, to: Int, allowed: IntRange): IntRange? =
    ((from ?: to)..to).takeIf { !it.isEmpty() && it.first in allowed && it.last in allowed }

private val TYPED = Regex("""(\d{2,5})(?:\s*[-–]\s*(\d{2,5}))?""")

private fun parseRange(text: String, allowed: IntRange): IntRange? {
    val (from, to) = TYPED.matchEntire(text.trim())?.destructured ?: return null
    return range(from.toInt(), (to.ifEmpty { from }).toInt(), allowed)
}

/** Takes 1000 or 1850-2200. */
fun parsePower(text: String) = parseRange(text, TESTABLE)

fun parseVolts(text: String) = parseRange(text, HOME_VOLTS)

/** The voltage shown on the meter while the appliance runs. */
fun parseSupply(text: String): Double? = text.trim().toDoubleOrNull()?.takeIf { it in SUPPLY.first.toDouble()..SUPPLY.last.toDouble() }

fun showRange(range: IntRange) = if (range.first == range.last) "${range.first}" else "${range.first}-${range.last}"
