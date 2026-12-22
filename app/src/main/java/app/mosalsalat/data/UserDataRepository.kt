package app.mosalsalat.data

import android.content.Context
import android.util.Log
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class EpisodeProgress(val pos: Int = 0, val dur: Int = 0, val at: Long = 0) {
    val fraction: Float get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
}

@Serializable
data class LastWatched(val videoId: String, val at: Long)

/** A list made by the user besides My List ("With mum", "Comedies"...). [at]: last change. */
@Serializable
data class UserList(
    val name: String,
    /** seriesId -> time added. */
    val items: Map<String, Long> = emptyMap(),
    val at: Long = 0,
    /** Deleted lists are kept (empty) so a sync doesn't bring them back. */
    val deleted: Boolean = false,
)

/** A scene the viewer saved while watching: an exact second of an episode. [at]: when it was saved or removed. */
@Serializable
data class Moment(
    val seriesId: String,
    val videoId: String,
    val second: Int,
    val at: Long,
    /** Removed ones are kept for a while so a sync doesn't bring them back. */
    val deleted: Boolean = false,
) {
    val key: String get() = "$videoId@$second"
}

/** The playback speed chosen for one series. */
@Serializable
data class SeriesSpeed(val speed: Float, val at: Long)

@Serializable
data class UserData(
    /** seriesId -> time added. */
    val myList: Map<String, Long> = emptyMap(),
    /** seriesId -> last episode played. */
    val lastWatched: Map<String, LastWatched> = emptyMap(),
    /** videoId -> playback position. */
    val progress: Map<String, EpisodeProgress> = emptyMap(),
    val watched: Set<String> = emptySet(),
    /** Episode count the user has seen on the series page (for "new" badges). */
    val seenCounts: Map<String, Int> = emptyMap(),
    /** Episode count we already sent a notification for. */
    val notifiedCounts: Map<String, Int> = emptyMap(),
    val recentSearches: List<String> = emptyList(),
    /** seriesId -> 1 (loved) or -1 (not for me). */
    val ratings: Map<String, Int> = emptyMap(),
    /** Series to remind about when a new episode is due. */
    val reminders: Set<String> = emptySet(),
    /** seriesId -> when it was taken off My List (so a sync doesn't bring it back). */
    val removedFromList: Map<String, Long> = emptyMap(),
    /** TMDB ids of series announced for Ramadan: notify once they are in the app. */
    val comingReminders: Set<Int> = emptySet(),
    /** The user's own lists: list id -> list. */
    val lists: Map<String, UserList> = emptyMap(),
    /** Saved scenes: [Moment.key] -> moment. */
    val moments: Map<String, Moment> = emptyMap(),
    /** seriesId -> playback speed. */
    val speeds: Map<String, SeriesSpeed> = emptyMap(),
) {
    /** The saved scenes, newest first. */
    val savedMoments: List<Moment> get() = moments.values.filter { !it.deleted }.sortedByDescending { it.at }

    /** 1 unless another speed was chosen for this series. */
    fun speedOf(seriesId: String): Float = speeds[seriesId]?.speed ?: 1f

    /** The lists in use, oldest first. */
    val activeLists: List<Pair<String, UserList>>
        get() = lists.filterValues { !it.deleted }.entries.sortedBy { it.key }.map { it.key to it.value }

    val loved: Set<String> get() = ratings.filterValues { it > 0 }.keys
    val disliked: Set<String> get() = ratings.filterValues { it < 0 }.keys
}

data class ContinueItem(val series: Series, val ref: EpisodeRef, val fraction: Float) {
    /** Minutes left of an episode stopped part-way; null when it hasn't been started or its length isn't known. */
    val minutesLeft: Int?
        get() = if (fraction <= 0f || ref.episode.d <= 0) null
        else ((1f - fraction) * ref.episode.d / 60).toInt().coerceAtLeast(1)
}

/** Where "Play" should start for a series: the episode and the second to start at. */
data class ResumePoint(val ref: EpisodeRef, val startSeconds: Int, val isContinue: Boolean)

/** Watch progress, My List and history, stored as a small JSON file. */
const val MAIN_PROFILE = "main"

/** Episodes whose playback position is kept (older positions are dropped; watched marks stay). */
private const val MAX_PROGRESS = 3_000

class UserDataRepository(context: Context, private val scope: CoroutineScope) {
    private val dir = context.filesDir
    private val lock = Any()
    @Volatile private var file = fileFor(MAIN_PROFILE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val _data = MutableStateFlow(load())
    val data: StateFlow<UserData> = _data.asStateFlow()
    private val saveSignal = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch(Dispatchers.IO) {
            for (signal in saveSignal) {
                delay(2_000)   // coalesce quick successive changes into one write
                writeCurrent()
            }
        }
    }

