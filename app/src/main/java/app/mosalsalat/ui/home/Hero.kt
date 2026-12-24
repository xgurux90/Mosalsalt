package app.mosalsalat.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.ui.components.CropBars
import app.mosalsalat.ui.components.rememberGround
import app.mosalsalat.ui.components.arabesque
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.shimmer
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.localNumber
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.theme.Effects
import app.mosalsalat.ui.theme.rememberEffects
import app.mosalsalat.ui.theme.titleLettering
import coil3.compose.AsyncImage
import kotlin.math.floor
import kotlinx.coroutines.delay

/**
 * The colour of the light on Home's stage: that of the series in the banner, blending into the
 * next one's while a finger drags between them. Read it only while drawing, so that dragging
 * redraws and never recomposes. The bar at the top and the page under the banner take it up too.
 */
class StageLight {
    private var source by mutableStateOf<(() -> Color)?>(null)
    fun shine(from: (() -> Color)?) { source = from }
    fun colour(none: Color): Color = source?.invoke() ?: none
}

/**
 * A series' colour as light on a page of colour [page]: deep on a dark page, pale on a light one.
 * The greyer it is, the closer to the page: grey light only looks like fog.
 */
internal fun stageColour(known: Int?, page: Color): Color {
    val c = known?.let { Color(0xFF000000.toInt() or it) } ?: return page
    val chroma = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
    val grey = 1f - (chroma / 0.3f).coerceAtMost(1f)
    return if (page.luminance() > 0.5f) lerp(c, page, 0.72f + 0.2f * grey) else lerp(c, page, 0.38f + 0.47f * grey)
}

/** Between the colours of the slides at [position] (1.25 = a quarter of the way from the second to the third). */
internal fun blend(colours: List<Color>, position: Float): Color {
    if (colours.isEmpty()) return Color.Transparent
    val at = position.coerceIn(0f, colours.lastIndex.toFloat())
    val i = floor(at).toInt()
    return if (i == colours.lastIndex) colours[i] else lerp(colours[i], colours[i + 1], at - i)
}

/** How a slide is laid out, by the picture the series has. */
internal enum class Staging { WIDE, POSTER, LETTERING }

internal fun stagingOf(s: Series): Staging = when {
    s.backdrop != null -> Staging.WIDE
    s.poster != null -> Staging.POSTER
    else -> Staging.LETTERING
}

/**
 * The full-bleed banner at the top of Home: the artwork runs edge to edge (under the status bar
 * and the bar over it) and fades into the page, with the title, details and buttons on the fade.
 * [reason]: one line saying why it is here.
 */
