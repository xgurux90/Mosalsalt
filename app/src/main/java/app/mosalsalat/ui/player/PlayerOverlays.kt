package app.mosalsalat.ui.player

import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import kotlinx.coroutines.delay

/** Recently tapped: whether something tapped at [shownAt] should still show (3 s). */
@Composable
private fun recentlyTapped(shownAt: Long): Boolean {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(shownAt) {
        if (shownAt == 0L) return@LaunchedEffect
        shown = true
        delay(3_000)
        shown = false
    }
    return shown
}

/** Landscape / full screen: save the moment, Episodes and Lock, shown for a moment after a tap on the video. */
@Composable
fun LandscapeButtons(shownAt: Long, locked: Boolean, onMoment: () -> Unit, onEpisodes: () -> Unit, onLock: () -> Unit) {
    val shown = recentlyTapped(shownAt) && !locked
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundButton(onClick = onMoment) {
                    Icon(Icons.Filled.BookmarkAdd, stringResource(R.string.moment_save), tint = Color.White)
                }
                RoundButton(onClick = onEpisodes) {
                    Icon(Icons.AutoMirrored.Filled.List, stringResource(R.string.episodes_list), tint = Color.White)
                }
                RoundButton(onClick = onLock) {
                    Icon(Icons.Filled.Lock, stringResource(R.string.lock_screen), tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.background(Color(0x99000000), CircleShape)) { content() }
}

/**
 * Locked: every touch is caught here; a lock shows for a moment after a touch, and holding
 * it (or anywhere) for about a second unlocks.
 */
@Composable
fun LockedOverlay(shownAt: Long, onTouch: () -> Unit, onUnlock: () -> Unit) {
    val shown = recentlyTapped(shownAt)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { onTouch() }, onLongPress = { onUnlock() })
        },
    ) {
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            Column(
                Modifier.background(Color(0xB3000000), RoundedCornerShape(16.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(40.dp))
                Text(stringResource(R.string.hold_to_unlock), color = Color.White, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** All episodes of the series, by season, without leaving the player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodesSheet(series: Series, current: EpisodeRef, watched: Set<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var seasonIdx by remember { mutableIntStateOf(series.seasons.indexOf(current.season).coerceAtLeast(0)) }
    val season = series.seasons.getOrNull(seasonIdx) ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (series.seasons.size > 1) {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(series.seasons.indices.toList()) { i ->
                    FilterChip(selected = i == seasonIdx, onClick = { seasonIdx = i },
                        label = { Text(stringResource(R.string.season_n, series.seasons[i].n)) })
                }
            }
        }
        val state = rememberLazyListState(
            initialFirstVisibleItemIndex = if (season == current.season) current.indexInSeason.coerceAtLeast(0) else 0,
        )
        LazyColumn(state = state, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            itemsIndexed(season.episodes, key = { _, e -> e.v }, contentType = { _, _ -> "episode" }) { _, ep ->
                val isCurrent = ep.v == current.episode.v
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(ep.v) }
                        .background(if (isCurrent) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (ep.v in watched && !isCurrent) Icons.Filled.CheckCircle else Icons.Filled.PlayArrow, null,
                        tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.episode_n, ep.n), fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal)
                        ep.title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                    if (ep.d > 0) {
                        Text(stringResource(R.string.minutes, (ep.d + 30) / 60), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
