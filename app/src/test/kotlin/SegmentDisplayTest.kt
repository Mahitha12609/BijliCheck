package bijlicheck.vision.meter

import bijlicheck.vision.text.Box
import bijlicheck.vision.text.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Displays are drawn by the test. They are not photos of real meters. */
class SegmentDisplayTest {
    private val lit = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
        '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg"
    )

    private class Look(
        val height: Int = 80, val slant: Double = 0.0, val glass: Int = 165, val ink: Int = 40,
        val ghost: Int? = null, val noise: Int = 0, val shade: Int = 0
    )

    private fun display(value: String, look: Look = Look()): Grey {
        val w = 1000
        val h = 420
        val pixels = IntArray(w * h) { look.glass }
        val size = look.height
        val top = 160
        val wide = (size * 0.45).toInt()
        val thick = maxOf(3, size / 10)
        val gap = maxOf(1, size / 35)
        fun bar(x0: Int, y0: Int, x1: Int, y1: Int, colour: Int) {
            for (y in y0 until y1) for (x in x0 until x1) {
                val at = x + ((size - y) * look.slant).toInt()
                if (at in 0 until w) pixels[(top + y) * w + at] = colour
            }
        }
        var x = 150
        for (character in value) {
            if (character == '.') {
                bar(x - size / 10, size - thick, x - size / 10 + thick, size, look.ink)
                x += size / 14
                continue
            }
            for (segment in 'a'..'g') {
                val colour = if (segment in lit.getValue(character)) look.ink else look.ghost ?: continue
                val mid = size / 2
                when (segment) {
                    'a' -> bar(x + gap, 0, x + wide - gap, thick, colour)
                    'd' -> bar(x + gap, size - thick, x + wide - gap, size, colour)
                    'g' -> bar(x + gap, mid - thick / 2, x + wide - gap, mid + thick / 2, colour)
                    'f' -> bar(x, gap, x + thick, mid - gap, colour)
                    'b' -> bar(x + wide - thick, gap, x + wide, mid - gap, colour)
                    'e' -> bar(x, mid + gap, x + thick, size - gap, colour)
                    'c' -> bar(x + wide - thick, mid + gap, x + wide, size - gap, colour)
                }
            }
            x += wide + size / 6
        }
        val random = Random(7)
        for (i in pixels.indices) {
            val shadow = look.shade * (i % w) / w
            pixels[i] = (pixels[i] - shadow + random.nextInt(2 * look.noise + 1) - look.noise).coerceIn(0, 255)
        }
        return Grey(w, h, pixels)
    }

    private fun read(value: String, look: Look = Look()) = readSegments(display(value, look)).map { it.digits }

    @Test
    fun randomDisplaysAreReadCorrectlyOrNotAtAll() {
        val random = Random(11)
        val attempts = 120
        val correct = (1..attempts).count {
            val whole = (1..4 + random.nextInt(3)).joinToString("") { random.nextInt(10).toString() }
            val value = if (random.nextInt(4) == 0) whole else whole + "." + random.nextInt(10)
            val look = Look(
                30 + random.nextInt(90), random.nextInt(16) / 100.0, ink = 30 + random.nextInt(50),
                noise = random.nextInt(16), shade = random.nextInt(50)
            )
            val read = read(value, look)
            assertTrue("$value was read as $read", read.isEmpty() || read == listOf(value))
            read.isNotEmpty()
        }
        assertTrue("Only $correct of $attempts were read", correct >= attempts * 0.85)
        println("FUZZ $correct of $attempts")
    }

    @Test
    fun readsEveryDigitAndThePoint() {
        for (value in listOf("004827.3", "12345.6", "90817", "0071.25", "666999", "111111"))
            assertEquals(listOf(value), read(value))
    }

    @Test
    fun readsDisplaysOfDifferentSizesAndSlants() {
        for (height in listOf(36, 60, 110)) for (slant in listOf(0.0, 0.09, 0.15))
            assertEquals("$height, $slant", listOf("04827.3"), read("04827.3", Look(height, slant)))
    }

    @Test
    fun readsThroughShadowNoiseAndFaintUnusedSegments() {
        assertEquals(listOf("04827.3"), read("04827.3", Look(noise = 14)))
        assertEquals(listOf("04827.3"), read("04827.3", Look(shade = 70)))
        assertEquals(listOf("04827.3"), read("04827.3", Look(ghost = 148)))
        assertEquals(listOf("04827.3"), read("04827.3", Look(glass = 25, ink = 210)))
    }

    @Test
    fun neverInventsAReading() {
        assertTrue(read("").isEmpty())
        val poor = listOf(Look(ink = 135), Look(noise = 90), Look(ghost = 95), Look(height = 16), Look(slant = 0.4))
        for (look in poor) assertTrue(read("04827.3", look).let { it.isEmpty() || it == listOf("04827.3") })
        // A digit with one segment hidden by glare must not turn into another number.
        val glare = display("04827.3")
        val digit = 150 + 2 * (36 + 13)
        for (y in 160 until 200) for (x in digit until digit + 12) glare.pixels[y * glare.width + x] = 165
        assertTrue(readSegments(glare).none { it.digits.length == 7 && it.digits != "04827.3" && it.digits.contains("8") })
    }

    private val number = SegmentNumber("004827.3", Box(100, 100, 500, 180))
    private fun word(text: String, left: Int, top: Int) = Word(text, Box(left, top, left + 60, top + 30))

    @Test
    fun aReadingNeedsItsOwnKwhSign() {
        assertEquals("4827.3".toBigDecimal(), displayReading(listOf(listOf(word("kWh", 520, 150))), listOf(number)))
        assertNull(displayReading(listOf(listOf(word("kVAh", 520, 150))), listOf(number)))
        assertNull(displayReading(listOf(listOf(word("3200", 400, 150), word("imp/kWh", 520, 150))), listOf(number)))
        assertNull(displayReading(listOf(listOf(word("kWh", 520, 600))), listOf(number)))
        assertNull(displayReading(emptyList(), listOf(number)))
    }

    @Test
    fun printedDigitsNeedAVisiblePoint() {
        fun row(text: String) = listOf(listOf(word(text, 100, 100), word("kWh", 300, 100)))
        assertEquals("4827.35".toBigDecimal(), displayReading(row("04827.35"), emptyList()))
        for (text in listOf("048273", "I2345.6", "12.34.5")) assertNull(text, displayReading(row(text), emptyList()))
    }

    @Test
    fun checksTypedReadings() {
        assertEquals("1234.5".toBigDecimal(), parseReading(" 1234.5 "))
        for (text in listOf("", "-5", "12.", "1,234", "1234567890")) assertNull(text, parseReading(text))
    }
}
