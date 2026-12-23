package app.mosalsalat.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.InputStream

/** The catalog file produced by the pipeline (see pipeline/mosalsalat/build.py). */
@Serializable
data class Catalog(
    val version: Int = 1,
    val generatedAt: String = "",
    val channels: List<Channel> = emptyList(),
    val series: List<Series> = emptyList(),
    /** Actor / director name -> photo URL (from TMDB). */
    val people: Map<String, String> = emptyMap(),
    /** The coming or current Ramadan season (from 75 days before it until 10 days after). */
    val ramadan: RamadanSeason? = null,
) {
    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        /** The binary (CBOR) files: the series list and episode files load several times faster than JSON. */
        @OptIn(ExperimentalSerializationApi::class)
        val cbor = Cbor { ignoreUnknownKeys = true }

        fun parse(text: String): Catalog = json.decodeFromString(serializer(), text)

        @OptIn(ExperimentalSerializationApi::class)
        fun parseCbor(bytes: ByteArray): Catalog = cbor.decodeFromByteArray(serializer(), bytes)

        /** Parses straight from a stream, without holding the whole (large) file as text. */
        @OptIn(ExperimentalSerializationApi::class)
        fun parse(input: InputStream): Catalog = json.decodeFromStream(serializer(), input)
    }
}

/**
 * What changed since a full catalog ([base] = its generatedAt): published by the
 * catalog's quick runs during the day, so apps download a few KB instead of everything.
 */
@Serializable
data class CatalogDelta(
    val version: Int = 1,
    val base: String = "",
    val generatedAt: String = "",
    val channels: List<Channel> = emptyList(),
    val people: Map<String, String> = emptyMap(),
    /** New and changed series, in full. */
    val series: List<Series> = emptyList(),
    /** Ids of series no longer in the catalog. */
    val removed: List<String> = emptyList(),
    val ramadan: RamadanSeason? = null,
) {
    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        fun parse(input: InputStream): CatalogDelta = Catalog.json.decodeFromStream(serializer(), input)

        @OptIn(ExperimentalSerializationApi::class)
        fun parseCbor(bytes: ByteArray): CatalogDelta = Catalog.cbor.decodeFromByteArray(serializer(), bytes)
    }
}

/** [this] full catalog with [delta] applied (newest updates first, as in the full file). */
fun Catalog.withDelta(delta: CatalogDelta): Catalog {
    if (delta.base != generatedAt) return this
    val changed = delta.series.associateBy { it.id }
    val gone = delta.removed.toSet()
    val kept = series.filter { it.id !in gone && it.id !in changed }
    return copy(
        generatedAt = delta.generatedAt,
        channels = delta.channels.ifEmpty { channels },
        people = people + delta.people,
        series = (delta.series + kept).sortedByDescending { it.updatedAt },
        ramadan = delta.ramadan ?: ramadan,
    )
}

/**
 * A Ramadan season: its first and last day (yyyy-mm-dd) and the series announced for it
 * that aren't on YouTube yet ([coming]: not playable, shown as "coming").
 */
@Serializable
data class RamadanSeason(
    val year: Int,
    val start: String,
    val end: String,
    val coming: List<ComingSeries> = emptyList(),
) {
    enum class Phase { BEFORE, DURING, AFTER }

    private val startDay: Long get() = epochDay(start)
    private val endDay: Long get() = epochDay(end)

    fun phase(today: Long): Phase = when {
        today < startDay -> Phase.BEFORE
        today <= endDay -> Phase.DURING
        else -> Phase.AFTER
    }

    /** Days left until the first day (0 on it). */
    fun daysUntil(today: Long): Int = (startDay - today).coerceAtLeast(0).toInt()

    /** Which night of Ramadan [today] is (1 = the first day), during the season. */
    fun night(today: Long): Int = (today - startDay + 1).toInt()

    companion object {
        /** Days since 1970-01-01 for "yyyy-mm-dd" (no java.time: Android 7 has none). */
        fun epochDay(date: String): Long {
            val (y0, m, d) = date.take(10).split('-').map { it.toInt() }
            val y = if (m <= 2) y0 - 1 else y0
            val era = Math.floorDiv(y, 400)
            val yoe = y - era * 400
            val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146_097L + doe - 719_468L
        }
    }
}

