package app.mosalsalat.data

import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series
import java.util.Calendar
import java.util.TimeZone

/** What one year of watching looked like. */
data class YearReview(
    val year: Int,
    val seconds: Long,
    val episodes: Int,
    /** Most watched first, with the seconds spent on each. */
    val series: List<Pair<Series, Long>>,
    /** Actors seen most, by time. */
    val people: List<String>,
    val seriesCount: Int,
) {
    val isEmpty: Boolean get() = seconds < 3_600 || series.isEmpty()

    companion object {
        /** In January and February people look back at the year that has just ended. */
        fun yearFor(now: Long, zone: TimeZone = TimeZone.getDefault()): Int =
            Calendar.getInstance(zone).run {
                timeInMillis = now
                if (get(Calendar.MONTH) <= Calendar.FEBRUARY) get(Calendar.YEAR) - 1 else get(Calendar.YEAR)
            }

        /** December to February: the time to offer the card on Home. */
        fun inSeason(now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean =
            Calendar.getInstance(zone).run {
                timeInMillis = now
                get(Calendar.MONTH) == Calendar.DECEMBER || get(Calendar.MONTH) <= Calendar.JANUARY
            }

        /** From the dated playback positions of [year] (the episode lists of watched series must be loaded). */
        fun of(index: CatalogIndex, user: UserData, year: Int, zone: TimeZone = TimeZone.getDefault()): YearReview {
            val cal = Calendar.getInstance(zone).apply { clear(); set(year, Calendar.JANUARY, 1) }
            val from = cal.timeInMillis
            val to = cal.apply { add(Calendar.YEAR, 1) }.timeInMillis
            val spent = HashMap<String, Long>()   // by id: comparing whole series would be slow
            var episodes = 0
            for (id in user.lastWatched.keys) {
                val s = index.byId[id] ?: continue
                for (ref in s.allEpisodes) {
                    val p = user.progress[ref.episode.v]?.takeIf { it.at in from until to } ?: continue
                    val done = ref.episode.v in user.watched
                    val sec = if (done) maxOf(ref.episode.d, p.dur) else p.pos
                    if (done) episodes++
                    if (sec > 0) spent[id] = (spent[id] ?: 0) + sec
                }
            }
            val people = HashMap<String, Long>()
            for ((id, sec) in spent) {
                val s = index.byId.getValue(id)
                if (s.kind == Series.KIND_SERIES) for (name in s.cast.take(6)) people[name] = (people[name] ?: 0) + sec
            }
            return YearReview(
                year = year,
                seconds = spent.values.sum(),
                episodes = episodes,
                series = spent.entries.sortedByDescending { it.value }.take(5).map { index.byId.getValue(it.key) to it.value },
                people = people.entries.sortedByDescending { it.value }.take(3).map { it.key },
                seriesCount = spent.size,
            )
        }
    }
}
