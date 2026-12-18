package bijlicheck.vision.meter

import bijlicheck.vision.text.Box
import kotlin.math.abs

/** Brightness 0..255, row by row. */
class Grey(val width: Int, val height: Int, val pixels: IntArray)

data class SegmentNumber(val digits: String, val box: Box)

/**
 * Finds numbers made of seven-segment digits, as on a meter's LCD. Printed text recognition misreads these
 * and drops the decimal point. A number is returned only if every digit in it is unmistakable.
 */
fun readSegments(picture: Grey): List<SegmentNumber> {
    val found = mutableListOf<SegmentNumber>()
    for (darkDigits in listOf(true, false)) {
        val ink = ink(picture, darkDigits)
        for (slant in SLANTS) {
            val upright = if (slant == 0.0) ink else ink.straighten(slant)
            // Segments have gaps between them. How wide they are depends on the size of the display.
            val parts = shapes(upright)
            for (gap in GAPS) found += numbers(upright, parts, shapes(upright.thicken(gap)))
        }
    }
    return settle(found)
}

private val SLANTS = listOf(0.0, 0.07, 0.14, 0.21)
private val GAPS = listOf(1, 2, 4, 6)
private const val MIN_HEIGHT = 18

/** Widest gap between two digits, next to their height. A 1 leaves the most. */
private const val MAX_SPACE = 0.65

/** Segments a to g, as bits 0 to 6. Some displays draw 6, 7 and 9 with one segment more or fewer. */
private val DIGITS = mapOf(
    "abcdef" to '0', "bc" to '1', "abdeg" to '2', "abcdg" to '3', "bcfg" to '4', "acdfg" to '5',
    "acdefg" to '6', "cdefg" to '6', "abc" to '7', "abcf" to '7', "abcdefg" to '8', "abcdfg" to '9', "abcfg" to '9'
)

private class Ink(val width: Int, val height: Int, val on: BooleanArray) {
    fun at(x: Int, y: Int) = x in 0 until width && y in 0 until height && on[y * width + x]

    fun straighten(slant: Double): Ink {
        val out = BooleanArray(on.size)
        for (y in 0 until height) {
            val shift = ((height / 2 - y) * slant).toInt()
            for (x in 0 until width) if (at(x + shift, y)) out[y * width + x] = true
        }
        return Ink(width, height, out)
    }

    fun thicken(by: Int): Ink {
        fun spread(from: BooleanArray, step: Int, length: Int, lines: Int, lineStep: Int): BooleanArray {
            val out = BooleanArray(from.size)
            for (line in 0 until lines) {
                var last = -by - 1
                for (i in 0 until length + by) {
                    if (i < length && from[line * lineStep + i * step]) last = i
                    // Covers pixels on both sides of every set pixel.
                    val target = i - by
                    if (target in 0 until length && last >= target - by) out[line * lineStep + target * step] = true
                }
            }
            return out
        }
        val across = spread(on, 1, width, height, width)
        return Ink(width, height, spread(across, width, height, width, 1))
    }
}

/** Compares each pixel with its neighbourhood, so shadows and uneven light matter less. */
private fun ink(picture: Grey, dark: Boolean): Ink {
    val (w, h) = picture.width to picture.height
    val sums = LongArray((w + 1) * (h + 1))
    for (y in 0 until h) {
        var row = 0L
        for (x in 0 until w) {
            row += picture.pixels[y * w + x]
            sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
        }
    }
    val reach = maxOf(w, h) / 16
    val on = BooleanArray(w * h)
    for (y in 0 until h) {
        val top = maxOf(0, y - reach)
        val bottom = minOf(h, y + reach + 1)
        for (x in 0 until w) {
            val left = maxOf(0, x - reach)
            val right = minOf(w, x + reach + 1)
            val sum = sums[bottom * (w + 1) + right] - sums[top * (w + 1) + right] -
                sums[bottom * (w + 1) + left] + sums[top * (w + 1) + left]
            val around = sum.toDouble() / ((bottom - top) * (right - left))
            val here = picture.pixels[y * w + x]
            // Segments that are switched off still show faintly, so a small difference is not enough.
            on[y * w + x] = if (dark) here < around * 0.72 - 4 else here > around * 1.35 + 12
        }
    }
    return Ink(w, h, on)
}

private fun shapes(ink: Ink): List<Box> {
    val seen = BooleanArray(ink.on.size)
    val queue = IntArray(ink.on.size)
    val boxes = mutableListOf<Box>()
    for (start in ink.on.indices) {
        if (!ink.on[start] || seen[start]) continue
        var read = 0
        var write = 0
        queue[write++] = start
        seen[start] = true
        var left = ink.width
        var right = 0
        var top = ink.height
        var bottom = 0
        while (read < write) {
            val at = queue[read++]
            val x = at % ink.width
            val y = at / ink.width
            left = minOf(left, x); right = maxOf(right, x + 1)
            top = minOf(top, y); bottom = maxOf(bottom, y + 1)
            fun visit(next: Int) {
                if (ink.on[next] && !seen[next]) {
                    seen[next] = true
                    queue[write++] = next
                }
            }
            if (x > 0) visit(at - 1)
            if (x < ink.width - 1) visit(at + 1)
            if (y > 0) visit(at - ink.width)
            if (y < ink.height - 1) visit(at + ink.width)
        }
        boxes.add(Box(left, top, right, bottom))
    }
    return boxes
}

