package app.mosalsalat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverTest {
    @Test fun picturesGetSmaller() {
        assertEquals("https://image.tmdb.org/t/p/w185/abc.jpg", DataSaver.smaller("https://image.tmdb.org/t/p/w342/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w185/abc.jpg", DataSaver.smaller("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("https://i.ytimg.com/vi/xyz/mqdefault.jpg", DataSaver.smaller("https://i.ytimg.com/vi/xyz/hqdefault.jpg"))
        assertEquals("https://i.ytimg.com/vi/xyz/mqdefault.jpg", DataSaver.smaller("https://i.ytimg.com/vi/xyz/maxresdefault.jpg"))
        assertEquals(
            "https://commons.wikimedia.org/wiki/Special:FilePath/A.jpg?width=240",
            DataSaver.smaller("https://commons.wikimedia.org/wiki/Special:FilePath/A.jpg?width=800"),
        )
        assertEquals("https://example.com/a.png", DataSaver.smaller("https://example.com/a.png"))
    }

    @Test fun picturesFitTheirPlace() {
        val poster = "https://image.tmdb.org/t/p/w342/abc.jpg"
        assertEquals("https://image.tmdb.org/t/p/w185/abc.jpg", DataSaver.fitTo(poster, 170))
        assertEquals(poster, DataSaver.fitTo(poster, 300))          // already the right size
        assertEquals(poster, DataSaver.fitTo(poster, 900))          // never bigger
        assertEquals("https://image.tmdb.org/t/p/w500/b.jpg", DataSaver.fitTo("https://image.tmdb.org/t/p/original/b.jpg", 420))
        assertEquals("https://i.ytimg.com/vi/x/hqdefault.jpg", DataSaver.fitTo("https://i.ytimg.com/vi/x/hqdefault.jpg", 100))
    }

    @Test fun onWhenItShouldBe() {
        assertTrue(DataSaver.active(DataSaver.AUTO, metered = true))
        assertFalse(DataSaver.active(DataSaver.AUTO, metered = false))
        assertTrue(DataSaver.active(DataSaver.ALWAYS, metered = false))
        assertFalse(DataSaver.active(DataSaver.OFF, metered = true))
    }
}

class PlayQueueTest {
    @Test fun followsTheQueueOnly() {
        PlayQueue.start(listOf("a" to "1", "b" to "7", "a" to "3"))
        assertTrue(PlayQueue.contains("a", "1"))
        assertEquals("b" to "7", PlayQueue.nextAfter("a", "1"))
        assertEquals("a" to "3", PlayQueue.nextAfter("b", "7"))
        assertNull(PlayQueue.nextAfter("a", "3"))
        assertFalse(PlayQueue.contains("a", "2"))
        assertNull(PlayQueue.nextAfter("a", "2"))
        PlayQueue.clear()
        assertFalse(PlayQueue.contains("a", "1"))
    }
}
