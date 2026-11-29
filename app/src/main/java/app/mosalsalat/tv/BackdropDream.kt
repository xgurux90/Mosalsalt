package app.mosalsalat.tv

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import androidx.core.content.res.ResourcesCompat
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Series
import app.mosalsalat.ui.tv.backdropsOf
import coil.load

/**
 * Screensaver: slowly zooming artwork of the series in My List (and featured
 * titles), with the title and the time.
 */
class BackdropDream : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var images: List<ImageView>
    private lateinit var title: TextView
    private lateinit var meta: TextView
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
        root.addView(TextClock(this).apply {
            setTextColor(Color.WHITE); textSize = 28f; typeface = font
            setPadding(dp(56), dp(32), dp(56), 0)
        }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END))
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        items = buildItems()
        index = 0
        showNext()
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
            meta.text = listOfNotNull(s.year?.toString(), s.titleEn).joinToString("  •  ")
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
                    if (result.drawable.intrinsicWidth in 1..130 && i < urls.lastIndex) loadFirstWorking(view, urls, i + 1, onReady)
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
