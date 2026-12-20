package bijlicheck.vision.pulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Made-up hand-held films. The sizes and movement follow a real one, in which a dark meter light blinked seven times
 * in a minute while the phone moved by a sixth of the picture.
 */
class RedFlashesTest {
    private val side = 72
    private val columns = 38
    private val rows = 68

    private fun film(starts: List<Double>, red: Boolean = true, move: Double = 7.0, fps: Double = 30.0): Brightness {
        val random = Random(5)
        val times = List((60 * fps).toInt()) { it / fps }
        fun shiftX(t: Double) = move * sin(2 * PI * t / 11) + move / 6 * sin(2 * PI * t / 1.3)
        fun shiftY(t: Double) = move * sin(2 * PI * t / 17) + move / 6 * sin(2 * PI * t / 1.7)
        fun grain(amount: Double) = random.nextGaussian() * amount
        val bright = times.map { t ->
            ByteArray(side * side) { cell ->
                // A pale label with dark print, a dark window and a shiny cover.
                val x = cell % side - 2 * shiftX(t)
                val y = cell / side - 2 * shiftY(t)
                val value = 170 + 30 * sin(x / 3) * sin(y / 2) - (if (hypot(x - 50, y - 30) < 7) 110 else 0)
                (value + grain(2.0)).toInt().coerceIn(0, 255).toByte()
            }
        }
        val redness = times.map { t ->
            val lit = red && starts.any { t >= it && t < it + 0.04 }
            ByteArray(columns * rows) { cell ->
                val x = cell % columns - shiftX(t)
                val y = cell / columns - shiftY(t)
                var value = 130.0
                if (x in 2.0..7.0 && y in 45.0..52.0) value = 185.0 // An orange seal, which never blinks.
                if (lit && hypot(x - 19, y - 24) < 1.2) value += 70
                (value + grain(1.0)).toInt().coerceIn(0, 255).toByte()
            }
        }
        return Brightness(side, LongArray(times.size) { (times[it] * 1e6).toLong() }, bright, Redness(columns, rows, redness))
    }

    private fun every(space: Double, from: Double = 0.5) = generateSequence(from) { it + space }.takeWhile { it < 59.7 }.toList()

    @Test
    fun countsWhileThePhoneMoves() {
        for (space in listOf(8.13, 2.25, 1.125, 0.5625)) {
            val count = countPulses(film(every(space)))
            assertEquals("every $space s: $count", every(space).size, count.pulses)
            assertEquals("every $space s: $count", Timing.STEADY, count.timing)
            assertEquals(space, count.secondsPerPulse!!, space * 0.01)
        }
    }

    @Test
    fun recoversAHiddenBlinkAndDoesNotVouchForIt() {
        // One blink fell between frames: the 2× gap counts as two pulses, but the timing cannot be vouched for.
        val count = countPulses(film(every(2.25) - every(2.25)[10]))
        assertEquals(Timing.UNSURE, count.timing)
        assertEquals(every(2.25).size, count.pulses)
    }

    /** Movement must never be mistaken for a meter that counts with the power off. */
    @Test
    fun movementIsNotABlink() {
        val moving = film(emptyList())
        assertTrue("${shake(moving)}", shake(moving) > 4)
        assertEquals(PulseCount(0, Timing.SHAKY, 59.966666), countPulses(moving))
        assertEquals("a green light", Timing.SHAKY, countPulses(film(every(1.125), red = false)).timing)
        val still = film(emptyList(), move = 0.0)
        assertTrue("${shake(still)}", shake(still) < 2)
        assertEquals(Timing.NONE, countPulses(still).timing)
    }
}