@Serializable
data class ComingSeries(
    val tmdbId: Int,
    val title: String,
    val countries: List<String> = emptyList(),
    val date: String? = null,
    val poster: String? = null,
    val overview: String? = null,
)

@Serializable
data class Channel(
    val id: String,
    val title: String,
    val thumb: String? = null,
    val countries: List<String> = emptyList(),
)

@Serializable
data class Series(
    val id: String,
    val title: String,
    val titleEn: String? = null,
    val overview: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val thumb: String? = null,
    /** No poster: the clearest frame of the first episode, behind the drawn poster. */
    val art: String? = null,
    /** The main colour of the card's picture (0xRRGGBB), shown while it loads. */
    val color: Int? = null,
    val year: Int? = null,
    val countries: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val ramadan: Int? = null,
    val status: String = STATUS_COMPLETE,
    val rating: Double? = null,
    val cast: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val channelId: String = "",
    val tmdbId: Int? = null,
    val updatedAt: Long = 0,
    val seasons: List<Season> = emptyList(),
    /** [KIND_SERIES], [KIND_SHOW] (TV programme) or [KIND_CARTOON]. */
    val kind: String = KIND_SERIES,
    /** Total YouTube views of all episodes. */
    val views: Long = 0,
    /** Views gained over the last week (0 until a week of counts exists). */
    val weekViews: Long = 0,
    /** Programmes with many episodes: the most watched ones (video ids), a place to start. */
    val best: List<String> = emptyList(),
    /** When new episodes usually appear (ongoing series only). */
    val airs: Airs? = null,
    /** TV programmes keep their newest episodes; this many older ones are on YouTube only. */
    val older: Int = 0,
    /** Programmes without a poster: the channel's picture, shown on the poster the app draws. */
    val logo: String? = null,
    /** Language of the episodes when not Arabic: [LANG_EN] for English cartoons. */
    val lang: String? = null,
    /** A foreign series: [AUDIO_DUBBED], [AUDIO_SUBTITLED] or [AUDIO_ORIGINAL], when its uploads say. */
    val audio: String? = null,
    /** Other names it is known by (search finds it by them). */
    val aka: List<String> = emptyList(),
    /** An old series its channel is uploading again: not "airing now". */
    val rerun: Boolean = false,
    /** One line of plain facts, for titles without an [overview]. */
    val about: String? = null,
    /** Ids of the other parts of the same work, and of its remakes. */
    val related: List<String> = emptyList(),
) {
    /** What to say about it: its story, else the facts known. */
    val story: String? get() = overview?.takeIf { it.isNotBlank() } ?: about
    /** Made outside the Arab world (Turkish, Indian...). */
    val isForeign: Boolean get() = countries.isNotEmpty() && countries.none { it in ARAB_COUNTRIES }
    /** New episodes are coming out now (not an old series uploaded again). */
    val isAiring: Boolean get() = isOngoing && !rerun
    val isShow: Boolean get() = kind == KIND_SHOW
    val isEnglish: Boolean get() = lang == LANG_EN

    /** A few episodes of a finished series (a partial upload): found by search and browsing,
     *  kept out of Home rows. New series that have just started are not fragments. */
    val isFragment: Boolean get() = kind != KIND_SHOW && !isOngoing && episodeCount in 1..FRAGMENT_EPISODES
    val episodeCount: Int get() = seasons.sumOf { it.size }

    /** False while only the series list is loaded (episodes come with its episode file). */
    val hasEpisodes: Boolean get() = seasons.all { it.episodes.size == it.size }
    val isOngoing: Boolean get() = status == STATUS_ONGOING
    val image: String? get() = poster ?: thumb

    /** The first episode's YouTube id, also before the episodes are loaded (from the thumbnail). */
    val firstVideoId: String?
        get() = allEpisodes.firstOrNull()?.episode?.v
            ?: thumb?.substringAfter("/vi/", "")?.substringBefore('/')?.takeIf { it.isNotEmpty() }

    /** All episodes in watch order, across seasons. */
    val allEpisodes: List<EpisodeRef> by lazy {
        seasons.flatMap { s -> s.episodes.mapIndexed { i, e -> EpisodeRef(s, i, e) } }
    }

    /** Where each episode is in [allEpisodes]: finding one is instant, even with 20,000. */
    private val positions: Map<String, Int> by lazy {
        HashMap<String, Int>(allEpisodes.size * 2).also { m -> allEpisodes.forEachIndexed { i, r -> m[r.episode.v] = i } }
    }

    /** The position of [videoId] in [allEpisodes], or -1. */
    fun indexOf(videoId: String): Int = positions[videoId] ?: -1

    fun episodeAfter(videoId: String): EpisodeRef? {
        val idx = indexOf(videoId)
        return if (idx >= 0 && idx + 1 < allEpisodes.size) allEpisodes[idx + 1] else null
    }

    fun find(videoId: String): EpisodeRef? = indexOf(videoId).takeIf { it >= 0 }?.let { allEpisodes[it] }

    companion object {
        const val STATUS_COMPLETE = "complete"
        const val STATUS_ONGOING = "ongoing"
        const val KIND_SERIES = "series"
        const val KIND_SHOW = "show"
        const val KIND_CARTOON = "cartoon"
        const val AUDIO_DUBBED = "dub"
        const val AUDIO_SUBTITLED = "sub"
        const val AUDIO_ORIGINAL = "orig"
        val ARAB_COUNTRIES = setOf("SY", "EG", "JO", "LB", "PS", "KW", "SA", "AE", "QA", "BH", "OM", "YE", "IQ", "MA", "TN", "DZ", "LY", "SD", "MR")
        const val LANG_EN = "en"
        const val LANG_AR = "ar"
        const val FRAGMENT_EPISODES = 4
    }
}

