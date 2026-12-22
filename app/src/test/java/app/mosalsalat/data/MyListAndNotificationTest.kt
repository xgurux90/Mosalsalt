package app.mosalsalat.data

import app.mosalsalat.core.Episode
import app.mosalsalat.core.Season
import app.mosalsalat.core.Series
import app.mosalsalat.ui.mylist.MyListShow
import app.mosalsalat.ui.mylist.MyListSort
import app.mosalsalat.ui.mylist.myListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyListAndNotificationTest {
    private fun series(id: String, title: String, episodes: Int, updatedAt: Long = 0, kind: String = Series.KIND_SERIES) =
        Series(id = id, title = title, channelId = "c", kind = kind, updatedAt = updatedAt, seasons = listOf(
            Season(n = 1, episodes = (1..episodes).map { Episode(v = "$id-$it", n = it, d = 2700, p = it.toLong()) })))

    private val a = series("a", "باب الحارة", 10, updatedAt = 5)
    private val b = series("b", "ام كلثوم", 10, updatedAt = 9)
    private val c = series("c", "تخت شرقي", 4, updatedAt = 1)
    private val all = listOf(a, b, c).associateBy { it.id }
    private val user = UserData(
        myList = mapOf("a" to 30L, "b" to 10L, "c" to 20L, "gone" to 40L),
        watched = (1..8).map { "a-$it" }.toSet() + (1..4).map { "c-$it" },
        lastWatched = mapOf("a" to LastWatched("a-8", 1), "c" to LastWatched("c-4", 1)),
        seenCounts = mapOf("a" to 8, "b" to 10, "c" to 4),
    )

    private fun ids(sort: MyListSort, show: MyListShow = MyListShow.ALL) = myListOf(all, user, sort, show).map { it.id }

    @Test
    fun `my list sorts by when added, updated, name and how near the end`() {
        assertEquals(listOf("a", "c", "b"), ids(MyListSort.ADDED))
        assertEquals(listOf("b", "a", "c"), ids(MyListSort.UPDATED))
        assertEquals(listOf("b", "a", "c"), ids(MyListSort.TITLE))
        assertEquals(listOf("a", "b", "c"), ids(MyListSort.NEARLY_DONE))   // c is finished: nothing left
    }

    @Test
    fun `my list shows only new episodes or not started`() {
        assertEquals(listOf("a"), ids(MyListSort.ADDED, MyListShow.NEW_EPISODES))
        assertEquals(listOf("b"), ids(MyListSort.ADDED, MyListShow.NOT_STARTED))
    }

    @Test
    fun `new episodes marked from the notification move on only when nothing before them is left`() {
        val fresh = listOf("a-9", "a-10")
        val after = user.withNewWatched(a, fresh, now = 7)
        assertTrue(after.watched.containsAll(fresh))
        assertEquals(LastWatched("a-10", 7), after.lastWatched["a"])

        // Episode 8 not watched yet: "Continue watching" stays on it.
        val behind = user.copy(watched = user.watched - "a-8").withNewWatched(a, fresh, now = 7)
        assertEquals(LastWatched("a-8", 1), behind.lastWatched["a"])
        assertNull(user.withNewWatched(b, listOf("b-10"), now = 7).lastWatched["b"])
    }

    @Test
    fun `the newest episodes of a programme go by upload time`() {
        val show = series("s", "برنامج", 3, kind = Series.KIND_SHOW).let { s ->
            s.copy(seasons = listOf(s.seasons[0].copy(episodes = s.seasons[0].episodes.reversed())))
        }
        assertEquals(listOf("s-2", "s-3"), show.newest(2).map { it.episode.v })
    }

    @Test
    fun `minutes left are shown only for a started episode`() {
        val ref = a.allEpisodes[0]
        assertEquals(22, ContinueItem(a, ref, 0.5f).minutesLeft)
        assertEquals(1, ContinueItem(a, ref, 0.99f).minutesLeft)
        assertNull(ContinueItem(a, ref, 0f).minutesLeft)
    }

    @Test
    fun `remote seek commands are checked`() {
        assertEquals(90, TvRemote.seekSecond(TvRemote.seekTo(90)))
        for (bad in listOf("seek:", "seek:-4", "seek:9999999", "seek:abc", "toggle")) assertNull(TvRemote.seekSecond(bad))
        assertTrue(TvRemote.isCommand("toggle") && TvRemote.isCommand("seek:5") && !TvRemote.isCommand("format"))
    }
}
