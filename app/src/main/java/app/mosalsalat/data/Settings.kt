package app.mosalsalat.data

import android.content.Context
import androidx.core.content.edit
import app.mosalsalat.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small key/value preferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var catalogUrlOverride: String
        get() = prefs.getString("catalog_url", "") ?: ""
        set(v) = prefs.edit { putString("catalog_url", v.trim()) }

    val catalogUrl: String
        get() = catalogUrlOverride.ifBlank { BuildConfig.CATALOG_URL }

    var githubToken: String
        get() = prefs.getString("github_token", "") ?: ""
        set(v) = prefs.edit { putString("github_token", v.trim()) }

    var catalogEtag: String?
        get() = prefs.getString("catalog_etag", null)
        set(v) = prefs.edit { putString("catalog_etag", v) }

    var catalogFetchedAt: Long
        get() = prefs.getLong("catalog_fetched_at", 0)
        set(v) = prefs.edit { putLong("catalog_fetched_at", v) }

    var autoplayNext: Boolean
        get() = prefs.getBoolean("autoplay_next", true)
        set(v) = prefs.edit { putBoolean("autoplay_next", v) }

    var notifyNewEpisodes: Boolean
        get() = prefs.getBoolean("notify_new", true)
        set(v) = prefs.edit { putBoolean("notify_new", v) }

    var showTvHint: Boolean
        get() = prefs.getBoolean("show_tv_hint", true)
        set(v) = prefs.edit { putBoolean("show_tv_hint", v) }

    var localeInitialized: Boolean
        get() = prefs.getBoolean("locale_init", false)
        set(v) = prefs.edit { putBoolean("locale_init", v) }

    private val _theme = MutableStateFlow(prefs.getString("theme", THEME_GOLD) ?: THEME_GOLD)

    /** One of [THEME_GOLD], [THEME_BLACK], [THEME_DYNAMIC]. */
    val theme: StateFlow<String> = _theme.asStateFlow()

    fun setTheme(value: String) {
        prefs.edit { putString("theme", value) }
        _theme.value = value
    }

    /** Seconds to skip at the start of each episode of a series (0 = no intro set). */
    fun introSeconds(seriesId: String): Int = prefs.getInt("intro_$seriesId", 0)

    fun setIntroSeconds(seriesId: String, seconds: Int) = prefs.edit { putInt("intro_$seriesId", seconds) }

    var playbackSpeed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit { putFloat("speed", v) }

    /** TV: open episodes in the YouTube app instead of the built-in player (smoother on slow TVs). */
    var tvUseYouTubeApp: Boolean
        get() = prefs.getBoolean("tv_youtube_app", false)
        set(v) = prefs.edit { putBoolean("tv_youtube_app", v) }

    /** The dedication page is shown once by itself, then from Settings. */
    var dedicationShown: Boolean
        get() = prefs.getBoolean("dedication_shown", false)
        set(v) = prefs.edit { putBoolean("dedication_shown", v) }

        var askedNotificationPermission: Boolean
        get() = prefs.getBoolean("asked_notif", false)
        set(v) = prefs.edit { putBoolean("asked_notif", v) }

    companion object {
        const val THEME_GOLD = "gold"
        const val THEME_BLACK = "black"
        const val THEME_DYNAMIC = "dynamic"
        const val THEME_CREAM = "cream"
    }
}
