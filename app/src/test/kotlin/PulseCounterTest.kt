package bijlicheck.vision.pulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Simulated recordings with a known number of blinks. These do not replace tests on real meters. */
class PulseCounterTest {
    private val side = 36

    private inner class Scene(
        val starts: List<Double>,
        val fps: Double = 60.0,
        val seconds: Double = 60.0,
        val pulse: Double = 0.04,
        val height: Double = 120.0,
        val noise: Double = 2.0,
        val drift: Double = 0.0,
        val flicker: Double = 0.0,
        val scrollEvery: Double? = null,
        val second: List<Double> = emptyList(),
        val drop: (Double) -> Boolean = { false }
    ) {
        private val random = Random(7)
        private val grain = DoubleArray(65_536) { random.nextGaussian() * noise }
        private var next = 0

        private fun lit(starts: List<Double>, t: Double): Double {
            val exposure = 0.6 / fps
            return starts.sumOf { max(0.0, min(it + pulse, t + exposure) - max(it, t)) } / exposure
        }

        fun film(): Brightness {
            val times = (0 until (fps * seconds).toInt()).map { it / fps }.filterNot(drop)
            return Brightness(side, LongArray(times.size) { (times[it] * 1e6).toLong() }, times.map(::frame))
        }

        private fun frame(t: Double): ByteArray {
            val x = 18 + drift * sin(2 * PI * t / 23)
            val y = 17 + drift * sin(2 * PI * t / 17)
            val main = lit(starts, t)
            val other = lit(second, t)
            val room = flicker * sin(2 * PI * 0.7 * t)
            fun spot(dx: Double, dy: Double) = (dx * dx + dy * dy).let { if (it < 16) exp(-it / 1.5) else 0.0 }
            next = random.nextInt(grain.size)
            return ByteArray(side * side) { cell ->
                val row = cell / side
                val column = cell % side
                var value = 60.0 + row + room
                if (row < 8) value += 70 // Backlit display at the top.
                if (scrollEvery != null && row in 2..5 && column in 10..14 && (t / scrollEvery).toInt() % 2 == 1) value += 90
                if (main > 0) value += height * main * spot(column - x, row - y)
                if (other > 0) value += height * other * spot(column - 30.0, row - y)
                (value + grain[next++ and 65_535]).toInt().coerceIn(0, 255).toByte()
            }
        }
    }

    private fun every(space: Double, from: Double = 0.31, until: Double = 60.0) =
        generateSequence(from) { it + space }.takeWhile { it < until - 0.1 }.toList()

    private fun check(name: String, scene: Scene, timing: Timing = Timing.STEADY, pulses: Int = scene.starts.size) {
        val count = countPulses(scene.film())
        assertEquals("$name: $count", pulses, count.pulses)
        assertEquals("$name: $count", timing, count.timing)
    }

    @Test
    fun countsAcrossHouseholdLoads() {
        // 3200 imp/kWh at 500 W, 1 kW, 2 kW and 5 kW.
        for (space in listOf(2.25, 1.125, 0.5625, 0.225)) check("every $space s", Scene(every(space)))
    }

    @Test
    fun countsShortBlinksAtThirtyFrames() = check("30 fps", Scene(every(1.125), fps = 30.0, pulse = 0.03))

    @Test
    fun measuresTheSpacingPrecisely() {
        val count = countPulses(Scene(every(1.125)).film())
        assertEquals(1.125, count.secondsPerPulse!!, 1.125 * 0.002)
        assertEquals(60.0, count.seconds, 0.1)
    }

    @Test
    fun copesWithPoorRecordings() {
        check("dim", Scene(every(1.125), height = 35.0))
        check("noisy", Scene(every(1.125), noise = 6.0))
        check("flicker", Scene(every(1.125), flicker = 12.0))
        check("drifting", Scene(every(1.125), drift = 1.5))
        check("scrolling display", Scene(every(1.125), scrollEvery = 6.0))
    }

    @Test
    fun doesNotVouchForUnevenBlinks() {
        check("one hidden", Scene(every(1.125) - every(1.125)[20]), Timing.UNSURE, every(1.125).size)
        check("load switched off", Scene(every(1.125, until = 35.0)), Timing.UNSURE)
        check("load changed", Scene(every(1.125, until = 30.0) + every(0.5, from = 30.4)), Timing.UNSURE)
        check("too few", Scene(listOf(10.0, 30.0, 50.0)), Timing.UNSURE)
        check("single", Scene(listOf(20.0)), Timing.UNSURE)
    }

    @Test
    fun doesNotVouchForMissingVideo() {
        val scene = Scene(every(1.125), drop = { it in 20.0..20.3 })
        assertEquals(Timing.UNSURE, countPulses(scene.film()).timing)
    }

    @Test
    fun countsMissedPulsesByTheUsualInterval() {
        val full = every(1.125)
        // A pulse that falls between frames leaves a gap of about twice the usual interval; two together, three
        // times. The median interval puts the missed pulses back, while the timing stays unsure.
        check("one missed", Scene(full - full[20]), Timing.UNSURE, full.size)
        check("two missed", Scene(full - full[20] - full[21]), Timing.UNSURE, full.size)
    }

    @Test
    fun doesNotChooseBetweenTwoDifferentLights() {
        assertEquals(Timing.UNSURE, countPulses(Scene(every(1.125), second = every(3.0)).film()).timing)
    }

    @Test
    fun blinksTooFastForTheVideoAreNotVouchedFor() {
        assertNotEquals(Timing.STEADY, countPulses(Scene(every(0.1), fps = 30.0).film()).timing)
    }

    @Test
    fun findsNothingWhenNothingBlinks() {
        for (scene in listOf(
            Scene(emptyList()), Scene(emptyList(), noise = 6.0), Scene(emptyList(), flicker = 12.0),
            Scene(emptyList(), scrollEvery = 6.0)
        )) {
            val count = countPulses(scene.film())
            assertEquals(PulseCount(0, Timing.NONE, count.seconds), count)
        }
        assertEquals(0, countPulses(Brightness(side, LongArray(0), emptyList())).pulses)
    }
}