private fun numbers(ink: Ink, parts: List<Box>, joined: List<Box>): List<SegmentNumber> {
    val digits = joined.filter { it.height >= MIN_HEIGHT && it.height < ink.height / 2 }
        .mapNotNull { outer ->
            // Measured without thickening, and without a decimal point that got joined to the digit.
            val segments = parts.filter { it.inside(outer) && !it.isSmall(outer.height) }
            if (segments.isEmpty()) null
            else Box(segments.minOf { it.left }, segments.minOf { it.top }, segments.maxOf { it.right }, segments.maxOf { it.bottom })
        }
        .filter { it.right - it.left <= it.height * 0.85 }
        .sortedBy { it.left }
    val rows = mutableListOf<MutableList<Box>>()
    for (box in digits) {
        val row = rows.lastOrNull { row ->
            val last = row.last()
            val size = maxOf(last.height, box.height)
            abs(last.top - box.top) < size * 0.12 && abs(last.bottom - box.bottom) < size * 0.12 &&
                box.left - last.right in 0..(size * MAX_SPACE).toInt()
        }
        if (row == null) rows.add(mutableListOf(box)) else row.add(box)
    }
    return rows.filter { it.size in 3..9 }.mapNotNull { row ->
        val text = StringBuilder()
        for ((i, box) in row.withIndex()) {
            text.append(digit(ink, box) ?: return@mapNotNull null)
            val next = row.getOrNull(i + 1)
            // Ink beside a digit is another digit that was not recognised. Skipping it would give a wrong number.
            val reach = (box.height * MAX_SPACE).toInt()
            if (i == 0 && inkIn(ink, box, box.left - reach, box.left)) return@mapNotNull null
            if (inkIn(ink, box, box.right, next?.left ?: (box.right + reach))) return@mapNotNull null
            if (next != null) {
                val point = pointAfter(parts, box, next) ?: continue
                // Overlapping a digit means the slant is wrong, and the point could belong on either side.
                if (point.left < box.right - 1 || point.right > next.left + 1) return@mapNotNull null
                text.append('.')
            }
        }
        if (text.count { it == '.' } > 1) return@mapNotNull null
        SegmentNumber(text.toString(), Box(row.first().left, row.minOf { it.top }, row.last().right, row.maxOf { it.bottom }))
    }
}

private fun Box.inside(outer: Box) = left >= outer.left && right <= outer.right && top >= outer.top && bottom <= outer.bottom

/** Too small to be a segment of a digit this tall. */
private fun Box.isSmall(digitHeight: Int) = right - left < digitHeight * 0.22 && height < digitHeight * 0.22

/** Null unless each of the seven segments is clearly on or clearly off. */
private fun digit(ink: Ink, box: Box): Char? {
    val (left, top) = box
    val w = box.right - left
    val h = box.height

    // Share of lines along the segment that have ink in them.
    fun rows(x: ClosedRange<Double>, y: ClosedRange<Double>): Double {
        val lines = (top + (h * y.start).toInt()) until (top + (h * y.endInclusive).toInt())
        val across = (left + (w * x.start).toInt()) until (left + (w * x.endInclusive).toInt())
        return lines.count { line -> across.any { ink.at(it, line) } }.toDouble() / maxOf(1, lines.count())
    }
    fun columns(x: ClosedRange<Double>, y: ClosedRange<Double>): Double {
        val lines = (left + (w * x.start).toInt()) until (left + (w * x.endInclusive).toInt())
        val down = (top + (h * y.start).toInt()) until (top + (h * y.endInclusive).toInt())
        return lines.count { line -> down.any { ink.at(line, it) } }.toDouble() / maxOf(1, lines.count())
    }
    if (w < h * 0.3) {
        return '1'.takeIf { rows(0.0..1.0, 0.05..0.42) > 0.85 && rows(0.0..1.0, 0.58..0.95) > 0.85 }
    }
    if (w < h * 0.38) return null
    val segments = listOf(
        'a' to columns(0.3..0.7, 0.0..0.2), 'b' to rows(0.7..1.0, 0.2..0.4), 'c' to rows(0.7..1.0, 0.6..0.8),
        'd' to columns(0.3..0.7, 0.8..1.0), 'e' to rows(0.0..0.3, 0.6..0.8), 'f' to rows(0.0..0.3, 0.2..0.4),
        'g' to columns(0.3..0.7, 0.4..0.6)
    )
    if (segments.any { it.second in 0.25..0.75 }) return null
    return DIGITS[segments.filter { it.second > 0.75 }.joinToString("") { it.first.toString() }]
}

/** Looks at the upper part only, as a decimal point or a small kWh sign may sit lower down. */
private fun inkIn(ink: Ink, row: Box, left: Int, right: Int): Boolean {
    val rows = row.top until (row.top + row.height * 6 / 10)
    return rows.any { y -> (left until right).any { x -> ink.at(x, y) } }
}

private fun pointAfter(parts: List<Box>, one: Box, next: Box): Box? = parts.firstOrNull {
    it.isSmall(one.height) && it.height >= one.height * 0.04 && abs(it.bottom - one.bottom) < one.height * 0.12 &&
        (it.left + it.right) / 2 in (one.left + one.right) / 2..(next.left + next.right) / 2
}

/** Keeps one answer for each place in the picture, and none where the attempts disagree. */
private fun settle(found: List<SegmentNumber>): List<SegmentNumber> {
    val places = mutableListOf<MutableList<SegmentNumber>>()
    for (number in found) {
        val place = places.firstOrNull { place ->
            val box = place.first().box
            number.box.left < box.right && box.left < number.box.right &&
                number.box.top < box.bottom && box.top < number.box.bottom
        }
        if (place == null) places.add(mutableListOf(number)) else place.add(number)
    }
    return places.filter { place -> place.distinctBy { it.digits }.size == 1 }.map { it.first() }
}
