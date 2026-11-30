package app.mosalsalat.data

import androidx.core.net.toUri
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import app.mosalsalat.MainActivity
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import app.mosalsalat.util.YouTubeLinks

/**
 * The "Continue watching" row of the Android TV / Google TV home screen.
 *
 * After watching, the series appears there with the episode to go on with (part-way
 * through, or the next one). Choosing it opens that episode in the app. Finishing a
 * series removes it. One entry per series; ids are remembered to update it.
 */
object WatchNext {
    private const val TAG = "WatchNext"
    private const val PREFS = "watch_next"

    private fun supported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /**
     * Publishes where the viewer is in [series]: [ref] at [positionSec] of [durationSec].
     * A finished episode is replaced by the next one; after the last one it is removed.
     * Call off the main thread.
     */
    // Lint wrongly marks tvprovider 1.0's builder methods as library-internal (they are its public API).
    @SuppressLint("RestrictedApi")
    fun update(context: Context, series: Series, ref: EpisodeRef, positionSec: Int, durationSec: Int) {
        if (!supported(context)) return
        runCatching {
            val finished = durationSec > 0 && (positionSec >= durationSec * 0.9 || durationSec - positionSec < 45)
            val target = if (finished) series.episodeAfter(ref.episode.v) else ref
            if (target == null) {
                remove(context, series.id)
                return
            }
            val partWay = !finished && positionSec > 30
            val builder = WatchNextProgram.Builder()
                .setType(TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE)
                .setWatchNextType(
                    if (partWay) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                    else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT,
                )
                .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
                .setTitle(series.title)
                .setEpisodeNumber(target.episode.n)
                .setSeasonNumber(target.season.n)
                .setInternalProviderId(series.id)
                .setIntentUri((playIntent(context, series.id, target.episode.v).toUri(Intent.URI_INTENT_SCHEME)).toUri())
            (series.backdrop ?: YouTubeLinks.thumbnail(target.episode.v, "hqdefault")).let {
                builder.setPosterArtUri((it).toUri())
                    .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_16_9)
            }
            series.overview?.let { builder.setDescription(it.take(300)) }
            if (partWay && durationSec > 0) {
                builder.setLastPlaybackPositionMillis(positionSec * 1000)
                    .setDurationMillis(durationSec * 1000)
            }
            val values = builder.build().toContentValues()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val id = prefs.getLong(series.id, -1L)
            val updated = id >= 0 && context.contentResolver.update(
                TvContractCompat.buildWatchNextProgramUri(id), values, null, null,
            ) > 0
            if (!updated) {
                // New, or the viewer removed it from the row: add it again.
                val uri = context.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values)
                uri?.lastPathSegment?.toLongOrNull()?.let { prefs.edit { putLong(series.id, it) } }
            }
        }.onFailure { Log.w(TAG, "could not update the home screen row", it) }
    }

    fun remove(context: Context, seriesId: String) {
        if (!supported(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getLong(seriesId, -1L)
        if (id < 0) return
        runCatching { context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null) }
        prefs.edit { remove(seriesId) }
    }

    private fun playIntent(context: Context, seriesId: String, videoId: String) =
        Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(context, MainActivity::class.java)
            putExtra(MainActivity.EXTRA_PLAY_SERIES, seriesId)
            putExtra(MainActivity.EXTRA_PLAY_VIDEO, videoId)
        }
}
