package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RamadanTest {
    private val season = RamadanSeason(2027, "2027-02-08", "2027-03-08")

    @Test fun epochDays() {
        assertEquals(0L, RamadanSeason.epochDay("1970-01-01"))
        assertEquals(20_431L, RamadanSeason.epochDay("2025-12-09"))
        assertEquals(RamadanSeason.epochDay("2027-03-01") - 1, RamadanSeason.epochDay("2027-02-28"))
    }

    @Test fun phasesAndCountdown() {
        val start = RamadanSeason.epochDay("2027-02-08")
        assertEquals(RamadanSeason.Phase.BEFORE, season.phase(start - 61))
        assertEquals(61, season.daysUntil(start - 61))
        assertEquals(RamadanSeason.Phase.DURING, season.phase(start))
        assertEquals(1, season.night(start))
        assertEquals(29, season.night(RamadanSeason.epochDay("2027-03-08")))
        assertEquals(RamadanSeason.Phase.AFTER, season.phase(RamadanSeason.epochDay("2027-03-09")))
    }

    @Test fun deltaKeepsOrReplacesTheSeason() {
        val base = Catalog(generatedAt = "T1", ramadan = season)
        assertEquals(season, base.withDelta(CatalogDelta(base = "T1", generatedAt = "T2")).ramadan)
        val later = season.copy(coming = listOf(ComingSeries(1, "x")))
        assertEquals(later, base.withDelta(CatalogDelta(base = "T1", generatedAt = "T2", ramadan = later)).ramadan)
    }

    @Test fun parsesThePipelineFormat() {
        val c = Catalog.parse("""{"series":[],"ramadan":{"year":2027,"start":"2027-02-08","end":"2027-03-08",
            "coming":[{"tmdbId":5,"title":"t","countries":["SY"],"date":"2027-02-08","poster":"p"}]}}""")
        assertEquals(5, c.ramadan!!.coming.single().tmdbId)
    }
}

class RamadanGuideTest {
    private fun s(id: String, ramadan: Int?, airs: Airs?, week: Long = 0) =
        Series(id = id, title = id, ramadan = ramadan, airs = airs, weekViews = week)

    @Test fun seasonSeriesAndToday() {
        val daily = Airs(days = (0..6).toList(), h = 18, m = 0)
        val catalog = Catalog(series = listOf(s("a", 2027, daily, 5), s("b", 2027, null, 9), s("c", 2026, daily)))
        val season = RamadanSeason(2027, "2027-02-08", "2027-03-08")
        val list = RamadanGuide.seasonSeries(CatalogIndex(catalog), season)
        assertEquals(listOf("b", "a"), list.map { it.id })
        val noon = RamadanSeason.epochDay("2027-02-10") * 86_400L + 12 * 3_600L
        val today = RamadanGuide.today(list, noon)
        assertEquals(listOf("a"), today.map { it.first.id })
        assertEquals(noon + 6 * 3_600L, today.single().second)
        // At 20:00 the 18:00 episode is still "today's" (out 2 hours ago).
        assertEquals(noon + 6 * 3_600L, RamadanGuide.today(list, noon + 8 * 3_600L).single().second)
    }

    @Test fun localDay() {
        val utcMidnight = RamadanSeason.epochDay("2027-02-08") * 86_400_000L
        assertEquals(RamadanSeason.epochDay("2027-02-07"), RamadanGuide.localDay(utcMidnight - 1, 0))
        assertEquals(RamadanSeason.epochDay("2027-02-08"), RamadanGuide.localDay(utcMidnight - 1, 3 * 3_600_000))
    }
}
