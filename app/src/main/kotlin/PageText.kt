package bijlicheck.vision.text

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val height get() = bottom - top
    val middle get() = (top + bottom) / 2
}

data class Word(val text: String, val box: Box)

/** [text] is in the order the recogniser found it. [words] keep their place on the page. */
class PageText(val text: String, val words: List<Word>) {

    /** Words on the same printed line, left to right, even when the recogniser split the line into columns. */
    val rows: List<List<Word>> by lazy {
        val rows = mutableListOf<MutableList<Word>>()
        for (word in words.sortedBy { it.box.left }) {
            // Comparing with the nearest word to the left follows a page that is slightly tilted.
            val row = rows.filter { row ->
                val last = row.last().box
                kotlin.math.abs(last.middle - word.box.middle) < minOf(last.height, word.box.height) * 0.6
            }.minByOrNull { kotlin.math.abs(it.last().box.middle - word.box.middle) }
            if (row == null) rows.add(mutableListOf(word)) else row.add(word)
        }
        rows.sortedBy { it.first().box.middle }
    }
}
