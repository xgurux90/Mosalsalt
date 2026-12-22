package app.mosalsalat.ui.mylist

import app.mosalsalat.core.ArabicText
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData
import app.mosalsalat.data.newEpisodes

/** How My List is sorted. */
enum class MyListSort { ADDED, UPDATED, TITLE, NEARLY_DONE }

/** What of My List is shown. */
enum class MyListShow { ALL, NEW_EPISODES, NOT_STARTED }

/** My List in the chosen order, with only what was asked for. */
fun myListOf(all: Map<String, Series>, user: UserData, sort: MyListSort, show: MyListShow): List<Series> {
    val added = user.myList.entries.sortedByDescending { it.value }.mapNotNull { all[it.key] }
    val shown = when (show) {
        MyListShow.ALL -> added
        MyListShow.NEW_EPISODES -> added.filter { user.newEpisodes(it) > 0 }
        MyListShow.NOT_STARTED -> added.filter { it.id !in user.lastWatched && it.watchedShare(user) == 0f }
    }
    return when (sort) {
        MyListSort.ADDED -> shown
        MyListSort.UPDATED -> shown.sortedByDescending { it.updatedAt }
        MyListSort.TITLE -> shown.sortedBy { ArabicText.normalize(it.title) }
        // The closest to the end first; those watched to the end have nothing left, so they go last.
        MyListSort.NEARLY_DONE -> shown.map { it to it.watchedShare(user) }
            .sortedByDescending { (_, share) -> if (share >= 1f) -1f else share }.map { it.first }
    }
}

/** How much of the series was watched (0..1); 0 while its episodes aren't loaded. */
private fun Series.watchedShare(user: UserData): Float {
    val all = allEpisodes
    return if (all.isEmpty()) 0f else all.count { it.episode.v in user.watched }.toFloat() / all.size
}
