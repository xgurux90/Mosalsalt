package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoonTest {
    private val season = RamadanSeason(2027, "2027-02-08", "2027-03-09")
    private val first = RamadanSeason.epochDay("2027-02-08")
    private fun lit(night: Int) = Moon.lit(Moon.age(season, first + night - 1))
    private fun growing(night: Int) = Moon.growing(Moon.age(season, first + night - 1))

    @Test fun theMoonOfEachNight() {
        assertTrue(lit(1) in 0.01..0.06, "a thin crescent: ${lit(1)}")
        assertTrue(lit(7) in 0.4..0.7, "about half: ${lit(7)}")
        assertTrue(lit(14) > 0.98, "full: ${lit(14)}")
        assertTrue(lit(21) in 0.4..0.7, "about half again: ${lit(21)}")
        assertTrue(lit(29) < 0.05, "almost gone: ${lit(29)}")
        assertTrue(growing(1) && growing(7) && !growing(21) && !growing(28))
    }

    @Test fun beforeTheSeasonItIsTheMoonOfThatDay() {
        // Two weeks earlier the moon is about full, whatever the month.
        assertTrue(Moon.lit(Moon.age(season, first - 15)) > 0.95)
        assertTrue(Moon.age(season, first - 400) in 0.0..Moon.MONTH)
    }

    @Test fun oneMoreLanternEachNight() {
        assertEquals(30, season.nights)
        assertEquals(29, RamadanSeason(2028, "2028-01-28", "2028-02-25").nights)
        assertEquals(0, season.lanternsLit(first - 1))
        assertEquals(listOf(1, 2, 30), listOf(0L, 1L, 29L).map { season.lanternsLit(first + it) })
        assertEquals(30, season.lanternsLit(first + 60))
        assertFalse(season.lanternsLit(first + 13) != 14)
    }
}
