package app.mosalsalat.data

import app.mosalsalat.core.Catalog
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Episode
import app.mosalsalat.core.Season
import app.mosalsalat.core.Series
import app.mosalsalat.util.ShareLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class MomentsAndYearTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val mid2026 = 1_782_000_000_000L   // June 2026
    private val jan2027 = 1_799_600_000_000L   // January 2027

    @Test
    fun `a double tap saves a scene once, and a removed one stays removed after a sync`() {
        val saved = UserData().withMoment("s", "v", 100, 1).withMoment("s", "v", 103, 2).withMoment("s", "v", 200, 3)
        assertEquals(listOf(200, 100), saved.savedMoments.map { it.second })
        val removed = saved.withoutMoment(saved.savedMoments.last(), 10)
        assertEquals(listOf(200), removed.savedMoments.map { it.second })
        // the TV still has both
        assertEquals(listOf(200), removed.mergedWith(saved).savedMoments.map { it.second })
        assertEquals(listOf(200), saved.mergedWith(removed).savedMoments.map { it.second })
        // the same scene can be saved again later
        assertEquals(2, removed.withMoment("s", "v", 100, 20).savedMoments.size)
    }

    @Test
    fun `each series keeps its speed, and the later choice wins between phone and TV`() {
        val phone = UserData(speeds = mapOf("a" to SeriesSpeed(1.5f, 1), "b" to SeriesSpeed(1.25f, 5)))
        val tv = UserData(speeds = mapOf("a" to SeriesSpeed(1f, 9), "b" to SeriesSpeed(2f, 2)))
        for (merged in listOf(phone.mergedWith(tv), tv.mergedWith(phone))) {
            assertEquals(1f, merged.speedOf("a"))
            assertEquals(1.25f, merged.speedOf("b"))
            assertEquals(1f, merged.speedOf("c"))
        }
    }

    @Test
    fun `looking back at a scene leaves the place in the series alone`() {
        val user = UserData(
            lastWatched = mapOf("s" to LastWatched("e5", 1)),
            progress = mapOf("e5" to EpisodeProgress(600, 2700, 1)),
            watched = setOf("e1"),
        )
        assertTrue(user.isLookBack("s", "e1", 900))    // an earlier episode
        assertTrue(user.isLookBack("s", "e5", 300))    // earlier in the current one
        assertFalse(user.isLookBack("s", "e5", 700))   // past the place reached: watching on
        assertFalse(user.isLookBack("other", "x", 10))
    }

    @Test
    fun `followed series`() {
        val now = 100L * 86_400_000
        val user = UserData(
            myList = mapOf("a" to 1L), reminders = setOf("b"), ratings = mapOf("b" to -1),
            lastWatched = mapOf("c" to LastWatched("v", now - 86_400_000), "d" to LastWatched("v", 0)),
        )
        assertEquals(setOf("a", "c"), user.followed(now))
    }

    @Test
    fun `the year card counts that year's episodes only`() {
        fun series(id: String, cast: List<String>) = Series(id = id, title = id, cast = cast, seasons = listOf(
            Season(n = 1, episodes = (1..3).map { Episode(v = "$id$it", n = it, d = 3600) })))
        val index = CatalogIndex(Catalog(series = listOf(series("a", listOf("X", "Y")), series("b", listOf("Y")))))
        val user = UserData(
            lastWatched = mapOf("a" to LastWatched("a3", mid2026), "b" to LastWatched("b1", mid2026)),
            watched = setOf("a1", "a2", "b1", "b2"),
            progress = mapOf(
                "a1" to EpisodeProgress(3500, 3600, mid2026), "a2" to EpisodeProgress(3500, 3600, mid2026),
                "a3" to EpisodeProgress(600, 3600, mid2026), "b1" to EpisodeProgress(3500, 3600, mid2026),
                "b2" to EpisodeProgress(3500, 3600, jan2027),
            ),
        )
        val y = YearReview.of(index, user, 2026, utc)
        assertEquals(3 * 3600L + 600, y.seconds)
        assertEquals(3, y.episodes)
        assertEquals(listOf("a", "b"), y.series.map { it.first.id })
        assertEquals(listOf("Y", "X"), y.people)
        assertFalse(y.isEmpty)
        assertTrue(YearReview.of(index, user, 2020, utc).isEmpty)
        assertEquals(2026, YearReview.yearFor(jan2027, utc))
        assertEquals(2026, YearReview.yearFor(mid2026, utc))
        assertTrue(YearReview.inSeason(jan2027, utc))
        assertFalse(YearReview.inSeason(mid2026, utc))
    }

    @Test
    fun `a shared scene starts at its second`() {
        assertTrue(ShareLinks.moment("باب الحارة", "الحلقة 5", "12:34", "abc", 754).let { "watch?v=abc" in it && "t=754" in it && "12:34" in it })
    }
}
