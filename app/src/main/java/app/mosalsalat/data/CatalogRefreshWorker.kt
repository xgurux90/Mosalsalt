package app.mosalsalat.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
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
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "catalog-refresh"
        private const val REMINDER_NAME = "airing-reminder"

        /** The catalog's quick runs pick up a new episode within a few hours of it airing. */
        private const val AFTER_AIRING_S = 3L * 3_600

        /** Plans one check after the next time a reminded series usually airs. */
        fun scheduleReminder(context: Context, index: CatalogIndex, data: UserData) {
            val now = System.currentTimeMillis() / 1000
            val next = data.reminders.mapNotNull { index.byId[it]?.airs?.nextAfter(now - AFTER_AIRING_S) }.minOrNull()
            val wm = WorkManager.getInstance(context)
            if (next == null) {
                wm.cancelUniqueWork(REMINDER_NAME)
                return
            }
            val delay = (next + AFTER_AIRING_S - now).coerceAtLeast(15 * 60)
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
    private const val NOTIFICATION_ID = 1001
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

    fun showNewEpisodes(context: Context, updates: List<Pair<Series, Int>>) {
        if (!canNotify(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (updates.size == 1) putExtra(MainActivity.EXTRA_SERIES_ID, updates[0].first.id)
            else putExtra(MainActivity.EXTRA_OPEN_MY_LIST, true)
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = if (updates.size == 1) {
            context.resources.getQuantityString(R.plurals.notif_body_one, updates[0].second, updates[0].first.title, updates[0].second)
        } else {
            context.resources.getQuantityString(R.plurals.notif_body_many, updates.size, updates.size)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                if (updates.size == 1) body
                else updates.joinToString("\n") { (s, n) -> context.resources.getQuantityString(R.plurals.notif_body_one, n, s.title, n) },
            ))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }
}