    private fun load(): UserData = runCatching {
        if (file.exists()) json.decodeFromString(UserData.serializer(), file.readText()) else UserData()
    }.getOrElse {
        Log.w("UserData", "could not read user data", it)
        UserData()
    }

    /**
     * Saves the current data to the current profile's file. Data and file are read
     * together under the lock, so a profile switch can never mix them up.
     */
    private fun writeCurrent() = synchronized(lock) { write(_data.value) }

    private fun write(d: UserData, target: File = file) {
        runCatching {
            val tmp = File(target.path + ".tmp")
            tmp.writeText(json.encodeToString(UserData.serializer(), d))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText()); tmp.delete()
            }
        }.onFailure { Log.w("UserData", "could not save", it) }
    }

    /**
     * Phone sync (TV side): merges a phone's data into the main profile, whichever
     * profile is open, and returns the result. The phone's ratings win on conflicts.
     */
    fun mergeIntoMain(remote: UserData): UserData = synchronized(lock) {
        val main = fileFor(MAIN_PROFILE)
        if (file == main) {
            val merged = remote.mergedWith(_data.value)
            _data.value = merged
            write(merged)
            merged
        } else {
            val local = runCatching {
                if (main.exists()) json.decodeFromString(UserData.serializer(), main.readText()) else UserData()
            }.getOrElse { UserData() }
            val merged = remote.mergedWith(local)
            write(merged, main)
            merged
        }
    }

    private fun fileFor(profileId: String) =
        File(dir, if (profileId == MAIN_PROFILE) "user_data.json" else "user_data_$profileId.json")

    /** Switches to another profile's list and progress (TV profiles). */
    fun switchTo(profileId: String) = synchronized(lock) {
        val next = fileFor(profileId)
        if (next == file) return@synchronized
        write(_data.value)
        file = next
        _data.value = load()
    }

    /** Deletes a profile's saved data. */
    fun deleteProfileData(profileId: String) {
        if (profileId != MAIN_PROFILE) runCatching { fileFor(profileId).delete() }
    }

    fun flush() {
        scope.launch(Dispatchers.IO) { writeCurrent() }
    }

    fun update(transform: (UserData) -> UserData) {
        _data.update(transform)
        saveSignal.trySend(Unit)
    }

    fun isInMyList(seriesId: String) = seriesId in _data.value.myList

    fun toggleMyList(series: Series) = update { d ->
        if (series.id in d.myList) {
            d.copy(myList = d.myList - series.id, removedFromList = d.removedFromList + (series.id to System.currentTimeMillis()))
        } else {
            d.copy(
                myList = d.myList + (series.id to System.currentTimeMillis()),
                removedFromList = d.removedFromList - series.id,
                seenCounts = d.seenCounts + (series.id to series.episodeCount),
                notifiedCounts = d.notifiedCounts + (series.id to series.episodeCount),
            )
        }
    }

    fun markSeen(series: Series) {
        if (_data.value.seenCounts[series.id] == series.episodeCount) return
        update { it.copy(seenCounts = it.seenCounts + (series.id to series.episodeCount)) }
    }

    fun saveProgress(seriesId: String, videoId: String, positionSec: Int, durationSec: Int) = update { d ->
        val finished = durationSec > 0 && (positionSec >= durationSec * 0.9 || durationSec - positionSec < 45)
        var progress = d.progress + (videoId to EpisodeProgress(positionSec, durationSec, System.currentTimeMillis()))
        // Keeps the save small: positions of the latest episodes only (watched marks are kept separately).
        if (progress.size > MAX_PROGRESS) {
            progress = progress.entries.sortedByDescending { it.value.at }.take(MAX_PROGRESS * 5 / 6)
                .associate { it.key to it.value }
        }
        d.copy(
            progress = progress,
            lastWatched = d.lastWatched + (seriesId to LastWatched(videoId, System.currentTimeMillis())),
            watched = if (finished) d.watched + videoId else d.watched,
        )
    }

    fun markFinished(seriesId: String, videoId: String) = update { d ->
        d.copy(
            watched = d.watched + videoId,
            lastWatched = d.lastWatched + (seriesId to LastWatched(videoId, System.currentTimeMillis())),
        )
    }

    fun setWatched(seriesId: String, videoId: String, watched: Boolean) = update { d ->
        if (watched) {
            d.copy(watched = d.watched + videoId,
                lastWatched = d.lastWatched + (seriesId to LastWatched(videoId, System.currentTimeMillis())))
        } else {
            d.copy(watched = d.watched - videoId, progress = d.progress - videoId)
        }
    }

    /** 1 = loved, -1 = not for me; the same value again clears it. */
    fun rate(seriesId: String, value: Int) = update { d ->
        if (d.ratings[seriesId] == value) d.copy(ratings = d.ratings - seriesId)
        else d.copy(ratings = d.ratings + (seriesId to value))
    }

    fun toggleReminder(series: Series) = update { d ->
        if (series.id in d.reminders) d.copy(reminders = d.reminders - series.id)
        else d.copy(
            reminders = d.reminders + series.id,
            notifiedCounts = d.notifiedCounts + (series.id to series.episodeCount),
        )
    }

    /** "Remind me" for a series announced for Ramadan that isn't on YouTube yet. */
    fun toggleComingReminder(tmdbId: Int) = update { d ->
        d.copy(comingReminders = if (tmdbId in d.comingReminders) d.comingReminders - tmdbId else d.comingReminders + tmdbId)
    }

    /** A new list; returns its id ("l" + creation time, so lists keep their order). */
    fun createList(name: String, first: Series? = null): String {
        val now = System.currentTimeMillis()
        val id = "l" + now.toString(36)
        update { d ->
            d.copy(lists = d.lists + (id to UserList(name.trim().take(40), listOfNotNull(first?.id).associateWith { now }, now)))
        }
        return id
    }

    fun renameList(id: String, name: String) = update { d ->
        val l = d.lists[id] ?: return@update d
        d.copy(lists = d.lists + (id to l.copy(name = name.trim().take(40), at = System.currentTimeMillis())))
    }

    fun deleteList(id: String) = update { d ->
        val l = d.lists[id] ?: return@update d
        d.copy(lists = d.lists + (id to l.copy(items = emptyMap(), deleted = true, at = System.currentTimeMillis())))
    }

    fun toggleInList(id: String, seriesId: String) = update { d ->
        val l = d.lists[id]?.takeIf { !it.deleted } ?: return@update d
        val now = System.currentTimeMillis()
        val items = if (seriesId in l.items) l.items - seriesId else l.items + (seriesId to now)
        d.copy(lists = d.lists + (id to l.copy(items = items, at = now)))
    }

    fun setSpeed(seriesId: String, speed: Float) =
        update { it.copy(speeds = it.speeds + (seriesId to SeriesSpeed(speed, System.currentTimeMillis()))) }

    fun saveMoment(seriesId: String, videoId: String, second: Int) =
        update { it.withMoment(seriesId, videoId, second, System.currentTimeMillis()) }

    fun removeMoment(moment: Moment) = update { it.withoutMoment(moment, System.currentTimeMillis()) }

    /** Undoes [removeMoment]. */
    fun restoreMoment(moment: Moment) =
        update { it.copy(moments = it.moments + (moment.key to moment.copy(at = System.currentTimeMillis()))) }

    /** Marks a whole season as watched (or not). */
    fun setSeasonWatched(seriesId: String, videoIds: List<String>, watched: Boolean) = update { d ->
        if (watched) {
            val last = videoIds.lastOrNull() ?: return@update d
            d.copy(watched = d.watched + videoIds,
                lastWatched = d.lastWatched + (seriesId to LastWatched(last, System.currentTimeMillis())))
        } else {
            d.copy(watched = d.watched - videoIds.toSet(), progress = d.progress - videoIds.toSet())
        }
    }

    /** Marks [videoId] and every episode before it (all seasons) as watched; returns how many. */
    fun markWatchedUpTo(series: Series, videoId: String): Int {
        val all = series.allEpisodes.map { it.episode.v }
        val upTo = all.indexOf(videoId).takeIf { it >= 0 } ?: return 0
        setSeasonWatched(series.id, all.subList(0, upTo + 1), true)
        return upTo + 1
    }

    /**
     * New episodes marked as watched from their notification. "Continue watching" moves on past
     * them only when everything before them was watched too: otherwise it stays where it was.
     */
    fun markNewWatched(series: Series, videoIds: List<String>) = update { it.withNewWatched(series, videoIds) }

    /** Saves now and waits for it (work done while the app may be closed at any moment). */
    suspend fun save() = withContext(Dispatchers.IO) { writeCurrent() }

    fun removeFromHistory(seriesId: String) = update { it.copy(lastWatched = it.lastWatched - seriesId) }

    /** Undoes [removeFromHistory]. */
    fun restoreHistory(seriesId: String, last: LastWatched) = update { it.copy(lastWatched = it.lastWatched + (seriesId to last)) }

    fun clearHistory() = update { it.copy(lastWatched = emptyMap(), progress = emptyMap(), watched = emptySet()) }

    /** The whole user data as JSON, for backups. */
    fun exportJson(): String = json.encodeToString(UserData.serializer(), _data.value)

    /** Replaces the user data with a backup. Returns false if the file isn't a valid backup. */
    fun importJson(text: String): Boolean = runCatching {
        val d = json.decodeFromString(UserData.serializer(), text)
        synchronized(lock) {
            _data.value = d
            write(d)
        }
        true
    }.getOrDefault(false)

    /** Marks every episode of [series] as watched. */
    fun markSeriesWatched(series: Series) = update { d ->
        val ids = series.allEpisodes.map { it.episode.v }
        val last = ids.lastOrNull() ?: return@update d
        d.copy(watched = d.watched + ids,
            lastWatched = d.lastWatched + (series.id to LastWatched(last, System.currentTimeMillis())))
    }

    fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        update { d -> d.copy(recentSearches = (listOf(q) + d.recentSearches.filter { it != q }).take(10)) }
    }

    fun clearRecentSearches() = update { it.copy(recentSearches = emptyList()) }
}

