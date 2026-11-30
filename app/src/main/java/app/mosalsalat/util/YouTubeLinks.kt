package app.mosalsalat.util

import androidx.core.net.toUri
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

object YouTubeLinks {
    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    private const val YOUTUBE_TV_PACKAGE = "com.google.android.youtube.tv"

    fun thumbnail(videoId: String, quality: String = "mqdefault") = "https://i.ytimg.com/vi/$videoId/$quality.jpg"

    fun watchUrl(videoId: String, playlistId: String? = null, indexInPlaylist: Int? = null, startSeconds: Int = 0): String =
        buildString {
            append("https://www.youtube.com/watch?v=").append(videoId)
            if (playlistId != null) {
                append("&list=").append(playlistId)
                if (indexInPlaylist != null) append("&index=").append(indexInPlaylist + 1)
            }
            if (startSeconds > 5) append("&t=").append(startSeconds).append('s')
        }

    /**
     * Opens the episode in the YouTube app (from there the user can Cast to the TV;
     * YouTube keeps playing the rest of the playlist on the TV).
     */
    /** Whether a YouTube app (phone or TV edition) is installed. */
    fun hasApp(context: Context): Boolean = listOf(YOUTUBE_TV_PACKAGE, YOUTUBE_PACKAGE).any {
        runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess
    }

    fun open(context: Context, videoId: String, playlistId: String? = null, indexInPlaylist: Int? = null,
             startSeconds: Int = 0) {
        val uri = (watchUrl(videoId, playlistId, indexInPlaylist, startSeconds)).toUri()
        for (pkg in listOf(YOUTUBE_PACKAGE, YOUTUBE_TV_PACKAGE, null)) {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) intent.setPackage(pkg)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}
