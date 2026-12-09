package app.mosalsalat.data

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import app.mosalsalat.MainActivity
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Series

/**
 * A Mosalsalat row on the Google TV / Android TV home screen: new episodes of the
 * series in My List first, then the most watched this week. Choosing one opens its page.
 * Refreshed at most every few hours, off the main thread.
 */
object HomeChannel {
    private const val TAG = "HomeChannel"
    private const val PREFS = "home_channel"
    private const val EVERY_MS = 3L * 60 * 60 * 1000
    private const val MAX_PROGRAMS = 20

    private fun supported(context: Context) =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    // Lint wrongly marks tvprovider 1.0's builder methods as library-internal (they are its public API).
    @SuppressLint("RestrictedApi")
    fun update(context: Context, index: CatalogIndex, user: UserData, kidsOnly: Boolean, force: Boolean = false) {
        if (!supported(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("updated", 0) < EVERY_MS) return
        runCatching {
            val helper = PreviewChannelHelper(context)
            var channelId = prefs.getLong("channel", -1L)
            // (Checked with a plain query: tvprovider 1.0 fails reading back a channel without a description.)
            if (channelId < 0 || !channelExists(context, channelId)) {
                val logo = AppCompatResources.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(256, 256)
                val builder = PreviewChannel.Builder()
                    .setDisplayName(context.getString(R.string.app_name))
                    .setDescription(context.getString(R.string.home_channel_description))
                    .setAppLinkIntentUri(openIntent(context, null).toUri(Intent.URI_INTENT_SCHEME).toUri())
                if (logo != null) builder.setLogo(logo)
                channelId = helper.publishDefaultChannel(builder.build())
                prefs.edit { putLong("channel", channelId) }
            }
            // Replace last time's programmes.
            prefs.getStringSet("programs", emptySet())?.forEach { id -> id.toLongOrNull()?.let { runCatching { helper.deletePreviewProgram(it) } } }

            val all = index.catalog.series.filter { !kidsOnly || CurrentProfile.sees(it) }
            val fresh = user.myList.keys.mapNotNull { index.byId[it] }.filter { user.newEpisodes(it) > 0 && (!kidsOnly || CurrentProfile.sees(it)) }
            val top = Discover.topThisWeek(all, exclude = fresh.map { it.id }.toSet(), limit = 12)
                .ifEmpty { Discover.featured(all, now / 1000, 12) }
            val ids = (fresh + top).take(MAX_PROGRAMS).mapIndexedNotNull { i, s ->
                runCatching { helper.publishPreviewProgram(program(context, channelId, s, i, user.newEpisodes(s))) }.getOrNull()
            }
            prefs.edit {
                putStringSet("programs", ids.map { it.toString() }.toSet())
                putLong("updated", now)
            }
        }.onFailure { Log.w(TAG, "could not update the home screen channel", it) }
    }

    private fun channelExists(context: Context, id: Long): Boolean = runCatching {
        context.contentResolver.query(TvContractCompat.buildChannelUri(id), arrayOf(TvContractCompat.Channels._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    @SuppressLint("RestrictedApi")
    private fun program(context: Context, channelId: Long, s: Series, weight: Int, newEpisodes: Int): PreviewProgram {
        val b = PreviewProgram.Builder()
            .setChannelId(channelId)
            .setType(TvContractCompat.PreviewPrograms.TYPE_TV_SERIES)
            .setTitle(s.title)
            .setInternalProviderId(s.id)
            .setWeight(MAX_PROGRAMS - weight)
            .setIntentUri(openIntent(context, s.id).toUri(Intent.URI_INTENT_SCHEME).toUri())
        val poster = s.poster
        if (poster != null) {
            b.setPosterArtUri(poster.toUri()).setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
        } else {
            (s.backdrop ?: s.thumb)?.let {
                b.setPosterArtUri(it.toUri()).setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
            }
        }
        val about = listOfNotNull(
            if (newEpisodes > 0) context.resources.getQuantityString(R.plurals.new_episodes_badge, newEpisodes, newEpisodes) else null,
            s.overview,
        ).joinToString(" · ")
        if (about.isNotEmpty()) b.setDescription(about.take(300))
        s.year?.let { b.setReleaseDate(it.toString()) }
        return b.build()
    }

    private fun openIntent(context: Context, seriesId: String?) = Intent(Intent.ACTION_VIEW).apply {
        component = ComponentName(context, MainActivity::class.java)
        if (seriesId != null) putExtra(MainActivity.EXTRA_SERIES_ID, seriesId)
    }
}
