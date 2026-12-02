package app.mosalsalat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandoffTest {
    private val now = 1_800_000_000_000L

    @Test fun offersTheEpisodeStoppedPartWayOnTheOtherDevice() {
        val before = UserData(lastWatched = mapOf("s1" to LastWatched("a", now - 86_400_000)))
        val after = before.copy(
            lastWatched = mapOf("s1" to LastWatched("b", now - 600_000), "s2" to LastWatched("c", now - 300_000)),
            progress = mapOf("b" to EpisodeProgress(754, 2700, now - 600_000), "c" to EpisodeProgress(2650, 2700, now - 300_000)),
        )
        // s2 is newer but nearly finished; s1 was stopped part-way 10 minutes ago.
        assertEquals(HandoffOffer("s1", "b", 754), Handoff.find(before, after, now))
    }

    @Test fun nothingWhenNothingNewOrTooOld() {
        val data = UserData(
            lastWatched = mapOf("s1" to LastWatched("b", now - 600_000)),
            progress = mapOf("b" to EpisodeProgress(754, 2700, now - 600_000)),
        )
        assertNull(Handoff.find(data, data, now))   // this device already knew it
        val old = data.copy(lastWatched = mapOf("s1" to LastWatched("b", now - 5L * 3_600_000)))
        assertNull(Handoff.find(UserData(), old, now))   // stopped five hours ago
    }
}

class ContinueAgeTest {
    @Test fun constant() = assertEquals(60, CONTINUE_DAYS)
}
