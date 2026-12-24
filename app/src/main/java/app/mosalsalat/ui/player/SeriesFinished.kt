package app.mosalsalat.ui.player

import kotlinx.coroutines.launch
import android.util.Log
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.mosalsalat.ui.components.rememberImageColor
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.stats.sharePicture
import app.mosalsalat.core.StarGrid
import app.mosalsalat.ui.components.starsOf
import app.mosalsalat.ui.components.StarPanel
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.components.PosterCard
import app.mosalsalat.ui.components.rememberCachedAsync
import app.mosalsalat.ui.components.rememberReducedMotion
import kotlin.random.Random

/** "You finished ...!", or "up to date" while new episodes are still coming. */
@Composable
fun finishedTitle(series: Series): String =
    stringResource(if (series.isOngoing || series.isShow) R.string.finished_up_to_date else R.string.finished_title, series.title)

/** Titles like [series] that haven't been started or turned down. */
@Composable
fun rememberWatchNext(series: Series, user: UserData): List<Series> {
    val state by LocalContainer.current.catalog.state.collectAsStateWithLifecycle()
    val index = state.index ?: return emptyList()
    val started = user.lastWatched.keys
    val list by rememberCachedAsync(emptyList<Series>(), "finished.next", series.id, index, started) {
        Discover.similarTo(series, index.catalog.series, 40).filter { it.id !in started && (user.ratings[it.id] ?: 0) >= 0 }.take(10)
    }
    return list
}

/** After the last episode: well done (with a little confetti), did you like it, and what to watch next. */
@Composable
fun SeriesFinished(series: Series, onOpen: (Series) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val next = rememberWatchNext(series, user)
    val rating = user.ratings[series.id] ?: 0
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                finishedTitle(series), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 48.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            FinishedPanel(series, user)
            Text(stringResource(R.string.finished_rate), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = rating > 0,
                    onClick = { container.userData.rate(series.id, 1) },
                    label = { Text(stringResource(R.string.rate_love)) },
                    leadingIcon = { Icon(if (rating > 0) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, Modifier.size(18.dp)) },
                )
                FilterChip(
                    selected = rating < 0,
                    onClick = { container.userData.rate(series.id, -1) },
                    label = { Text(stringResource(R.string.rate_dislike)) },
                    leadingIcon = { Icon(if (rating < 0) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, null, Modifier.size(18.dp)) },
                )
            }
            if (next.isNotEmpty()) {
                Text(stringResource(R.string.finished_next), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp).semantics { heading() })
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(next, key = { it.id }, contentType = { "card" }) { s -> PosterCard(s, onClick = { onOpen(s) }, width = 96.dp) }
                }
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Filled.Close, stringResource(R.string.close))
        }
        Confetti(Modifier.matchParentSize())
    }
}

/** The last season's stars, all lit and joined, with a button that shares them as a picture. */
@Composable
private fun FinishedPanel(series: Series, user: UserData) {
    val season = series.seasons.lastOrNull()?.takeIf { !series.isShow && StarGrid.of(it.size) != null } ?: return
    val stars = remember(season, user.watched, user.progress) { starsOf(season, user) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val shareTitle = stringResource(R.string.share)
    Column(
        Modifier.padding(horizontal = 16.dp).widthIn(max = 420.dp).clip(Corners.panel)
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(series.title, style = titleLettering(26f, shadow = false), color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        StarPanel(stars, null, rememberImageColor(series.poster ?: series.thumb, MaterialTheme.colorScheme.primary, vivid = true, known = series.color))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    TextButton(onClick = {
        scope.launch {
            runCatching { sharePicture(context, layer.toImageBitmap().asAndroidBitmap(), "finished-${series.id}", shareTitle) }
                .onFailure { Log.w("SeriesFinished", "could not share", it) }
        }
    }) {
        Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(shareTitle)
    }
}

private class Piece(random: Random, colors: List<Color>) {
    val x = random.nextFloat()
    val late = random.nextFloat() * 0.35f
    val sway = (random.nextFloat() - 0.5f) * 0.25f
    val turn = random.nextFloat() * 900f - 450f
    val size = 5f + random.nextFloat() * 5f
    val color = colors[random.nextInt(colors.size)]
}

/** Coloured paper falling once; nothing when animations are switched off. */
@Composable
fun Confetti(modifier: Modifier = Modifier) {
    if (rememberReducedMotion()) return
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(2_600, easing = LinearEasing)) }
    val falling by remember { derivedStateOf { time.value < 1f } }
    if (falling) ConfettiFrame(modifier) { time.value }
}

/** The falling paper at [time] (0 to 1). */
@Composable
internal fun ConfettiFrame(modifier: Modifier = Modifier, time: () -> Float) {
    val c = MaterialTheme.colorScheme
    val pieces = remember {
        val random = Random(7)
        List(56) { Piece(random, listOf(c.primary, c.secondary, c.tertiary, Color(0xFF2EA59B), Color(0xFFF2B53A))) }
    }
    Canvas(modifier) {
        val t = time()
        for (p in pieces) {
            val k = ((t - p.late) / (1f - 0.35f)).coerceIn(0f, 1f)
            if (k == 0f || k == 1f) continue
            val at = Offset((p.x + p.sway * k) * size.width, k * k * size.height * 1.1f - 10.dp.toPx())
            val side = p.size.dp.toPx()
            rotate(p.turn * k, at) {
                drawRect(p.color.copy(alpha = ((1f - k) * 2f).coerceAtMost(1f)), at, Size(side, side * 0.55f))
            }
        }
    }
}
