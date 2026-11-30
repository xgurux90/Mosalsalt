package app.mosalsalat.ui.player

import android.content.Context
import androidx.webkit.WebViewCompat
import app.mosalsalat.data.Settings
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions

/** Turns YouTube's captions on in the chosen language (only where the video has them). */
fun IFramePlayerOptions.Builder.captions(settings: Settings): IFramePlayerOptions.Builder {
    val lang = settings.subtitles
    return if (lang == Settings.SUBS_OFF) this else ccLoadPolicy(1).langPref(lang)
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