/** Days a series stays in Continue watching after it was last played (older ones are in the history). */
const val CONTINUE_DAYS = 60

/** Series to go on with, newest first; [maxAgeDays] leaves out ones not played for that long. */
fun UserData.continueWatching(index: CatalogIndex, maxAgeDays: Int? = null): List<ContinueItem> =
    lastWatched.entries.sortedByDescending { it.value.at }
        .filter { maxAgeDays == null || System.currentTimeMillis() - it.value.at < maxAgeDays * 86_400_000L }
        .mapNotNull { (seriesId, lw) ->
        val series = index.byId[seriesId] ?: return@mapNotNull null
        val ref = series.find(lw.videoId) ?: return@mapNotNull null
        if (lw.videoId in watched) {
            val next = series.episodeAfter(lw.videoId) ?: return@mapNotNull null
            ContinueItem(series, next, 0f)
        } else {
            ContinueItem(series, ref, progress[lw.videoId]?.fraction ?: 0f)
        }
    }

/** Series 70%+ watched but not finished (episode lists must be loaded), most nearly done first. */
fun UserData.almostDone(index: CatalogIndex, limit: Int = 20): List<Pair<Series, Int>> =
    lastWatched.keys.mapNotNull { index.byId[it] }
        .filter { !it.isShow && it.episodeCount >= 6 }
        .mapNotNull { s ->
            val eps = s.allEpisodes
            if (eps.isEmpty()) return@mapNotNull null
            val seen = eps.count { it.episode.v in watched }
            val left = eps.size - seen
            if (left > 0 && seen >= eps.size * 0.7) Triple(s, left, seen.toFloat() / eps.size) else null
        }
        .sortedByDescending { it.third }
        .take(limit)
        .map { it.first to it.second }

