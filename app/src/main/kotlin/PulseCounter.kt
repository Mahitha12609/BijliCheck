package bijlicheck.vision.pulse

import java.io.Serializable
import kotlin.math.abs
import kotlin.math.max

/** Brightness (0 to 255) of a [side] by [side] grid of cells, row by row, for every video frame. */
class Brightness(val side: Int, val timesUs: LongArray, val frames: List<ByteArray>, val red: Redness? = null)

enum class Timing {
    /** Evenly spaced from start to end, so a missed or extra blink is unlikely. */
    STEADY,

    /** Some blinks were found but their timing cannot vouch for the count. */
    UNSURE,

    /** The phone moved too much to tell blinks from movement. Nothing can be said about the light. */
    SHAKY,

    NONE
}

/** [secondsPerPulse] runs from the first blink to the last, so it does not depend on when recording began. */
data class PulseCount(
    val pulses: Int,
    val timing: Timing,
    val seconds: Double,
    val secondsPerPulse: Double? = null
) : Serializable

private const val CANDIDATES = 12
private const val REACH = 2 // Cells the light may wander from its usual place.
private const val MIN_RISE = 10.0
private const val LONGEST_PULSE_US = 400_000L // Display digits stay changed for longer than this.
private const val LONGEST_GAP_US = 100_000L
private const val LEVEL_US = 1_500_000L
private const val BLOCK = 4
private const val MOST_SHAKE = 4.0

private class Light(val cell: Int, val rise: Double, val starts: List<Long>, val timing: Timing)

/**
 * Counts the blinks of the meter light. The first way compares brightness in one place, so it finds a light of any
 * colour but needs a still phone. The second finds a red light while the phone moves.
 */
fun countPulses(video: Brightness): PulseCount {
    val times = video.timesUs
    if (times.size < 2) return PulseCount(0, Timing.NONE, 0.0)
    val frameUs = median(DoubleArray(times.size - 1) { (times[it + 1] - times[it]).toDouble() })
    val gaps = (1 until times.size).any { times[it] - times[it - 1] > max(LONGEST_GAP_US.toDouble(), 3 * frameUs) }
    val still = countStill(video, frameUs, gaps)
    val red = video.red?.let { countRed(it, times, frameUs) }?.let { if (gaps) it.copy(timing = Timing.UNSURE) else it }
    val differ = red != null && abs(red.pulses - still.pulses) > max(1.0, still.pulses * 0.05)
    return when {
        still.timing == Timing.STEADY -> if (red?.timing == Timing.STEADY && differ) still.copy(timing = Timing.UNSURE) else still
        red?.timing == Timing.STEADY -> red
        !isShaky(video) -> still
        // Movement looks like blinks to the first way, so its count is worth nothing here.
        else -> red ?: PulseCount(0, Timing.SHAKY, still.seconds)
    }
}

/** Compares the picture with itself a second later, in blocks, as single cells are noisy. */
internal fun shake(video: Brightness): Double {
    val blocks = video.side / BLOCK
    fun blocks(frame: ByteArray) = DoubleArray(blocks * blocks) { block ->
        var sum = 0
        for (y in 0 until BLOCK) for (x in 0 until BLOCK) {
            sum += frame[(block / blocks * BLOCK + y) * video.side + block % blocks * BLOCK + x].toInt() and 255
        }
        sum.toDouble() / (BLOCK * BLOCK)
    }
    val every = video.timesUs.indices.filter { it == 0 || video.timesUs[it] / 1_000_000 != video.timesUs[it - 1] / 1_000_000 }
    val changes = every.map { blocks(video.frames[it]) }.zipWithNext { a, b ->
        val change = DoubleArray(a.size) { b[it] - a[it] }
        // The whole picture getting brighter is the light in the room, not the phone.
        val room = median(change.copyOf())
        change.sumOf { abs(it - room) } / change.size
    }
    return median(changes.toDoubleArray())
}

private fun isShaky(video: Brightness) = shake(video) > MOST_SHAKE

private fun countStill(video: Brightness, frameUs: Double, gaps: Boolean): PulseCount {
    val times = video.timesUs
    val seconds = (times.last() - times.first()) / 1e6
    val (usual, brightest) = levels(video)
    val rise = IntArray(usual.size) { brightest[it] - usual[it] }
    val spots = mutableListOf<Int>()
    for (cell in rise.indices.sortedByDescending { rise[it] }) {
        if (rise[cell] < MIN_RISE || spots.size == CANDIDATES) break
        if (spots.all { distance(it, cell, video.side) > 2 * REACH }) spots += cell
    }

    val lights = spots.mapNotNull { follow(video, usual, it, frameUs) }
        .sortedWith(compareBy<Light> { it.timing }.thenByDescending { it.rise })
    val light = lights.firstOrNull() ?: return PulseCount(0, Timing.NONE, seconds)

    // Some meters have a second light for reactive energy. If it blinks differently, do not pick for the user.
    val rival = lights.drop(1).any {
        it.timing == Timing.STEADY && distance(it.cell, light.cell, video.side) > 4 * REACH &&
            abs(it.starts.size - light.starts.size) > max(1.0, light.starts.size * 0.05)
    }
    val starts = light.starts
    val pulses = estimatePulses(starts)
    return PulseCount(
        pulses,
        if (gaps || rival) Timing.UNSURE else light.timing,
        seconds,
        if (pulses > 1) (starts.last() - starts.first()) / 1e6 / (pulses - 1) else null
    )
}

