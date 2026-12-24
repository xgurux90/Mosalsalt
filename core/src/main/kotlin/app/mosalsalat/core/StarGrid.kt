package app.mosalsalat.core

/**
 * Where a season's episodes sit in the panel of stars: rows of about the same length, read from
 * the first episode on. Only for lists one can take in at a glance ([MIN] to [MAX] episodes).
 */
data class StarGrid(val count: Int, val rows: Int, val columns: Int) {
    fun row(i: Int): Int = i / columns
    fun column(i: Int): Int = i % columns

    /** Neighbours joined by a line once all are watched: the next one in the row and the one below. */
    fun links(): List<Pair<Int, Int>> = buildList {
        for (i in 0 until count) {
            if (column(i) < columns - 1 && i + 1 < count) add(i to i + 1)
            if (i + columns < count) add(i to i + columns)
        }
    }

    companion object {
        const val MIN = 3
        const val MAX = 60
        private const val ROW = 12

        fun of(count: Int): StarGrid? {
            if (count !in MIN..MAX) return null
            val rows = (count + ROW - 1) / ROW
            return StarGrid(count, rows, (count + rows - 1) / rows)
        }
    }
}
