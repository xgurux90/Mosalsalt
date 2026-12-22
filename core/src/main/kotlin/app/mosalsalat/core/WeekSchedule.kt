package app.mosalsalat.core

/** Which series usually have a new episode on each of the next seven days. */
object WeekSchedule {
    /** [day]: days since 1970-01-01, local. [items]: series and the usual time (epoch seconds), soonest first. */
    data class Day(val day: Long, val items: List<Pair<Series, Long>>)

    const val DAYS = 7

    /**
     * The week starting today (today's earlier episodes included), in a time zone
     * [offsetSeconds] from UTC. Days without an episode are listed too, empty.
     */
    fun week(series: List<Series>, nowSeconds: Long, offsetSeconds: Int): List<Day> {
        val today = Math.floorDiv(nowSeconds + offsetSeconds, 86_400L)
        val start = today * 86_400L - offsetSeconds
        val end = start + DAYS * 86_400L
        val byDay = List(DAYS) { ArrayList<Pair<Series, Long>>() }
        for (s in series) {
            val airs = s.airs ?: continue
            var t = airs.nextAfter(start - 1)
            while (t != null && t < end) {
                byDay[((t - start) / 86_400L).toInt()] += s to t
                t = airs.nextAfter(t)
            }
        }
        return byDay.mapIndexed { i, items ->
            Day(today + i, items.sortedWith(compareBy<Pair<Series, Long>> { it.second }.thenByDescending { it.first.views }))
        }
    }

    /** The episode usually due at [due] is already on YouTube: something was added from a few hours before it on. */
    fun isOut(series: Series, due: Long, nowSeconds: Long): Boolean =
        due <= nowSeconds + EARLY_S && series.updatedAt in (due - EARLY_S)..nowSeconds

    private const val EARLY_S = 8 * 3_600L
}
