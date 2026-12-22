package app.mosalsalat.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import app.mosalsalat.MosalsalatApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** "Mark as watched" on a new-episode notification: marks those episodes without opening the app. */
class NotificationActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WATCHED) return
        val seriesId = intent.getStringExtra(EXTRA_SERIES) ?: return
        val videos = intent.getStringArrayExtra(EXTRA_VIDEOS)?.toList().orEmpty()
        NotificationManagerCompat.from(context).cancel(seriesId, Notifications.NOTIFICATION_ID)
        val container = (context.applicationContext as MosalsalatApp).container
        val pending = goAsync()
        container.scope.launch {
            try {
                // (Android gives a receiver about 10 seconds.)
                withTimeoutOrNull(8_000) {
                    container.catalog.fullState.first { it.index != null }   // the app may have just been started for this
                    container.catalog.withEpisodes(seriesId)?.let { container.userData.markNewWatched(it, videos) }
                    container.userData.save()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WATCHED = "app.mosalsalat.action.NOTIFICATION_WATCHED"
        const val EXTRA_SERIES = "series"
        const val EXTRA_VIDEOS = "videos"
    }
}
