@file:OptIn(ExperimentalFoundationApi::class)

package app.mosalsalat.ui.components

import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.localDecimal
import app.mosalsalat.ui.localNumber
import kotlin.math.ceil
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.semantics.heading

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

import androidx.compose.material.icons.filled.VisibilityOff

import androidx.compose.material.icons.filled.Visibility

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.ContinueItem
import app.mosalsalat.data.resumePoint
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.ShareLinks
import app.mosalsalat.util.YouTubeLinks
import coil3.compose.AsyncImage
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd

private val CardShape = Corners.card
private const val WEEK = 7 * 86_400L

/** "SY" -> 🇸🇾 */
fun flagOf(code: String): String =
    if (code.length == 2 && code.all { it.isLetter() }) {
        code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    } else {
        ""
    }

@Composable
fun Pill(text: String, color: Color, contentColor: Color, modifier: Modifier = Modifier) {
    Surface(color = color, contentColor = contentColor, shape = Corners.tag, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/**
 * Poster with badges. Series without an official poster get a drawn one (GeneratedPoster).
 */
/**
 * A picture's own colour (from the catalog) for as long as it loads, or if it fails. As the
 * picture's placeholder, not as a background: that would be painted under it on every frame.
 */
@Composable
fun rememberGround(series: Series): androidx.compose.ui.graphics.painter.Painter? = remember(series.color) {
    series.color?.let { androidx.compose.ui.graphics.painter.ColorPainter(Color(0xFF000000.toInt() or it)) }
}

@Composable
fun PosterImage(
    series: Series,
    modifier: Modifier = Modifier,
    badge: String? = null,
    showBadges: Boolean = true,
    sharedKey: String? = null,
) {
    val now = remember { System.currentTimeMillis() / 1000 }
    val newLabel = stringResource(R.string.badge_new)
    val ground = rememberGround(series)
    Box(
        modifier
            .sharedPoster(sharedKey)
            .aspectRatio(2f / 3f)
            .clip(CardShape)
            // The picture's own colour while it loads (from the catalog), else a brief shimmer.
            .then(
                if (series.color == null) Modifier.shimmer()
                else if (series.poster == null) Modifier.background(Color(0xFF000000.toInt() or series.color!!))
                else Modifier,
            ),
    ) {
        if (series.poster != null) {
            AsyncImage(
                model = series.poster,
                contentDescription = series.title,
                placeholder = ground, error = ground,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            GeneratedPoster(series)
        }
        if (showBadges) {
            // One mark at most, so the artwork shows: a count when a row asks for one (new episodes,
            // episodes left), else a thin accent line when episodes arrived this week. Flags, the
            // language, Ramadan and episode counts are on the series page.
            if (badge != null) {
                AppBadge(badge, BadgeStyle.COUNT, Modifier.align(Alignment.TopStart).padding(5.dp))
            } else if (series.updatedAt >= now - WEEK) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                        .background(MaterialTheme.colorScheme.secondary)
                        .semantics { contentDescription = newLabel },
                )
            }
        }
    }
}

@Composable
fun PosterCard(
    series: Series,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 116.dp,
    badge: String? = null,
    sharedKey: String? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box(if (width != null) modifier.width(width) else modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .combinedClickable(
                    interactionSource = null,
                    indication = PressIndication,
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu = true
                    },
                ),
        ) {
            PosterImage(series, Modifier.fillMaxWidth(), badge, sharedKey = sharedKey)
            Text(
                series.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
            )
            // Started series: when last watched and episodes left; others: year and rating.
            val activity = activityLine(series)
            Text(
                activity ?: listOfNotNull(series.year?.let { localNumber(it) }, series.rating?.takeIf { it > 0 }?.let { "★ " + localDecimal(it) })
                    .joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = if (activity != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        SeriesQuickMenu(series, expanded = menu, onDismiss = { menu = false })
    }
}

/** Long-press actions for a series. */
@Composable
fun SeriesQuickMenu(series: Series, expanded: Boolean, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val inList = series.id in user.myList
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        // (Composed only while open: loads this series' episodes for the actions below.)
        val full = rememberWithEpisodes(series)
        DropdownMenuItem(
            text = { Text(stringResource(if (inList) R.string.remove_from_mylist else R.string.add_mylist)) },
            leadingIcon = { Icon(if (inList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null) },
            onClick = { container.userData.toggleMyList(series); onDismiss() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.add_to_list)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
            onClick = { app.mosalsalat.ui.mylist.AddToList.series = series; onDismiss() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.mark_series_watched)) },
            leadingIcon = { Icon(Icons.Filled.CheckCircle, null) },
            onClick = { container.userData.markSeriesWatched(full); onDismiss() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.open_youtube)) },
            leadingIcon = { Icon(Icons.Filled.Tv, null) },
            onClick = {
                user.resumePoint(full)?.let { r ->
                    YouTubeLinks.open(context, r.ref.episode.v, r.ref.season.playlistId, r.ref.indexInSeason, r.startSeconds)
                }
                onDismiss()
            },
        )
        // Not interested: off Home and suggestions (Settings -> Hidden series to undo).
        val hidden = user.ratings[series.id] == -1
        DropdownMenuItem(
            text = { Text(stringResource(if (hidden) R.string.show_again else R.string.not_interested)) },
            leadingIcon = { Icon(if (hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, null) },
            onClick = { container.userData.rate(series.id, -1); onDismiss() },
        )
        val shareTitle = stringResource(R.string.share)
        DropdownMenuItem(
            text = { Text(shareTitle) },
            leadingIcon = { Icon(Icons.Filled.Share, null) },
            onClick = {
                val text = ShareLinks.text(series, container.settings.sharePageReady)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                onDismiss()
            },
        )
    }
}

