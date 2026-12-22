package app.mosalsalat.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.mosalsalat.MainActivity
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series
import app.mosalsalat.util.YouTubeLinks
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Refreshes the catalog in the background and notifies about new episodes in My List
 * (if notifications are on) and of series with "Remind me" (always). Also runs once
 * shortly after a reminded series usually airs.
 */
class CatalogRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MosalsalatApp).container
        container.catalog.refresh()
        val index = container.catalog.fullState.value.index ?: return Result.success()
        val data = container.userData.data.value
        val ids = if (container.settings.notifyNewEpisodes) data.myList.keys + data.reminders else data.reminders
        val updates = ids.mapNotNull { id ->
            val series = index.byId[id] ?: return@mapNotNull null
            val known = data.notifiedCounts[id] ?: series.episodeCount
            if (series.episodeCount > known) series to (series.episodeCount - known) else null
        }
        if (updates.isNotEmpty()) {
            Notifications.showNewEpisodes(applicationContext, updates)
            container.userData.update { d ->
                d.copy(notifiedCounts = d.notifiedCounts + updates.associate { (s, _) -> s.id to s.episodeCount })
            }
            container.userData.flush()
        }
        // Ramadan series announced earlier ("Remind me when it's here") whose episodes are now in.
        val waiting = container.userData.data.value.comingReminders
        val arrived = if (waiting.isEmpty()) emptyList() else index.catalog.series.filter { it.tmdbId in waiting }
        if (arrived.isNotEmpty()) {
            Notifications.showArrived(applicationContext, arrived)
            container.userData.update { d ->
                d.copy(
                    comingReminders = d.comingReminders - arrived.mapNotNull { it.tmdbId }.toSet(),
                    reminders = d.reminders + arrived.map { it.id },
                    notifiedCounts = d.notifiedCounts + arrived.associate { it.id to it.episodeCount },
                )
            }
            container.userData.flush()
        }
        scheduleReminder(applicationContext, index, container.userData.data.value)
        app.mosalsalat.widget.updateWidgets(applicationContext)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "catalog-refresh"
        private const val REMINDER_NAME = "airing-reminder"

        /** The catalog's quick runs pick up a new episode within a few hours of it airing. */
        private const val AFTER_AIRING_S = 3L * 3_600

        /** During Ramadan the catalog looks for new episodes every hour. */
        private const val AFTER_AIRING_RAMADAN_S = 80L * 60

        /**
         * Plans one check after the next time a reminded series usually airs (during Ramadan,
         * also those of My List, whose new episodes come every evening).
         */
        fun scheduleReminder(context: Context, index: CatalogIndex, data: UserData) {
            val now = System.currentTimeMillis() / 1000
            val ramadan = index.catalog.ramadan?.phase(app.mosalsalat.ui.ramadan.localToday()) ==
                app.mosalsalat.core.RamadanSeason.Phase.DURING
            val wait = if (ramadan) AFTER_AIRING_RAMADAN_S else AFTER_AIRING_S
            val notify = (context.applicationContext as MosalsalatApp).container.settings.notifyNewEpisodes
            val ids = if (ramadan && notify) data.reminders + data.myList.keys else data.reminders
            val next = ids.mapNotNull { index.byId[it]?.airs?.nextAfter(now - wait) }.minOrNull()
            val wm = WorkManager.getInstance(context)
            if (next == null) {
                wm.cancelUniqueWork(REMINDER_NAME)
                return
            }
            val delay = (next + wait - now).coerceAtLeast(15 * 60)
            val request = OneTimeWorkRequestBuilder<CatalogRefreshWorker>()
                .setInitialDelay(delay, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniqueWork(REMINDER_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CatalogRefreshWorker>(8, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

object Notifications {
    const val CHANNEL_ID = "new_episodes"
    const val NOTIFICATION_ID = 1001
    private const val ARRIVED_ID = 1002

    /** Series that were announced for Ramadan (with "Remind me") are now in the app. */
    fun showArrived(context: Context, series: List<Series>) {
        if (!canNotify(context) || series.isEmpty()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (series.size == 1) putExtra(MainActivity.EXTRA_SERIES_ID, series[0].id)
            else putExtra(MainActivity.EXTRA_OPEN_MY_LIST, true)
        }
        val pending = PendingIntent.getActivity(
            context, ARRIVED_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val titles = series.joinToString("\n") { context.getString(R.string.notif_arrived_body, it.title) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (series.size == 1) context.getString(R.string.notif_arrived_title)
                else context.resources.getQuantityString(R.plurals.notif_arrived_many, series.size, series.size),
            )
            .setContentText(titles.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(titles))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ARRIVED_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT,
            )
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Most notifications shown one by one; with more series, one line sums them all up. */
    private const val MAX_SINGLE = 5
    private const val GROUP = "new_episodes"

    /**
     * New episodes: one notification per series, with its poster, a picture of the episode, and
     * buttons to play it or mark it as watched. Several are grouped under a summary.
     */
    suspend fun showNewEpisodes(context: Context, updates: List<Pair<Series, Int>>) {
        if (!canNotify(context) || updates.isEmpty()) return
        val manager = NotificationManagerCompat.from(context)
        val single = updates.size <= MAX_SINGLE
        try {
            if (single) for ((series, n) in updates) manager.notify(series.id, NOTIFICATION_ID, newEpisodes(context, series, n))
            if (updates.size > 1) manager.notify(NOTIFICATION_ID, summary(context, updates, grouped = single))
        } catch (_: SecurityException) {
        }
    }

    private suspend fun newEpisodes(context: Context, listed: Series, count: Int): Notification {
        val container = (context.applicationContext as MosalsalatApp).container
        val series = container.catalog.withEpisodes(listed.id) ?: listed
        val fresh = series.newest(count)
        // Play goes on where the viewer is (usually the new episode); programmes start at the newest.
        val play = if (series.isShow) fresh.lastOrNull() else container.userData.data.value.resumePoint(series)?.ref
        val body = context.resources.getQuantityString(R.plurals.notif_body_one, count, series.title, count)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(series.title)
            .setContentText(body)
            .setContentIntent(open(context, series.id, 0) { putExtra(MainActivity.EXTRA_SERIES_ID, series.id) })
            .setAutoCancel(true)
            .setGroup(GROUP)
        if (play != null) {
            builder.addAction(0, context.getString(R.string.play_episode, play.episode.n), open(context, series.id, 1) {
                putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id)
                putExtra(MainActivity.EXTRA_PLAY_VIDEO, play.episode.v)
                putExtra(MainActivity.EXTRA_NOTIFICATION, series.id)
            })
        }
        if (fresh.isNotEmpty()) {
            val watched = Intent(context, NotificationActions::class.java).setAction(NotificationActions.ACTION_WATCHED)
                .setData("mosalsalat://notification/${series.id}".toUri())   // one intent per series
                .putExtra(NotificationActions.EXTRA_SERIES, series.id)
                .putExtra(NotificationActions.EXTRA_VIDEOS, fresh.map { it.episode.v }.toTypedArray())
            builder.addAction(0, context.getString(R.string.mark_watched), PendingIntent.getBroadcast(
                context, 0, watched, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        // Pictures are a bonus: without them (no answer in time) the notification still comes.
        val poster = picture(context, series.poster ?: series.thumb)
        val wide = picture(context, fresh.lastOrNull()?.let { YouTubeLinks.thumbnail(it.episode.v, "hqdefault") } ?: series.backdrop)
        if (poster != null) builder.setLargeIcon(poster)
        if (wide != null) {
            builder.setStyle(NotificationCompat.BigPictureStyle().bigPicture(wide).setSummaryText(body))
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }
        return builder.build()
    }

    private fun summary(context: Context, updates: List<Pair<Series, Int>>, grouped: Boolean): Notification {
        val body = context.resources.getQuantityString(R.plurals.notif_body_many, updates.size, updates.size)
        val lines = updates.joinToString("\n") { (s, n) -> context.resources.getQuantityString(R.plurals.notif_body_one, n, s.title, n) }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setContentIntent(open(context, "all", 2) { putExtra(MainActivity.EXTRA_OPEN_MY_LIST, true) })
            .setAutoCancel(true)
            .apply { if (grouped) setGroup(GROUP).setGroupSummary(true) }
            .build()
    }

    /** Opens the app; [key] and [what] keep each notification's intents apart. */
    private fun open(context: Context, key: String, what: Int, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .setData("mosalsalat://notification/$key".toUri())
            .apply(extras)
        return PendingIntent.getActivity(context, what, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private suspend fun picture(context: Context, url: String?): Bitmap? {
        url ?: return null
        return withTimeoutOrNull(6_000) {
            val request = ImageRequest.Builder(context).data(url).size(720).allowHardware(false).build()
            SingletonImageLoader.get(context).execute(request).image?.toBitmap()
        }
    }
}
