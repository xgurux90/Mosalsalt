package app.mosalsalat.data

import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series


/**
 * Episodes to play one after another instead of in series order: shuffled episodes of a
 * programme or cartoon, or today's new episodes from My List across several series.
 * The players follow it while the episode playing is part of it; choosing any other
 * episode simply plays in normal order again.
 */
object PlayQueue {
    @Volatile private var items: List<Pair<String, String>> = emptyList()

    fun start(list: List<Pair<String, String>>) { items = list }
    fun clear() { items = emptyList() }

    fun contains(seriesId: String, videoId: String): Boolean = (seriesId to videoId) in items

    /** What comes after this episode in the queue (series id, video id), or null at the end. */
    fun nextAfter(seriesId: String, videoId: String): Pair<String, String>? {
        val i = items.indexOf(seriesId to videoId)
        return if (i >= 0) items.getOrNull(i + 1) else null
    }

    /** Shuffled episodes of one series (unwatched first), as a queue; returns the first. */
    fun shuffle(series: Series, user: UserData): Pair<String, String>? {
        val (fresh, seen) = series.allEpisodes.map { it.episode.v }.partition { it !in user.watched }
        val order = fresh.shuffled() + seen.shuffled()
        start(order.map { series.id to it })
        return items.firstOrNull()
    }

    /**
     * Today's episodes: the newest unwatched episode of each series in My List that has one
     * from the last [days] days, newest first. Returns the first, or null if there are none.
     */
    fun today(index: CatalogIndex, user: UserData, days: Int = 3): Pair<String, String>? {
        val since = System.currentTimeMillis() / 1000 - days * 86_400L
        val list = user.myList.keys.mapNotNull { id -> index.byId[id] }
            .mapNotNull { s ->
                s.allEpisodes.map { it.episode }.filter { it.p >= since && it.v !in user.watched }.maxByOrNull { it.p }
                    ?.let { ep -> Triple(s.id, ep.v, ep.p) }
            }
            .sortedByDescending { it.third }
            .map { it.first to it.second }
        start(list)
        return list.firstOrNull()
    }

    /** How many of today's episodes there are (for the button). */
    fun todayCount(index: CatalogIndex, user: UserData, days: Int = 3): Int {
        val since = System.currentTimeMillis() / 1000 - days * 86_400L
        return user.myList.keys.count { id ->
            index.byId[id]?.allEpisodes?.any { it.episode.p >= since && it.episode.v !in user.watched } == true
        }
    }
}
