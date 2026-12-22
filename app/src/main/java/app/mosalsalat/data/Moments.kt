package app.mosalsalat.data

/** A second tap this close to a saved scene is the same scene. */
private const val SAME_SCENE_S = 5
private const val KEEP_REMOVED_MS = 90 * 86_400_000L

/** The scene at [second] saved (once: a double tap doesn't save it twice). */
fun UserData.withMoment(seriesId: String, videoId: String, second: Int, now: Long): UserData {
    if (moments.values.any { !it.deleted && it.videoId == videoId && kotlin.math.abs(it.second - second) <= SAME_SCENE_S }) return this
    val m = Moment(seriesId, videoId, second, now)
    return copy(moments = moments.filterValues { !it.deleted || now - it.at < KEEP_REMOVED_MS } + (m.key to m))
}

fun UserData.withoutMoment(moment: Moment, now: Long): UserData =
    copy(moments = moments + (moment.key to moment.copy(at = now, deleted = true)))

/**
 * Whether playing [videoId] from a saved scene is only a look back, which leaves "Continue
 * watching" where it was. False once the viewer passes the place they had reached themselves.
 */
fun UserData.isLookBack(seriesId: String, videoId: String, second: Int): Boolean {
    val last = lastWatched[seriesId] ?: return false
    if (last.videoId != videoId || videoId in watched) return true
    return second < (progress[videoId]?.pos ?: 0)
}

/** Series the viewer follows: in My List, with a reminder, or watched lately. */
fun UserData.followed(now: Long = System.currentTimeMillis()): Set<String> =
    (myList.keys + reminders + lastWatched.filterValues { now - it.at < CONTINUE_DAYS * 86_400_000L }.keys) - disliked