@Composable
fun ContinueCard(
    item: ContinueItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 220.dp,
    onDetails: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Column(
        modifier
            .width(width)
            .clip(CardShape)
            .combinedClickable(
                interactionSource = null,
                indication = PressIndication,
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.more_actions),
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menu = true
                },
            ),
    ) {
        if (menu) {
            DropdownMenu(expanded = true, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tv_details)) },
                    leadingIcon = { Icon(Icons.Filled.Info, null) },
                    onClick = { menu = false; onDetails() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.continue_remove)) },
                    leadingIcon = { Icon(Icons.Filled.Close, null) },
                    onClick = { menu = false; onRemove() },
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(CardShape)
                .shimmer(),
        ) {
            AsyncImage(
                model = YouTubeLinks.thumbnail(item.ref.episode.v),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Surface(
                shape = Corners.pill,
                color = Color(0xAA000000),
                modifier = Modifier.align(Alignment.Center).size(44.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.padding(8.dp))
            }
            if (item.fraction > 0f) {
                LinearProgressIndicator(
                    progress = { item.fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                    trackColor = Color(0x66FFFFFF),
                )
            }
        }
        Text(
            item.series.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
        )
        Text(
            listOfNotNull(
                episodeLabel(item.series, item.ref.season.n, item.ref.episode.n),
                item.minutesLeft?.let { stringResource(R.string.ep_minutes_left, it) },
            ).joinToString(" • "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
fun episodeLabel(series: Series, season: Int, episode: Int): String {
    val ep = stringResource(R.string.episode_n, episode)
    return if (series.seasons.size > 1) stringResource(R.string.season_n, season) + " • " + ep else ep
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
        if (onSeeAll != null) {
            TextButton(onClick = onSeeAll) {
                Text(stringResource(R.string.see_all))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * A titled horizontal row of posters. [rowKey] makes the shared-element key unique;
 * [onOpen] receives the series and that key.
 */
@Composable
fun SeriesRow(
    /** (Null: the heading is elsewhere.) */
    title: String?,
    series: List<Series>,
    rowKey: String,
    onOpen: (Series, String) -> Unit,
    onSeeAll: (() -> Unit)? = null,
    badge: @Composable (Series) -> String? = { null },
) {
    if (series.isEmpty()) return
    // Tablets: bigger posters instead of a long stretch of small ones.
    val width = rowPosterWidth()
    if (title != null) SectionHeader(title, onSeeAll)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(series, key = { it.id }, contentType = { "card" }) { s ->
            val key = "$rowKey/${s.id}"
            PosterCard(s, onClick = { onOpen(s, key) }, width = width, badge = badge(s), sharedKey = key)
        }
    }
}

/**
 * Width of the Continue cards: 220 dp on phones; on wide screens a few of them grow to fill
 * the row instead of leaving half of it empty.
 */
@Composable
fun continueCardWidth(count: Int): Dp {
    val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    if (screen < app.mosalsalat.ui.SIDE_MENU_FROM_DP) return 220.dp
    val n = count.coerceAtLeast(1)
    val room = screen - app.mosalsalat.ui.SIDE_MENU_WIDTH.value - 32 - 10 * (n - 1)
    return (room / n).coerceIn(240f, 420f).dp
}

/**
 * Columns of a poster grid: as many as fit at [min] width; on wide screens a short list gets
 * fewer, bigger ones, so that it doesn't end half way across.
 */
@Composable
fun posterColumns(count: Int): GridCells {
    val min = gridPosterWidth()
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= app.mosalsalat.ui.SIDE_MENU_FROM_DP
    return remember(min, wide, count) { if (wide) FilledColumns(min, 230.dp, count) else GridCells.Adaptive(min) }
}

private class FilledColumns(private val min: Dp, private val max: Dp, private val count: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val fit = ((availableSize + spacing) / (min.roundToPx() + spacing)).coerceAtLeast(1)
        val fewest = ceil((availableSize + spacing) / (max.toPx() + spacing)).toInt()
        val n = count.coerceIn(fewest.coerceIn(1, fit), fit)
        val room = availableSize - spacing * (n - 1)
        return List(n) { room / n + if (it < room % n) 1 else 0 }
    }
}

/** Smallest poster width in grids: three across on phones, bigger posters on wide screens. */
@Composable
fun gridPosterWidth(): Dp =
    if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 136.dp else 100.dp

/** Poster width in rows: 116 dp on phones, larger on tablets and unfolded phones. */
@Composable
fun rowPosterWidth(): Dp {
    val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    return when {
        w >= 840 -> 150.dp
        w >= 600 -> 132.dp
        else -> 116.dp
    }
}

@Composable
fun SeriesListItem(series: Series, onClick: () -> Unit, subtitle: String? = null, sharedKey: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(series, Modifier.width(64.dp), showBadges = false, sharedKey = sharedKey)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(series.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            series.titleEn?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(seriesMeta(series), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String? = null,
    art: EmptyArt = EmptyArt.SPARKLE,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(190.dp).arabesque(MaterialTheme.colorScheme.primary, 0.08f, 34.dp), contentAlignment = Alignment.Center) {
            EmptyIllustration(art, size = 150.dp)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
        action?.invoke()
    }
}

/**
 * Where you are with a series you've started, short enough for a narrow card: "2 episodes left",
 * "finished", or when it was last watched; null for series not watched yet. Shown instead of year/rating.
 */
@Composable
fun activityLine(series: Series): String? {
    val user by LocalContainer.current.userData.data.collectAsStateWithLifecycle()
    val last = user.lastWatched[series.id] ?: return null
    val left = remember(series, user.watched) {
        if (series.hasEpisodes) series.allEpisodes.count { it.episode.v !in user.watched } else -1
    }
    return when {
        left == 0 -> stringResource(R.string.activity_finished)
        left > 0 -> app.mosalsalat.ui.plural(R.plurals.episodes_left, left, left)
        else -> app.mosalsalat.ui.relativeTime(last.at)
    }
}
