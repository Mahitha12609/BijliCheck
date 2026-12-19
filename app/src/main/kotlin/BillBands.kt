package bijlicheck.vision.text

/** Coordinates are in the upright source image. Neighbouring strips share context but own disjoint rows. */
internal data class BillBand(val start: Int, val end: Int, val top: Int, val bottom: Int) {
    fun place(word: Word, sample: Int, enlargement: Int): Word? {
        val box = word.box
        fun source(px: Int) = ((px.toLong() * sample + enlargement / 2) / enlargement).toInt()
        val mapped = Box(source(box.left), top + source(box.top), source(box.right), top + source(box.bottom))
        return if (mapped.middle in start until end) Word(word.text, mapped) else null
    }
}

internal class BillBands(val width: Int, val height: Int) {
    init { require(width > 0 && height > 0) }
    // Choose resolution by paper width, never by the total roll length.
    val sample = generateSequence(1) { it * 2 }.first { width / it <= 2400 }
    val enlargement = when {
        width <= 720 -> 3
        width <= 1100 -> 2
        else -> 1
    }
    private val stride = 1800 * sample / enlargement
    private val bleed = 160 * sample / enlargement
    val strips = (0 until height step stride).map { start ->
        val end = minOf(start + stride, height)
        BillBand(start, end, maxOf(0, start - bleed), minOf(height, end + bleed))
    }
}