/**
 * A real meter light is lit for roughly one video frame, so a pulse that falls entirely between two frames is never
 * seen. Detected pulses stay evenly spaced, so an interval of about twice the usual one holds one missed pulse: every
 * interval between detected pulses is counted against the median interval.
 */
internal fun estimatePulses(starts: List<Long>): Int {
    if (starts.size < 3) return starts.size
    val intervals = DoubleArray(starts.size - 1) { (starts[it + 1] - starts[it]).toDouble() }
    val usual = median(intervals)
    if (usual <= 0.0) return starts.size
    var pulses = 1
    for (gap in intervals) {
        val ratio = gap / usual
        val whole = max(1, (ratio + 0.5).toInt())
        // Only a gap that sits close to a whole number of usual intervals held missed pulses; a skewed
        // median from a genuinely changed load must not double-count.
        pulses += if (abs(ratio - whole) <= 0.2) whole else 1
    }
    return pulses
}

/** Each cell's median, and the third-brightest value it reached. */
private fun levels(video: Brightness): Pair<IntArray, IntArray> {
    val cells = video.side * video.side
    val usual = IntArray(cells)
    val brightest = IntArray(cells)
    val histogram = IntArray(256)
    for (cell in 0 until cells) {
        histogram.fill(0)
        for (frame in video.frames) histogram[frame[cell].toInt() and 255]++
        var seen = 0
        usual[cell] = histogram.indices.first { seen += histogram[it]; seen * 2 >= video.frames.size }
        seen = 0
        brightest[cell] = histogram.indices.reversed().first { seen += histogram[it]; seen >= minOf(3, video.frames.size) }
    }
    return usual to brightest
}

/** Counts short flashes around [cell], or returns null if it does not behave like a meter light. */
private fun follow(video: Brightness, usual: IntArray, cell: Int, frameUs: Double): Light? {
    val near = usual.indices.filter { distance(it, cell, video.side) <= REACH }.toIntArray()
    // Comparing with a ring around the light cancels room flicker and exposure changes.
    val around = usual.indices.filter { distance(it, cell, video.side) in REACH + 3..REACH + 4 }.toIntArray()
    val ring = DoubleArray(around.size)
    val raw = DoubleArray(video.frames.size) { index ->
        val frame = video.frames[index]
        fun change(c: Int) = (frame[c].toInt() and 255) - usual[c]
        for (i in around.indices) ring[i] = change(around[i]).toDouble()
        near.maxOf { change(it) } - median(ring)
    }
    val signal = aboveSurroundings(raw, video.timesUs)

    val noise = max(1.0, 1.4826 * median(DoubleArray(signal.size) { abs(signal[it]) }))
    val peak = signal.max()
    val height = median(signal.filter { it > peak / 2 }.toDoubleArray())
    if (height < max(MIN_RISE, 6 * noise)) return null

    // A blink split over two frames is dimmer in both, so the bar is well below full height.
    val on = max(0.35 * height, 4 * noise)
    val starts = mutableListOf<Long>()
    var tooLong = 0
    var start = -1L
    for (index in signal.indices) {
        val time = video.timesUs[index]
        if (start < 0 && signal[index] >= on) start = time
        val ended = signal[index] < 0.6 * on
        if (start >= 0 && (ended || index == signal.lastIndex)) {
            if (time - start <= LONGEST_PULSE_US) starts += start else tooLong++
            start = -1
        }
    }
    if (starts.isEmpty() || tooLong > starts.size / 5) return null
    val steady = tooLong == 0 && isSteady(starts, video.timesUs, frameUs)
    return Light(cell, height, starts, if (steady) Timing.STEADY else Timing.UNSURE)
}

internal fun isSteady(starts: List<Long>, times: LongArray, frameUs: Double): Boolean {
    if (starts.size < 4) return false
    val spaces = DoubleArray(starts.size - 1) { (starts[it + 1] - starts[it]).toDouble() }
    val usual = median(spaces)
    return usual >= 5 * frameUs && // Any faster and blinks could run together.
        spaces.all { abs(it - usual) <= 0.25 * usual } &&
        starts.first() - times.first() <= 1.5 * usual &&
        times.last() - starts.last() <= 1.5 * usual
}

/**
 * How far each value stands above both the level before it and the level after it. A blink does,
 * while a display changing its digits, or slow drift in position or exposure, does not.
 */
private fun aboveSurroundings(raw: DoubleArray, times: LongArray): DoubleArray {
    var from = 0
    var to = 0
    return DoubleArray(raw.size) { index ->
        while (times[from] < times[index] - LEVEL_US) from++
        while (to < raw.size && times[to] <= times[index] + LEVEL_US) to++
        val before = if (index > from) median(raw.copyOfRange(from, index)) else null
        val after = if (to > index + 1) median(raw.copyOfRange(index + 1, to)) else null
        raw[index] - maxOf(before ?: after ?: raw[index], after ?: before ?: raw[index])
    }
}

private fun distance(a: Int, b: Int, side: Int) = max(abs(a / side - b / side), abs(a % side - b % side))

private fun median(values: DoubleArray): Double {
    if (values.isEmpty()) return 0.0
    values.sort()
    return values[values.size / 2]
}