/**
 * Usual airing pattern: weekdays (Monday = 0 ... Sunday = 6) and time of day in UTC,
 * worked out from when the last episodes were uploaded.
 */
@Serializable
data class Airs(val days: List<Int> = emptyList(), val h: Int = 0, val m: Int = 0) {
    val daily: Boolean get() = days.size == 7

    /** The next airing after [nowEpochSeconds] (epoch seconds), or null without days. */
    fun nextAfter(nowEpochSeconds: Long): Long? {
        if (days.isEmpty()) return null
        val dayStart = Math.floorDiv(nowEpochSeconds, 86_400L) * 86_400L
        // 1970-01-01 was a Thursday (= 3 with Monday = 0).
        val today = (Math.floorDiv(nowEpochSeconds, 86_400L) + 3).mod(7)
        for (ahead in 0..7) {
            val t = dayStart + ahead * 86_400L + h * 3_600L + m * 60L
            if ((today + ahead) % 7 in days && t > nowEpochSeconds) return t
        }
        return null
    }
}

@Serializable
data class Season(
    val n: Int = 1,
    val playlistId: String? = null,
    val episodes: List<Episode> = emptyList(),
    /** Episode count, in the series list where the episodes themselves aren't included. */
    @SerialName("c") val count: Int = 0,
    /** How many episodes the season has (elCinema / TMDB), when known; 0 if not. */
    val total: Int = 0,
    /** Episode numbers that aren't on YouTube ("12-15, 20"), when some are missing. */
    val missing: String? = null,
    /** The first episode there is, when the season doesn't start at 1 (0 when it does). */
    val first: Int = 0,
) {
    /** Number of episodes, whether or not they are loaded. */
    val size: Int get() = if (episodes.isEmpty()) count else episodes.size
}

/** One episode file: the seasons (with episodes) of the series in it, for one full catalog. */
@Serializable
data class EpisodeShard(val base: String = "", val series: Map<String, List<Season>> = emptyMap()) {
    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        fun parseCbor(bytes: ByteArray): EpisodeShard = Catalog.cbor.decodeFromByteArray(serializer(), bytes)