@Composable
internal fun FeaturedBanner(
    items: List<Series>,
    light: StageLight,
    onOpen: (Series, String) -> Unit,
    onPlay: (Series) -> Unit,
    inMyList: (Series) -> Boolean,
    onMyList: (Series) -> Unit,
    reason: (Series) -> Int?,
    listState: LazyListState,
) {
    val still = rememberEffects() == Effects.STILL
    val pager = rememberPagerState { items.size }
    // (With animations off the slides wait for a finger.)
    if (!still) LaunchedEffect(pager, items.size) {
        while (items.size > 1) {
            delay(6_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    val page = MaterialTheme.colorScheme.background
    val colours = remember(items, page) { items.map { stageColour(it.color, page) } }
    val now = remember(colours, pager) { { blend(colours, pager.currentPage + pager.currentPageOffsetFraction) } }
    DisposableEffect(now) {
        light.shine(now)
        onDispose { light.shine(null) }
    }
    val screen = LocalConfiguration.current
    val wide = screen.screenWidthDp >= app.mosalsalat.ui.SIDE_MENU_FROM_DP
    val tall = screen.screenHeightDp > screen.screenWidthDp * 2
    val max = if (wide) (screen.screenHeightDp * 0.7f).coerceIn(260f, 680f).dp else if (tall) 580.dp else 520.dp
    Box(
        Modifier.fillMaxWidth().drawBehind {
            // The light falls past the banner onto the first row.
            val spill = 150.dp.toPx()
            drawRect(
                Brush.verticalGradient(0f to now(), 1f to page.copy(alpha = 0f), startY = size.height - 1f, endY = size.height + spill),
                Offset(0f, size.height - 1f), Size(size.width, spill), alpha = 0.6f,
            )
        },
    ) {
        Box(Modifier.fillMaxWidth().clipToBounds().heroHeight(max, if (tall && !wide) 1.22f else 1.08f)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { i ->
                val s = items[i]
                Slide(s, i, pager, now, wide, reason(s), inMyList(s), listState, still,
                    onOpen = { onOpen(s, "banner/${s.id}") }, onPlay = { onPlay(s) }, onMyList = { onMyList(s) })
            }
            // Which slide: small dots at the bottom edge.
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) {
                repeat(items.size) { i ->
                    val selected = i == pager.currentPage
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (selected) 18.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Slide(
    s: Series, i: Int, pager: PagerState, stage: () -> Color, wide: Boolean, reason: Int?, listed: Boolean,
    listState: LazyListState, still: Boolean, onOpen: () -> Unit, onPlay: () -> Unit, onMyList: () -> Unit,
) {
    val page = MaterialTheme.colorScheme.background
    val onPage = MaterialTheme.colorScheme.onBackground
    val staging = stagingOf(s)
    val ground = rememberGround(s)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The picture moves slower than the page as it scrolls away (drawn only).
    val sinks = Modifier.graphicsLayer {
        translationY = if (still || listState.firstVisibleItemIndex > 0) 0f
        else listState.firstVisibleItemScrollOffset * 0.35f
    }
    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (staging == Staging.WIDE) (if (ground == null) Modifier.shimmer() else Modifier)
                else Modifier.drawBehind { drawRect(stage()) }.arabesque(MaterialTheme.colorScheme.primary),
            )
            .clickable(onClick = onOpen),
    ) {
        when (staging) {
            Staging.WIDE -> AsyncImage(s.backdrop, s.title, placeholder = ground, error = ground, contentScale = CropBars, modifier = Modifier.fillMaxSize().then(sinks))
            // A tall poster stands whole on its own colour instead of being cut to a wide strip.
            Staging.POSTER -> AsyncImage(
                s.poster, s.title, contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (wide) 40.dp else 118.dp)
                    .fillMaxHeight(if (wide) 0.8f else 0.62f).aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
                    .then(sinks).clip(Corners.card),
            )
            // Only a frame of the video: it stays in the dark, and the title is the picture.
            Staging.LETTERING -> AsyncImage(s.art ?: s.thumb, s.title, contentScale = CropBars, alpha = 0.3f,
                modifier = Modifier.fillMaxSize().then(sinks))
        }
        // Into the light at the bottom, where the text sits.
        Box(
            Modifier.fillMaxSize().drawBehind {
                val c = stage()
                // (Only where there is something to darken: large see-through areas cost time on every scroll frame.)
                val top = size.height * (if (wide) 0.12f else 0.3f)
                drawRect(Brush.verticalGradient(
                    0f to lerp(page, c, 0.5f).copy(alpha = 0f), 0.55f to lerp(page, c, 0.5f).copy(alpha = 0.84f), 1f to lerp(page, c, 0.6f),
                    startY = top, endY = size.height,
                ), Offset(0f, top), Size(size.width, size.height - top))
            },
        )
        Column(
            Modifier.align(Alignment.BottomStart).widthIn(max = 640.dp).fillMaxWidth()
                // The words run a little ahead of the picture while the slides move.
                .graphicsLayer {
                    if (!still) {
                        val away = i - pager.currentPage - pager.currentPageOffsetFraction
                        translationX = away * size.width * (if (rtl) -0.22f else 0.22f)
                    }
                }
                .padding(start = 16.dp, end = 16.dp, bottom = 26.dp),
        ) {
            if (reason != null) {
                Text(stringResource(reason), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val size = (if (staging == Staging.LETTERING) 44f else 34f) + (if (wide) 8f else 0f)
            Text(s.title, style = titleLettering(if (s.title.length > 18) size * 0.8f else size, shadow = false), color = onPage,
                maxLines = if (staging == Staging.LETTERING) 2 else 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    s.year?.let { localNumber(it) },
                    s.countries.firstOrNull()?.let { flagOf(it) },
                    s.genres.firstOrNull()?.let { genreLabel(it) },
                    plural(R.plurals.episodes_count, s.episodeCount, s.episodeCount),
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = onPage.copy(alpha = 0.8f),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // Room for a taste of the story on a tall wide screen (not on a phone lying down).
            s.story?.takeIf { wide && LocalConfiguration.current.screenHeightDp >= 600 }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = onPage.copy(alpha = 0.9f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(10.dp))
            // One strong button, and a round one that keeps it for later.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onPlay, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.watch_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalIconButton(onClick = onMyList, modifier = Modifier.size(48.dp)) {
                    Icon(if (listed) Icons.Filled.Check else Icons.Filled.Add,
                        stringResource(if (listed) R.string.remove_from_mylist else R.string.add_mylist))
                }
            }
        }
    }
}

/** The banner's height: [ratio] of its width, at most [max]. */
private fun Modifier.heroHeight(max: Dp, ratio: Float): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = minOf((w * ratio).toInt(), max.roundToPx())
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
    layout(w, h) { p.place(0, 0) }
}
