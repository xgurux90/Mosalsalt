package app.mosalsalat.ui

import androidx.compose.ui.platform.LocalResources
import androidx.annotation.PluralsRes
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.core.os.ConfigurationCompat
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import java.util.Locale

/** Syria, Egypt and Jordan: the app's home countries by default. */
val DEFAULT_COUNTRIES = listOf("SY", "EG", "JO")

object Labels {
    /** Countries with their own home rows and filter chips, in this order (Settings). */
    var favouriteCountries by mutableStateOf(DEFAULT_COUNTRIES)

    /** Countries that can be chosen for home rows. */
    val allCountries = listOf("SY", "EG", "JO", "LB", "KW", "SA", "AE", "IQ", "MA", "TN", "DZ")

    /** Genres chosen as favourites: their home rows come first. */
    var favouriteGenres by mutableStateOf(emptyList<String>())

    /** Genres offered at first start. */
    val setupGenres = listOf("social", "comedy", "history", "bedouin", "shami", "saidi", "crime", "romance", "action", "family")

    private val genres = mapOf(
        "drama" to R.string.genre_drama, "comedy" to R.string.genre_comedy, "history" to R.string.genre_history,
        "bedouin" to R.string.genre_bedouin, "shami" to R.string.genre_shami, "romance" to R.string.genre_romance,
        "crime" to R.string.genre_crime, "action" to R.string.genre_action, "horror" to R.string.genre_horror,
        "religious" to R.string.genre_religious, "kids" to R.string.genre_kids, "social" to R.string.genre_social,
        "saidi" to R.string.genre_saidi, "political" to R.string.genre_political, "family" to R.string.genre_family,
        "mystery" to R.string.genre_mystery, "war" to R.string.genre_war, "fantasy" to R.string.genre_fantasy,
        "animation" to R.string.genre_animation, "documentary" to R.string.genre_documentary,
        "reality" to R.string.genre_reality, "soap" to R.string.genre_drama,
        "talk" to R.string.genre_talk, "cooking" to R.string.genre_cooking, "fawazir" to R.string.genre_fawazir,
        "competition" to R.string.genre_competition, "sports" to R.string.genre_sports,
        "kidsshow" to R.string.genre_kidsshow,
        "music" to R.string.genre_music, "theatre" to R.string.genre_theatre, "health" to R.string.genre_health,
        "education" to R.string.genre_education, "morning" to R.string.genre_morning, "variety" to R.string.genre_variety,
    )

    /** Section tabs, in order. */
    val kinds = listOf(Series.KIND_SERIES, Series.KIND_SHOW, Series.KIND_CARTOON)

    @StringRes
    fun kindRes(kind: String): Int = when (kind) {
        Series.KIND_SHOW -> R.string.tab_shows
        Series.KIND_CARTOON -> R.string.tab_cartoons
        else -> R.string.tab_series
    }

    @StringRes
    fun genreRes(key: String): Int? = genres[key]

    @StringRes
    fun sortRes(order: SortOrder): Int = when (order) {
        SortOrder.RECENT -> R.string.sort_recent
        SortOrder.NEWEST_YEAR -> R.string.sort_newest
        SortOrder.OLDEST_YEAR -> R.string.sort_oldest
        SortOrder.RATING -> R.string.sort_rating
        SortOrder.TITLE -> R.string.sort_title
        SortOrder.EPISODES -> R.string.sort_episodes
    }
}

@Composable
fun currentLocale(): Locale =
    ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()

@Composable
fun genreLabel(key: String): String = Labels.genreRes(key)?.let { stringResource(it) } ?: key

@Composable
fun countryLabel(code: String): String {
    val locale = currentLocale()
    val name = runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }.getOrDefault("")
    return name.ifBlank { code }
}

@Composable
fun statusLabel(status: String): String =
    stringResource(if (status == Series.STATUS_ONGOING) R.string.status_ongoing else R.string.status_complete)

/** "Dubbed" / "Subtitled" / "Original language", or null when the uploads don't say. */
@Composable
fun audioLabel(audio: String?): String? = when (audio) {
    Series.AUDIO_DUBBED -> stringResource(R.string.audio_dubbed)
    Series.AUDIO_SUBTITLED -> stringResource(R.string.audio_subtitled)
    Series.AUDIO_ORIGINAL -> stringResource(R.string.audio_original)
    else -> null
}

/** Being uploaded, complete, or an old series uploaded again. */
@Composable
fun statusLabel(series: Series): String =
    if (series.rerun && series.isOngoing) stringResource(R.string.status_rerun) else statusLabel(series.status)

@Composable
fun decadeLabel(decade: Int): String = stringResource(R.string.decade_label, decade, decade + 9)

fun relativeTime(epochMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(epochMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/** "2017 • سوريا • 30 حلقة" */
@Composable
fun seriesMeta(series: Series): String {
    val parts = mutableListOf<String>()
    if (series.kind != Series.KIND_SERIES) parts += stringResource(Labels.kindRes(series.kind))
    series.year?.let { parts += localNumber(it) }
    series.countries.take(2).forEach { parts += countryLabel(it) }
    audioLabel(series.audio)?.let { parts += it }
    parts += plural(R.plurals.episodes_count, series.episodeCount, series.episodeCount)
    return parts.joinToString(" • ")
}

/** A counted phrase in the right plural form ("حلقة واحدة", "حلقتان", "3 حلقات", "11 حلقة"...). */
@Composable
fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String {
    return LocalResources.current.getQuantityString(id, count, *args)
}
