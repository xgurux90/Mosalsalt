package app.mosalsalat.util

import android.net.Uri
import app.mosalsalat.core.Series

/**
 * What "Share" sends for a series: its name, a link that opens it in the app (through the app's
 * own small web page, docs/index.html, which offers the app or YouTube), and the YouTube link.
 *
 * The web page is on GitHub Pages, which has to be switched on for the repository. Until it
 * answers ([CHECK_URL], asked about once a day) only the YouTube link is sent, as before.
 */
object ShareLinks {
    private const val PAGE = "https://xgurux90.github.io/Mosalsalt/"
    const val CHECK_URL = PAGE

    fun text(series: Series, pageReady: Boolean): String =
        listOfNotNull("«${series.title}»", if (pageReady) page(series) else null, youTube(series)).joinToString("\n")

    /** A saved scene: the series, the episode ([episode]) and its time, and a link that starts right there. */
    fun moment(title: String, episode: String, time: String, videoId: String, second: Int): String =
        "«$title» · $episode · $time\n${YouTubeLinks.watchUrl(videoId, startSeconds = second)}"

    /** The page's address for a series: its id, name and YouTube playlist or first video. */
    fun page(series: Series): String {
        val list = series.seasons.firstOrNull()?.playlistId
        val b = Uri.parse(PAGE).buildUpon().appendQueryParameter("s", series.id)
        if (list != null) b.appendQueryParameter("p", list)
        else series.firstVideoId?.let { b.appendQueryParameter("v", it) }
        return b.appendQueryParameter("t", series.title).build().toString()
    }

    private fun youTube(series: Series): String? =
        series.seasons.firstOrNull()?.playlistId?.let { "https://www.youtube.com/playlist?list=$it" }
            ?: series.firstVideoId?.let { YouTubeLinks.watchUrl(it) }

    /** The series id in a mosalsalat://series/<id> link; null when it isn't one (links can come from any web page). */
    fun seriesId(uri: Uri?): String? = uri
        ?.takeIf { it.scheme == "mosalsalat" && it.host == "series" }
        ?.lastPathSegment?.takeIf { id -> id.length in 2..40 && id.all { it in 'a'..'z' || it in '0'..'9' } }
}