        /** Which episode file a series is in: "s8b038f5795" -> "8b" (as the catalog job writes them). */
        fun of(seriesId: String): String = seriesId.substring(1, 3)
    }
}

/** About an actor or director (from elCinema): only what is known. Dates are "1940-05-17" or "1940". */
@Serializable
data class PersonInfo(
    val bio: String? = null,
    val born: String? = null,
    val died: String? = null,
    val country: String? = null,
    val nick: String? = null,
) {
    /** Age on [today] ("2026-12-03"), or at death; null without a birth year. Exact when both full dates are known. */
    fun age(today: String): Int? {
        val b = born?.take(4)?.toIntOrNull() ?: return null
        val end = died ?: today
        val e = end.take(4).toIntOrNull() ?: return null
        val beforeBirthday = born.length == 10 && end.length == 10 && end.substring(5) < born.substring(5)
        return (e - b - if (beforeBirthday) 1 else 0).takeIf { it in 1..120 }
    }

    val isEmpty: Boolean get() = bio == null && born == null && died == null && country == null && nick == null
}

/** One people file (people/<shard>.cbor.gz): name -> what is known about them. */
@Serializable
data class PeopleShard(val people: Map<String, PersonInfo> = emptyMap()) {
    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        fun parseCbor(bytes: ByteArray): PeopleShard = Catalog.cbor.decodeFromByteArray(serializer(), bytes)

        /** Which people file a name is in: the first 2 hex digits of its MD5 (as the catalog job writes them). */
        fun of(name: String): String {
            val b = java.security.MessageDigest.getInstance("MD5").digest(name.toByteArray(Charsets.UTF_8))[0].toInt() and 0xff
            return "%02x".format(b)
        }
    }
}

@Serializable
data class Episode(
    /** YouTube video id. */
    val v: String,
    /** Episode number. */
    val n: Int = 0,
    /** Duration in seconds (0 = unknown). */
    val d: Int = 0,
    /** Publish time, epoch seconds. */
    val p: Long = 0,
    /** 1 = the channel disabled embedding; must be opened in the YouTube app. */
    @SerialName("x") val notEmbeddable: Int = 0,
    /** Episode title (from elCinema), if known. */
    @SerialName("t") val title: String? = null,
    /** Short episode summary (from elCinema), if known. */
    @SerialName("s") val summary: String? = null,
    /** Other uploads of this episode (other channels), played if this one is removed or blocked. */
    @SerialName("a") val alternates: List<String> = emptyList(),
    /** Parts to offer skipping, from the video's description: [start, end, kind] (kind 0 = opening
     *  titles, 1 = recap of the previous episode). */
    @SerialName("k") val skips: List<List<Int>> = emptyList(),
    /** Where the end credits start (seconds; 0 = unknown). */
    @SerialName("cr") val creditsAt: Int = 0,
    /** Chapter starts (seconds), for marks on the time bar. */
    @SerialName("ch") val chapters: List<Int> = emptyList(),
) {
    val embeddable: Boolean get() = notEmbeddable == 0

    /** "Title — story", from what is known about the episode (null if nothing). */
    fun about(): String? = listOfNotNull(title?.takeIf { it.isNotBlank() }, summary?.takeIf { it.isNotBlank() })
        .joinToString(" — ").ifBlank { null }

    /** The skippable part playing at [second], if any. */
    fun skipAt(second: Int): Skip? = skips.firstOrNull { it.size >= 3 && second >= it[0] && second < it[1] - 2 }
        ?.let { Skip(it[1], if (it[2] == 1) Skip.Kind.RECAP else Skip.Kind.INTRO) }
}

/** A part of an episode that can be skipped, and where it ends. */
data class Skip(val end: Int, val kind: Kind) {
    enum class Kind { INTRO, RECAP }
}

/** An episode plus where it sits inside its series. */
data class EpisodeRef(val season: Season, val indexInSeason: Int, val episode: Episode)
