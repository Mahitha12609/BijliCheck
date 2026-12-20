package bijlicheck.vision.pulse

import kotlin.math.abs
import kotlin.math.max

/** Redness (128 is none) of a [columns] by [rows] grid of cells, row by row, for every video frame. */
class Redness(val columns: Int, val rows: Int, val frames: List<ByteArray>)

private const val LEAST_RISE = 12
private const val REACH = 2 // Cells the picture may move between the frames compared.

/** Long enough after a blink for it to be over, and soon enough that the phone has not moved far. */
private const val NEAR_US = 120_000L
private const val FAR_US = 350_000L

/** Cells the light may be from one blink to the next, next to the width of the picture. */
private const val WANDER = 0.35

private class Flash(val time: Long, val cell: Int)

/**
 * Finds a red light that blinks while the phone is moving. In a blink a spot is redder than everything near it was
 * just before and is just after. A red seal or wire that only moves was there in those frames too, a few cells away.
 * Null if there is no such blink.
 */
internal fun countRed(red: Redness, times: LongArray, frameUs: Double): PulseCount? {
    val rise = IntArray(times.size)
    val place = IntArray(times.size)
    for (index in times.indices) {
        val before = others(times, index, -1)
        val after = others(times, index, 1)
        if (before.isEmpty() || after.isEmpty()) continue
        val frame = red.frames[index]
        val (early, late) = red.frames[before[0]] to red.frames[after[0]]
        for (cell in frame.indices) {
            val here = frame[cell].toInt() and 255
            val least = max(LEAST_RISE, rise[index] + 1)
            // Most cells fail this, which saves looking around them.
            if (here - (early[cell].toInt() and 255) < least || here - (late[cell].toInt() and 255) < least) continue
            val usual = max(before.maxOf { near(red, it, cell) }, after.maxOf { near(red, it, cell) })
            if (here - usual >= least) {
                rise[index] = here - usual
                place[index] = cell
            }
        }
    }
    val most = rise.max()
    if (most < LEAST_RISE) return null
    val usual = rise.filter { it > most / 2 }.sorted().let { it[it.size / 2] }
    // A blink split over two frames is paler in both.
    val on = max(LEAST_RISE.toDouble(), 0.35 * usual)
    val flashes = mutableListOf<Flash>()
    var lastLit = Long.MIN_VALUE / 2
    for (index in times.indices) {
        if (rise[index] < on) continue
        if (times[index] - lastLit > NEAR_US) flashes += Flash(times[index], place[index])
        lastLit = times[index]
    }
    val wander = red.columns * WANDER
    val together = flashes.zipWithNext().all { (a, b) ->
        abs(a.cell / red.columns - b.cell / red.columns) <= wander && abs(a.cell % red.columns - b.cell % red.columns) <= wander
    }
    val starts = flashes.map { it.time }
    val pulses = estimatePulses(starts)
    return PulseCount(
        pulses, if (together && isSteady(starts, times, frameUs)) Timing.STEADY else Timing.UNSURE,
        (times.last() - times.first()) / 1e6,
        if (pulses > 1) (starts.last() - starts.first()) / 1e6 / (pulses - 1) else null
    )
}

/** A few frames to compare [index] with, before or after it. */
private fun others(times: LongArray, index: Int, step: Int): List<Int> {
    val found = mutableListOf<Int>()
    var at = index + step
    while (at in times.indices && abs(times[at] - times[index]) <= FAR_US) {
        if (abs(times[at] - times[index]) >= NEAR_US) found += at
        at += step
    }
    return if (found.size <= 3) found else listOf(found.first(), found[found.size / 2], found.last())
}

/** The reddest cell around [cell] in another frame. */
private fun near(red: Redness, frame: Int, cell: Int): Int {
    val cells = red.frames[frame]
    val (x, y) = cell % red.columns to cell / red.columns
    var most = 0
    for (row in max(0, y - REACH)..minOf(red.rows - 1, y + REACH)) {
        for (column in max(0, x - REACH)..minOf(red.columns - 1, x + REACH)) {
            most = max(most, cells[row * red.columns + column].toInt() and 255)
        }
    }
    return most
}
