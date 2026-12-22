package app.mosalsalat.ui.mylist

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import app.mosalsalat.data.Moment
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.relativeTime
import app.mosalsalat.ui.withDigits
import app.mosalsalat.ui.zeroDigit
import app.mosalsalat.util.ShareLinks
import app.mosalsalat.util.YouTubeLinks
import coil3.compose.AsyncImage

/** A saved scene with the series and episode it is in. */
data class SavedMoment(val moment: Moment, val series: Series, val ref: EpisodeRef)

/** The saved scenes whose episodes are still in the app (their episode lists must be loaded). */
fun UserData.momentsIn(index: CatalogIndex): List<SavedMoment> = savedMoments.mapNotNull { m ->
    val s = index.byId[m.seriesId] ?: return@mapNotNull null
    s.find(m.videoId)?.let { SavedMoment(m, s, it) }
}

/** A time in a video: "12:34" or "1:02:34". */
fun clockText(seconds: Int): String =
    if (seconds >= 3600) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

/** [clockText] with the app language's digits. */
@Composable
fun localClock(seconds: Int): String = withDigits(clockText(seconds), zeroDigit(currentLocale()))

/** My List > Moments: the scenes saved while watching. A tap plays from that second. */
@Composable
fun MomentsTab(index: CatalogIndex, user: UserData, onPlay: (Moment) -> Unit, onRemove: (Moment) -> Unit) {
    val moments = remember(index, user.moments) { user.momentsIn(index) }
    if (moments.isEmpty()) {
        EmptyState(stringResource(R.string.moments_empty), art = EmptyArt.LIST)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        items(moments, key = { it.moment.key }, contentType = { "moment" }) { m ->
            MomentRow(m, onPlay = { onPlay(m.moment) }, onRemove = { onRemove(m.moment) }, modifier = Modifier.animateItem())
        }
    }
}

@Composable
private fun MomentRow(item: SavedMoment, onPlay: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val (moment, series, ref) = item
    val time = localClock(moment.second)
    val episode = episodeLabel(series, ref.season.n, ref.episode.n)
    Row(
        modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(YouTubeLinks.thumbnail(moment.videoId), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                time,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(series.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(episode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(relativeTime(moment.at), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        val shareTitle = stringResource(R.string.moment_share)
        IconButton(onClick = {
            val text = ShareLinks.moment(series.title, episode, time, moment.videoId, moment.second)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) { Icon(Icons.Filled.Share, shareTitle) }
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
    }
}
