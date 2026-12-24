package app.mosalsalat.core

/** The first start: which posters to ask about, and what the ones tapped say about a viewer. */
object FirstTaste {
    /**
     * Well-known series to choose from, [count] at most: the most watched ones, taking turns between
     * [countries] so the big ones don't fill the page. Only those with a real poster.
     */
    fun posters(all: List<Series>, countries: List<String>, count: Int = 18): List<Series> {
        val known = all.filter { it.kind == Series.KIND_SERIES && it.poster != null && !it.isFragment }
            .sortedByDescending { it.views }
        val turns = countries.map { c -> known.filter { it.countries.firstOrNull() == c }.iterator() }
        val out = LinkedHashSet<Series>()
        while (out.size < count) {
            val before = out.size
            for (t in turns) if (t.hasNext() && out.size < count) out.add(t.next())
            if (out.size == before) break
        }
        // (A small catalogue, or none of these countries: whatever is watched most.)
        for (s in known) if (out.size < count) out.add(s) else break
        return out.toList()
    }

    /** The genres of the [liked] ones, most frequent first, [most] at most. */
    fun genres(liked: Collection<Series>, offered: List<String>, most: Int = 3): List<String> =
        liked.flatMap { it.genres }.filter { it in offered }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { offered.indexOf(it.key) })
            .take(most).map { it.key }

    /** The countries of the [liked] ones that are among [offered]. */
    fun countries(liked: Collection<Series>, offered: List<String>): List<String> {
        val of = liked.flatMap { it.countries }.toSet()
        return offered.filter { it in of }
    }
}
