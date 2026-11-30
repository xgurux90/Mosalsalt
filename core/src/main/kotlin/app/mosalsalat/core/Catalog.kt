package app.mosalsalat.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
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
) {
    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        fun parse(text: String): Catalog = json.decodeFromString(serializer(), text)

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
) {
    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        fun parse(input: InputStream): CatalogDelta = Catalog.json.decodeFromStream(serializer(), input)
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
    )
}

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
    /** When new episodes usually appear (ongoing series only). */
    val airs: Airs? = null,
) {
    val isShow: Boolean get() = kind == KIND_SHOW
    val episodeCount: Int get() = seasons.sumOf { it.episodes.size }
    val isOngoing: Boolean get() = status == STATUS_ONGOING
    val image: String? get() = poster ?: thumb

    /** All episodes in watch order, across seasons. */
    val allEpisodes: List<EpisodeRef> by lazy {
        seasons.flatMap { s -> s.episodes.mapIndexed { i, e -> EpisodeRef(s, i, e) } }
    }

    fun episodeAfter(videoId: String): EpisodeRef? {
        val all = allEpisodes
        val idx = all.indexOfFirst { it.episode.v == videoId }
        return if (idx >= 0 && idx + 1 < all.size) all[idx + 1] else null
    }

    fun find(videoId: String): EpisodeRef? = allEpisodes.firstOrNull { it.episode.v == videoId }

    companion object {
        const val STATUS_COMPLETE = "complete"
        const val STATUS_ONGOING = "ongoing"
        const val KIND_SERIES = "series"
        const val KIND_SHOW = "show"
        const val KIND_CARTOON = "cartoon"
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
)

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
) {
    val embeddable: Boolean get() = notEmbeddable == 0
}

/** An episode plus where it sits inside its series. */
data class EpisodeRef(val season: Season, val indexInSeason: Int, val episode: Episode)
