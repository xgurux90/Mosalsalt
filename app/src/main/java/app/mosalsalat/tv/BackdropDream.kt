package app.mosalsalat.tv

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.res.ResourcesCompat
import app.mosalsalat.data.Settings
import app.mosalsalat.data.Weather
import java.util.Date
import java.util.Locale
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Series
import app.mosalsalat.ui.tv.backdropsOf
import coil3.load

/**
 * Screensaver: slowly zooming artwork of the series in My List (and featured
 * titles), with the title and the time.
 */
class BackdropDream : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var images: List<ImageView>
    private lateinit var title: TextView
    private lateinit var meta: TextView
    private lateinit var date: TextView
    private lateinit var weather: TextView
    private var items: List<Series> = emptyList()
    private var index = 0
    private var front = 0

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val font = runCatching { ResourcesCompat.getFont(this, R.font.ibm_plex_arabic_bold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        images = List(2) {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0f
                root.addView(this, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        }
        root.addView(FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x22000000, 0xCC000000.toInt()))
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(56), 0, dp(56), dp(40))
        }
        title = TextView(this).apply { setTextColor(Color.WHITE); textSize = 34f; typeface = font }
        meta = TextView(this).apply { setTextColor(0xFFF3C76A.toInt()); textSize = 18f; typeface = font }
        text.addView(title)
        text.addView(meta)
        root.addView(text, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        // Top corner: the time, the date (with the Hijri date in Arabic) and the weather.
        val corner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(56), dp(32), dp(56), 0)
        }
        corner.addView(TextClock(this).apply {
            setTextColor(Color.WHITE); textSize = 44f; typeface = font
            setShadowLayer(12f, 0f, 2f, 0x99000000.toInt())
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END })
        date = TextView(this).apply {
            setTextColor(0xE6FFFFFF.toInt()); textSize = 18f; typeface = font
            setShadowLayer(10f, 0f, 2f, 0x99000000.toInt())
        }
        corner.addView(date, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END })
        weather = TextView(this).apply {
            setTextColor(0xFFF3C76A.toInt()); textSize = 22f; typeface = font
            setShadowLayer(10f, 0f, 2f, 0x99000000.toInt())
            setPadding(0, dp(6), 0, 0)
        }
        corner.addView(weather, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END })
        root.addView(corner, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END))
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        items = buildItems()
        index = 0
        showNext()
        updateDate()
        updateWeather()
    }

    private val locale: Locale
        get() = AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()

    /** "الثلاثاء 1 ديسمبر · 10 جمادى الآخرة 1448" (the Hijri date in Arabic, Android 7+); refreshed every minute. */
    private fun updateDate() {
        val now = Date()
        val gregorian = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now)
        val hijri = if (locale.language == "ar" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                android.icu.text.DateFormat.getInstanceForSkeleton("dMMMMy", android.icu.util.ULocale("ar@calendar=islamic-umalqura")).format(now)
            }.getOrNull()
        } else null
        date.text = listOfNotNull(gregorian, hijri).joinToString("  ·  ")
        handler.postDelayed(::updateDate, 60_000)
    }

    /** The weather in the chosen capital (Settings), refreshed every 30 minutes. */
    private fun updateWeather() {
        val container = (application as MosalsalatApp).container
        val city = container.settings.weatherCity
        val coords = Settings.WEATHER_CITIES[city]
        if (coords == null) {
            weather.text = ""
            return
        }
        val name = runCatching {
            Locale.Builder().setRegion(city).build().getDisplayCountry(locale)
        }.getOrDefault(city)
        Thread {
            val now = Weather.fetch(container.http, coords.first, coords.second)
            handler.post { weather.text = now?.let { "${it.symbol}  ${it.celsius}°  $name" } ?: "" }
        }.start()
        handler.postDelayed(::updateWeather, 30 * 60_000L)
    }

    /** Series for the slideshow: My List and recently watched first, then featured titles. */
    private fun buildItems(): List<Series> {
        val container = (application as MosalsalatApp).container
        val catalog = container.catalog.state.value.index ?: return emptyList()
        val user = container.userData.data.value
        val mine = (user.myList.keys + user.lastWatched.keys).mapNotNull { catalog.byId[it] }
        val featured = Discover.featured(catalog.catalog.series.filter { it.backdrop != null }, System.currentTimeMillis() / 1000, 20)
        return (mine + featured).distinctBy { it.id }.shuffled()
    }

    override fun onDreamingStopped() {
        handler.removeCallbacksAndMessages(null)
        super.onDreamingStopped()
    }

    private fun showNext() {
        if (items.isEmpty()) {
            // The catalog may still be loading (e.g. right after the TV starts): try again shortly.
            title.text = getString(R.string.app_name)
            items = buildItems()
            if (items.isEmpty()) {
                handler.postDelayed(::showNext, 3_000)
                return
            }
        }
        val s = items[index % items.size]
        index++
        val incoming = images[1 - front]
        val outgoing = images[front]
        front = 1 - front
        incoming.scaleX = 1f
        incoming.scaleY = 1f
        loadFirstWorking(incoming, backdropsOf(s), 0) {
            incoming.animate().alpha(1f).setDuration(1500).start()
            incoming.animate().scaleX(1.12f).scaleY(1.12f).setDuration(SLIDE_MS + 2000).start()
            outgoing.animate().alpha(0f).setDuration(1500).start()
            title.text = s.title
            meta.text = listOfNotNull(s.year?.let { app.mosalsalat.ui.withDigits(it.toString(), app.mosalsalat.ui.zeroDigit(resources.configuration.locales[0])) }, s.titleEn).joinToString("  •  ")
        }
        handler.postDelayed(::showNext, SLIDE_MS)
    }

    /** Tries each URL in turn; YouTube's small grey "no image" stand-in counts as missing. */
    private fun loadFirstWorking(view: ImageView, urls: List<String>, i: Int, onReady: () -> Unit) {
        if (i > urls.lastIndex) return
        view.load(urls[i]) {
            listener(
                onError = { _, _ -> loadFirstWorking(view, urls, i + 1, onReady) },
                onSuccess = { _, result ->
                    if (result.image.width in 1..130 && i < urls.lastIndex) loadFirstWorking(view, urls, i + 1, onReady)
                    else onReady()
                },
            )
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val SLIDE_MS = 12_000L
    }
}