fun UserData.resumePoint(series: Series): ResumePoint? {
    // Programmes (each episode stands alone) start at the newest episode; series at episode 1.
    val first = (if (series.isShow) series.allEpisodes.maxByOrNull { it.episode.p } else null)
        ?: series.allEpisodes.firstOrNull() ?: return null
    val lw = lastWatched[series.id] ?: return ResumePoint(first, 0, false)
    val ref = series.find(lw.videoId) ?: return ResumePoint(first, 0, false)
    if (lw.videoId in watched) {
        val next = series.episodeAfter(lw.videoId) ?: return ResumePoint(ref, 0, true)
        return ResumePoint(next, 0, true)
    }
    return ResumePoint(ref, startSecondsFor(ref.episode.v), true)
}

fun UserData.startSecondsFor(videoId: String): Int {
    if (videoId in watched) return 0
    val p = progress[videoId] ?: return 0
    return if (p.dur > 0 && p.dur - p.pos < 30) 0 else (p.pos - 3).coerceAtLeast(0)
}

/** See [UserDataRepository.markNewWatched]. */
fun UserData.withNewWatched(series: Series, videoIds: List<String>, now: Long = System.currentTimeMillis()): UserData {
    val last = videoIds.maxByOrNull { series.indexOf(it) } ?: return this
    val before = series.allEpisodes.subList(0, videoIds.minOf { series.indexOf(it) }.coerceAtLeast(0))
    val caughtUp = series.isShow || before.all { it.episode.v in watched }
    return copy(
        watched = watched + videoIds,
        lastWatched = if (caughtUp) lastWatched + (series.id to LastWatched(last, now)) else lastWatched,
    )
}

/** The [count] episodes added last: the newest of a programme, the last ones of a series. */
fun Series.newest(count: Int): List<EpisodeRef> =
    (if (isShow) allEpisodes.sortedBy { it.episode.p } else allEpisodes).takeLast(count)

fun UserData.newEpisodes(series: Series): Int {
    val seen = seenCounts[series.id] ?: return 0
    return (series.episodeCount - seen).coerceAtLeast(0)
}
