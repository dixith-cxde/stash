package app.stash.bookmarks.domain.notes

import kotlin.math.floor
import kotlin.math.roundToInt

data class ColumnOptions(
    val min: Int = 64,
    val max: Int = 240,
    val charWidth: Double = 8.4,
    val padding: Double = 32.0,
)

object NoteTable {
    private val WS_RE = Regex("""\s+""")

    /**
     * Width (dp) per column from its longest cell, clamped so short columns stay readable and long
     * ones wrap instead of growing forever. A column is never narrower than its longest word.
     */
    fun tableColumnWidths(
        rows: List<List<String>>,
        options: ColumnOptions = ColumnOptions(),
    ): List<Int> {
        val cols = rows.maxOfOrNull { it.size } ?: 0
        if (cols == 0) return emptyList()
        val out = ArrayList<Int>(cols)
        for (k in 0 until cols) {
            var longest = 0
            var word = 0
            for (r in rows) {
                val text = (r.getOrNull(k) ?: "").trim()
                longest = maxOf(longest, text.length)
                for (w in text.split(WS_RE)) {
                    word = maxOf(word, w.length)
                }
            }
            val want = longest * options.charWidth + options.padding
            val floorWidth = minOf(word * options.charWidth + options.padding, options.max * 1.25)
            val width = maxOf(options.min.toDouble(), floorWidth, minOf(want, options.max.toDouble())).roundToInt()
            out.add(width)
        }
        return out
    }

    /** Stretches widths to fill `available` when the table is narrower; otherwise leaves them. */
    fun fitColumns(widths: List<Int>, available: Int): List<Int> {
        val total = widths.sum()
        if (total == 0 || available <= total) return widths
        val k = available.toDouble() / total.toDouble()
        return widths.map { w -> floor(w * k).toInt() }
    }
}
