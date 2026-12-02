package app.mosalsalat.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An episode stopped part-way on the other device, offered to continue here. */
data class HandoffOffer(val seriesId: String, val videoId: String, val seconds: Int)

/**
 * "Take it with you": after a sync, the episode just stopped part-way on the other
 * device (phone or TV, in the last few hours) is offered here at the same second.
 */
object Handoff {
    private const val MAX_AGE_MS = 3L * 60 * 60 * 1000

    private val _offer = MutableStateFlow<HandoffOffer?>(null)
    val offer: StateFlow<HandoffOffer?> = _offer.asStateFlow()

    /** Videos already offered (or declined), so the same stop isn't offered twice. */
    private val offered = mutableSetOf<String>()

    fun dismiss() { _offer.value?.let { offered += key(it) }; _offer.value = null }

    /** Called with the data before and after merging the other device's data. */
    fun afterSync(before: UserData, after: UserData, now: Long = System.currentTimeMillis()) {
        find(before, after, now)?.takeIf { key(it) !in offered }?.let { _offer.value = it }
    }

    private fun key(o: HandoffOffer) = "${o.videoId}@${o.seconds / 30}"

    /** The newest episode the other device stopped part-way, newer than what this device knew. */
    fun find(before: UserData, after: UserData, now: Long): HandoffOffer? =
        after.lastWatched.entries
            .filter { (id, lw) -> lw.at > (before.lastWatched[id]?.at ?: 0L) && now - lw.at in 0..MAX_AGE_MS }
            .sortedByDescending { it.value.at }
            .firstNotNullOfOrNull { (id, lw) ->
                val p = after.progress[lw.videoId] ?: return@firstNotNullOfOrNull null
                if (lw.videoId in after.watched || p.pos < 60 || p.fraction > 0.92f) null
                else HandoffOffer(id, lw.videoId, p.pos)
            }
}
