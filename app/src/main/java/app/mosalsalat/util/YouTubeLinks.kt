package app.mosalsalat.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object YouTubeLinks {
    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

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
    fun open(context: Context, videoId: String, playlistId: String? = null, indexInPlaylist: Int? = null,
             startSeconds: Int = 0) {
        val uri = Uri.parse(watchUrl(videoId, playlistId, indexInPlaylist, startSeconds))
        val app = Intent(Intent.ACTION_VIEW, uri).setPackage(YOUTUBE_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(app)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}
