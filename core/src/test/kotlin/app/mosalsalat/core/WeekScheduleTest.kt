package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeekScheduleTest {
    private fun s(id: String, airs: Airs?, updatedAt: Long = 0, views: Long = 0) =
        Series(id = id, title = id, airs = airs, updatedAt = updatedAt, views = views)

    // Tuesday 2026-12-22, 12:00 UTC
    private val noon = RamadanSeason.epochDay("2026-12-22") * 86_400L + 12 * 3_600L

    @Test fun eachDayHasItsSeriesInOrder() {
        val daily = s("daily", Airs((0..6).toList(), 18))
        val weekly = s("weekly", Airs(listOf(3), 17))          // Thursday
        val week = WeekSchedule.week(listOf(daily, weekly, s("none", null)), noon, 0)
        assertEquals(7, week.size)
        assertEquals(RamadanSeason.epochDay("2026-12-22"), week[0].day)
        assertEquals(listOf("daily"), week[0].items.map { it.first.id })
        assertEquals(listOf("weekly", "daily"), week[2].items.map { it.first.id })
        assertEquals(8, week.sumOf { it.items.size })
    }

    @Test fun todayKeepsWhatAiredThisMorning() {
        val week = WeekSchedule.week(listOf(s("a", Airs(listOf(1), 6))), noon, 0)
        assertEquals(listOf("a"), week[0].items.map { it.first.id })
        assertTrue(week.drop(1).all { it.items.isEmpty() })
    }

    @Test fun lateEpisodesBelongToTheNextLocalDay() {
        // 22:30 UTC on Tuesday is 01:30 on Wednesday in Amman (UTC+3).
        val week = WeekSchedule.week(listOf(s("late", Airs(listOf(1), 22, 30))), noon, 3 * 3_600)
        assertEquals(listOf(1), week.indices.filter { week[it].items.isNotEmpty() })
    }

    @Test fun outOnlyWhenAddedAroundItsTime() {
        assertTrue(WeekSchedule.isOut(s("a", null, updatedAt = noon - 600), noon - 1_800, noon))
        assertFalse(WeekSchedule.isOut(s("a", null, updatedAt = noon - 20 * 3_600), noon - 1_800, noon))
        assertFalse(WeekSchedule.isOut(s("a", null, updatedAt = noon - 600), noon + 30 * 3_600, noon))
    }

    @Test fun tonightPutsTheViewersSeriesFirstAndKnowsWhatIsOut() {
        val every = (0..6).toList()
        val early = s("early", Airs(every, 11), updatedAt = noon - 1_200)
        val mine = s("mine", Airs(every, 20), updatedAt = noon - 16 * 3_600)
        val tonight = RamadanGuide.tonight(listOf(early, mine), noon, setOf("mine"))
        assertEquals(listOf("mine", "early"), tonight.map { it.first.id })
        assertEquals(noon + 8 * 3_600, tonight[0].second)
        assertEquals(null, tonight[1].second)
    }
}
