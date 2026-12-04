package app.mosalsalat.ui.tv

import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Makes YouTube's embedded player choose H.264 video on the TV.
 *
 * Inside an app, YouTube plays through the WebView and usually picks VP9 or AV1,
 * which many TVs (especially older ones) can't decode in hardware: the processor
 * decodes in software and playback stutters or hangs. Every TV decodes H.264 in
 * hardware. A small script, run in YouTube's frame before its player starts,
 * tells the player that VP9 / AV1 (and sizes above the chosen quality or more than
 * [MAX_FPS] frames per second) aren't supported, so it picks H.264 instead —
 * the same idea as the "h264ify" browser extension.
 *
 * Needs a WebView that supports document-start scripts (roughly 2021+); on older
 * ones nothing changes.
 */
object TvCodecs {
    private const val TAG = "TvCodecs"
    private const val MAX_FPS = 30
    private val YOUTUBE_ORIGINS = setOf(
        "https://www.youtube.com", "https://youtube.com", "https://m.youtube.com", "https://www.youtube-nocookie.com",
    )

    private fun script(maxHeight: Int) = """
        (function () {
          var MAX_H = $maxHeight, MAX_FPS = $MAX_FPS;
          function blocked(type) {
            if (typeof type !== 'string') return false;
            var t = type.toLowerCase();
            if (t.indexOf('video/') !== 0) return false;
            if (/vp0?9|av01|av1|vp8/.test(t)) return true;
            var h = /height=(\d+)/.exec(t);
            if (h && +h[1] > MAX_H) return true;
            var w = /width=(\d+)/.exec(t);
            if (w && +w[1] > Math.round(MAX_H * 16 / 9) + 8) return true;
            var f = /framerate=(\d+)/.exec(t);
            if (f && +f[1] > MAX_FPS) return true;
            return false;
          }
          ['MediaSource', 'ManagedMediaSource', 'WebKitMediaSource'].forEach(function (name) {
            var MS = window[name];
            if (MS && MS.isTypeSupported) {
              var orig = MS.isTypeSupported.bind(MS);
              MS.isTypeSupported = function (type) { return blocked(type) ? false : orig(type); };
            }
          });
          var canPlay = HTMLMediaElement.prototype.canPlayType;
          HTMLMediaElement.prototype.canPlayType = function (type) {
            return blocked(type) ? '' : canPlay.call(this, type);
          };
        })();
    """.trimIndent()

    /** Installs the script on the WebView inside [root]; returns whether it could. */
    fun install(root: ViewGroup, maxHeight: Int = 1080): Boolean {
        val web = root.findWebView() ?: return false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            return runCatching {
                // Only the player library's own page (https://<this app's package>) and YouTube's
                // player frame inside it, not any other site the WebView might open.
                val origins = setOf("https://${web.context.packageName}") + YOUTUBE_ORIGINS
                WebViewCompat.addDocumentStartJavaScript(web, script(maxHeight), origins)
                true
            }.onFailure { Log.w(TAG, "could not install the codec script", it) }.getOrDefault(false)
        }
        Log.i(TAG, "WebView too old for document-start scripts; YouTube picks its own format")
        return false
    }
}

/** The WebView inside a YouTube player view (where YouTube's page runs). */
internal fun ViewGroup.findWebView(): WebView? {
    for (i in 0 until childCount) {
        when (val child = getChildAt(i)) {
            is WebView -> return child
            is ViewGroup -> child.findWebView()?.let { return it }
        }
    }
    return null
}
