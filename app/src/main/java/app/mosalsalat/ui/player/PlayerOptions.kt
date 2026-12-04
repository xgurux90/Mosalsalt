package app.mosalsalat.ui.player

import android.content.Context
import android.view.ViewGroup
import androidx.webkit.WebViewCompat
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.tv.findWebView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions

/** Turns YouTube's captions on in the chosen language (only where the video has them). */
fun IFramePlayerOptions.Builder.captions(settings: Settings): IFramePlayerOptions.Builder {
    val lang = settings.subtitles
    return if (lang == Settings.SUBS_OFF) this else ccLoadPolicy(1).langPref(lang)
}

/**
 * Subtitles set to Off: YouTube can still show captions by itself (when the uploader turned
 * them on by default, or from the viewer's own YouTube choice). This removes them from the
 * player each time a video starts, so Off really means off.
 */
object Captions {
    private const val OFF_JS =
        "try{player.unloadModule('captions');player.unloadModule('cc');}catch(e){}"

    private fun onJs(lang: String) =
        "try{player.loadModule('captions');player.setOption('captions','track',{'languageCode':'$lang'});}catch(e){}"

    /**
     * A video started. [override]: this episode's choice from the player's CC button
     * (null = the Settings choice, which YouTube already follows when it is on).
     */
    fun onPlaying(root: ViewGroup, settings: Settings, override: Boolean?) {
        val fromSettings = settings.subtitles != Settings.SUBS_OFF
        when {
            override == null && fromSettings -> return
            override ?: fromSettings -> set(root, true, settings)
            else -> set(root, false, settings)
        }
    }

    /** Shows or hides YouTube's captions now (shown in the Settings language, else Arabic). */
    fun set(root: ViewGroup, on: Boolean, settings: Settings) {
        val web = root.findWebView() ?: return
        val js = if (on) onJs(settings.subtitles.takeIf { it != Settings.SUBS_OFF } ?: "ar") else OFF_JS
        web.evaluateJavascript(js, null)
        // The captions module can load a moment after playback starts: once more shortly after.
        web.postDelayed({ web.evaluateJavascript(js, null) }, 1_500)
    }
}

/** The device's WebView, which runs YouTube's player inside the app. */
object WebViewInfo {
    /** Chromium major version below which YouTube's embedded player is unreliable. */
    const val MIN_MAJOR = 80

    /** e.g. ("Android System WebView", 74), or null if there is no WebView at all. */
    fun current(context: Context): Pair<String, Int>? = runCatching {
        val pkg = WebViewCompat.getCurrentWebViewPackage(context) ?: return null
        val label = pkg.applicationInfo?.loadLabel(context.packageManager)?.toString() ?: pkg.packageName
        val major = pkg.versionName?.substringBefore('.')?.toIntOrNull() ?: 0
        label to major
    }.getOrNull()

    fun isOld(context: Context): Boolean = current(context)?.let { it.second in 1 until MIN_MAJOR } ?: true
}
