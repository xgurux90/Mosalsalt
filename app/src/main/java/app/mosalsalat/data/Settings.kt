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

    /** Small TVs (1–2 GB): on by itself. */
    private val lowMemory = app.mosalsalat.util.DeviceClass.lowMemory(context)

    /** TV light mode: no muted previews or moving artwork, less picture memory. */
    var tvLight: Boolean
        get() = prefs.getBoolean("tv_light", lowMemory)
        set(v) = prefs.edit { putBoolean("tv_light", v) }

    var catalogUrlOverride: String
        get() = prefs.getString("catalog_url", "") ?: ""
        set(v) = prefs.edit { putString("catalog_url", v.trim()) }

    val catalogUrl: String
        get() = catalogUrlOverride.ifBlank { BuildConfig.CATALOG_URL }


    var catalogEtag: String?
        get() = prefs.getString("catalog_etag", null)
        set(v) = prefs.edit { putString("catalog_etag", v) }

    var indexEtag: String?
        get() = prefs.getString("index_etag", null)
        set(v) = prefs.edit { putString("index_etag", v) }

    var deltaEtag: String?
        get() = prefs.getString("delta_etag", null)
        set(v) = prefs.edit { putString("delta_etag", v) }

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

    private val _theme = MutableStateFlow(normalizeTheme(prefs.getString("theme", null)))

    /** One of [THEME_VELVET], [THEME_MAJLIS], [THEME_PAPER], [THEME_BLACK], [THEME_DYNAMIC], [THEME_AUTO]. */
    val theme: StateFlow<String> = _theme.asStateFlow()

    fun setTheme(value: String) {
        prefs.edit { putString("theme", value) }
        _theme.value = value
    }

    /** Seconds to skip at the start of each episode of a series (0 = no intro set). */
    fun introSeconds(seriesId: String): Int = prefs.getInt("intro_$seriesId", 0)

    fun setIntroSeconds(seriesId: String, seconds: Int) = prefs.edit { putInt("intro_$seriesId", seconds) }

    /** The one speed of older versions (now kept per series, see UserData.speeds). */
    var playbackSpeed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit { putFloat("speed", v) }

    /** The velvet curtain between a series and its player. */
    var curtain: Boolean
        get() = prefs.getBoolean("curtain", true)
        set(v) = prefs.edit { putBoolean("curtain", v) }

    /** TV: open episodes in the YouTube app instead of the built-in player (smoother on slow TVs). */
    var tvUseYouTubeApp: Boolean
        get() = prefs.getBoolean("tv_youtube_app", false)
        set(v) = prefs.edit { putBoolean("tv_youtube_app", v) }

    /** TV: a focused card's first episode plays muted behind Home after 2 seconds. */
    var tvPreviews: Boolean
        get() = prefs.getBoolean("tv_previews", !tvLight)
        set(v) = prefs.edit { putBoolean("tv_previews", v) }

    /** TV screensaver weather: a country code from [WEATHER_CITIES] (its capital), or "off". Default: the first home country. */
    var weatherCity: String
        get() = prefs.getString("weather_city", null) ?: homeCountries.firstOrNull()?.takeIf { it in WEATHER_CITIES } ?: "off"
        set(v) = prefs.edit { putString("weather_city", v) }

    /** The dedication page is shown once by itself, then from Settings. */
    var dedicationShown: Boolean
        get() = prefs.getBoolean("dedication_shown", false)
        set(v) = prefs.edit { putBoolean("dedication_shown", v) }

    /** Subtitles: [SUBS_OFF], "ar" or "en" (YouTube's captions, where the video has them). */
    var subtitles: String
        get() = prefs.getString("subtitles", SUBS_OFF) ?: SUBS_OFF
        set(v) { prefs.edit { putString("subtitles", v) }; _playerConfig.value++ }

    /** TV: the highest video quality the built-in player may pick (480 / 720 / 1080). */
    var tvMaxHeight: Int
        get() = prefs.getInt("tv_max_height", 1080)
        set(v) { prefs.edit { putInt("tv_max_height", v) }; _playerConfig.value++ }

    private val _playerConfig = MutableStateFlow(0)

    /** Changes whenever a setting that the (TV) player is created with changes. */
    val playerConfig: StateFlow<Int> = _playerConfig.asStateFlow()

    /** The TV's WebView was checked once (and the YouTube app chosen if it is too old). */
    var webViewChecked: Boolean
        get() = prefs.getBoolean("webview_checked", false)
        set(v) = prefs.edit { putBoolean("webview_checked", v) }

    /**
     * Parent PIN (4 digits) needed to leave a kids profile. Only a salted hash is kept, in its own
     * file that Android's backups leave out (res/xml/backup_rules.xml), so the PIN can't be read
     * from the settings or a backup.
     */
    private val lock = context.getSharedPreferences(ParentPin.FILE, Context.MODE_PRIVATE)

    init {
        // Subtitles start off for everyone once (YouTube used to turn captions on by itself);
        // anyone can choose Arabic or English again in Settings.
        if (!prefs.getBoolean("subs_reset_1", false)) {
            prefs.edit { putString("subtitles", SUBS_OFF); putBoolean("subs_reset_1", true) }
        }
        // Older versions kept the PIN itself with the other settings.
        prefs.getString("parent_pin", null)?.let { old ->
            if (old.isNotEmpty()) setParentPin(old)
            prefs.edit { remove("parent_pin") }
        }
    }

    val hasParentPin: Boolean get() = lock.contains("hash")

    /** Sets the parent PIN; an empty one removes it. */
    fun setParentPin(pin: String) = lock.edit {
        if (pin.isEmpty()) { remove("hash"); remove("salt") } else {
            val salt = ParentPin.newSalt()
            putString("salt", salt)
            putString("hash", ParentPin.hash(pin, salt))
        }
    }

    /** True if [entered] is the parent PIN (or no PIN is set). */
    fun checkParentPin(entered: String): Boolean {
        val hash = lock.getString("hash", null) ?: return true
        val salt = lock.getString("salt", null) ?: return false
        return java.security.MessageDigest.isEqual(ParentPin.hash(entered, salt).toByteArray(), hash.toByteArray())
    }

    /** Countries with their own home rows (comma-separated codes). */
    var homeCountries: List<String>
        get() = (prefs.getString("home_countries", null) ?: "SY,EG,JO").split(',').filter { it.length == 2 }
        set(v) {
            prefs.edit { putString("home_countries", v.joinToString(",")) }
            app.mosalsalat.ui.Labels.favouriteCountries = v
        }

    /** Order of the parts of Home (Settings > Arrange Home); empty = the default order. */
    var homeOrder: List<String>
        get() = (prefs.getString("home_order", "") ?: "").split(',').filter { it.isNotBlank() }
        set(v) {
            prefs.edit { putString("home_order", v.joinToString(",")) }
            app.mosalsalat.ui.home.HomeSections.order = app.mosalsalat.ui.home.HomeSections.ordered(v)
        }

    /** Parts of Home the user hid. */
    var homeHidden: Set<String>
        get() = (prefs.getString("home_hidden", "") ?: "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) {
            prefs.edit { putString("home_hidden", v.joinToString(",")) }
            app.mosalsalat.ui.home.HomeSections.hidden = v
        }

    /** Genres whose home rows come first (chosen at first start or in Settings). */
    var favouriteGenres: List<String>
        get() = (prefs.getString("fav_genres", "") ?: "").split(',').filter { it.isNotBlank() }
        set(v) {
            prefs.edit { putString("fav_genres", v.joinToString(",")) }
            app.mosalsalat.ui.Labels.favouriteGenres = v
        }

    /** The first-start choice of countries and genres was shown (or skipped). */
    var setupDone: Boolean
        get() = prefs.getBoolean("setup_done", false)
        set(v) = prefs.edit { putBoolean("setup_done", v) }

    private val _textScale = MutableStateFlow(prefs.getFloat("text_scale", 1f))

    /** Text size on top of the system font size: 1 = normal (TEXT_SCALES). Per device. */
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    fun setTextScale(v: Float) {
        prefs.edit { putFloat("text_scale", v) }
        _textScale.value = v
    }

    private val _dataSaver = MutableStateFlow(prefs.getString("data_saver", DataSaver.AUTO) ?: DataSaver.AUTO)

    /** [DataSaver.AUTO] (on mobile data), [DataSaver.ALWAYS] or [DataSaver.OFF]. */
    val dataSaver: StateFlow<String> = _dataSaver.asStateFlow()

    fun setDataSaver(v: String) {
        prefs.edit { putString("data_saver", v) }
        _dataSaver.value = v
    }

    /** The web page that opens shared series in the app answers (asked once a day; see ShareLinks). */
    var sharePageReady: Boolean
        get() = prefs.getBoolean("share_page", false)
        set(v) = prefs.edit { putBoolean("share_page", v); putLong("share_page_at", System.currentTimeMillis()) }
    val sharePageCheckDue: Boolean get() = System.currentTimeMillis() - prefs.getLong("share_page_at", 0) > 86_400_000L

    /** How My List is sorted (a MyListSort name). */
    var myListSort: String
        get() = prefs.getString("mylist_sort", null).orEmpty()
        set(v) = prefs.edit { putString("mylist_sort", v) }

    var askedNotificationPermission: Boolean
        get() = prefs.getBoolean("asked_notif", false)
        set(v) = prefs.edit { putBoolean("asked_notif", v) }

    companion object {
        /** Deep wine and rose gold (the default). */
        const val THEME_VELVET = "velvet"
        /** Warm brown, saffron and turquoise. */
        const val THEME_MAJLIS = "majlis"
        /** Light: ink on paper with a vermilion accent (phones only). */
        const val THEME_PAPER = "paper"
        const val THEME_BLACK = "black"
        const val THEME_DYNAMIC = "dynamic"
        /** Follows the phone: Paper in light mode, Velvet in dark mode. */
        const val THEME_AUTO = "auto"

        /** Saved choices from older versions: dark gold is now Majlis, cream is now Paper. */
        fun normalizeTheme(saved: String?): String = when (saved) {
            "gold" -> THEME_MAJLIS
            "cream" -> THEME_PAPER
            THEME_VELVET, THEME_MAJLIS, THEME_PAPER, THEME_BLACK, THEME_DYNAMIC, THEME_AUTO -> saved
            else -> THEME_VELVET
        }
        const val SUBS_OFF = "off"
        val TEXT_SCALES = listOf(1f, 1.15f, 1.3f)

        /** Capitals for the screensaver's weather: country code -> latitude, longitude. */
        val WEATHER_CITIES = linkedMapOf(
            "SY" to (33.51 to 36.29), "EG" to (30.04 to 31.24), "JO" to (31.95 to 35.93),
            "LB" to (33.89 to 35.50), "KW" to (29.37 to 47.98), "SA" to (24.71 to 46.68),
            "AE" to (25.20 to 55.27), "IQ" to (33.31 to 44.36), "MA" to (34.02 to -6.84),
        )
    }
}

internal object ParentPin {
    const val FILE = "parent_lock"

    fun newSalt(): String = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.toHex()

    /** PBKDF2 (slow on purpose: guessing every 4-digit PIN takes a while, not an instant). */
    fun hash(pin: String, salt: String): String {
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt.toByteArray(), 10_000, 256)
        return javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded.toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
