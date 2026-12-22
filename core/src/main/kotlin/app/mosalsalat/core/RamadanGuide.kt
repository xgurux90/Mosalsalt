package app.mosalsalat.core

/** What the Ramadan page and the Ramadan part of Home show. */
object RamadanGuide {
    /** The season's series in the catalog, most watched this week first. */
    fun seasonSeries(index: CatalogIndex, season: RamadanSeason): List<Series> =
        index.catalog.series.filter { it.ramadan == season.year }
            .sortedWith(compareByDescending<Series> { it.weekViews }.thenByDescending { it.views })

    /**
     * Today's episodes: the season's series that air every day or on this day, with the time
     * the next episode usually appears (epoch seconds), soonest first. An episode that came
     * out up to [graceSeconds] ago still counts (it's tonight's).
     */
    fun today(series: List<Series>, nowSeconds: Long, graceSeconds: Long = 3 * 3_600L): List<Pair<Series, Long>> =
        series.mapNotNull { s ->
            val next = s.airs?.nextAfter(nowSeconds - graceSeconds) ?: return@mapNotNull null
            if (next - nowSeconds <= 24 * 3_600L) s to next else null
        }.sortedBy { it.second }

    /**
     * [today] for one viewer: the series they follow ([mine]) first. The time is null when
     * tonight's episode is already out.
     */
    fun tonight(series: List<Series>, nowSeconds: Long, mine: Set<String>): List<Pair<Series, Long?>> =
        today(series, nowSeconds).sortedBy { it.first.id !in mine }.map { (s, at) ->
            // Once the usual time has passed by a few hours, [today] gives tomorrow's: the one before
            // counts for the rest of the evening.
            val before = at - 86_400L
            val out = WeekSchedule.isOut(s, at, nowSeconds) ||
                (nowSeconds - before < 12 * 3_600L && WeekSchedule.isOut(s, before, nowSeconds))
            s to at.takeUnless { out }
        }

    /** Today as days since 1970-01-01 in the device's time zone ([offsetMillis] from UTC). */
    fun localDay(nowMillis: Long, offsetMillis: Int): Long = Math.floorDiv(nowMillis + offsetMillis, 86_400_000L)
}
