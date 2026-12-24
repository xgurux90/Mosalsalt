package app.mosalsalat.ui.tv

import app.mosalsalat.ui.theme.Motion
import app.mosalsalat.ui.theme.Corners
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick

import androidx.compose.ui.semantics.heading

import androidx.compose.ui.semantics.semantics

import app.mosalsalat.ui.components.SafePinning
import app.mosalsalat.ui.plural
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.ui.components.AppBadge
import app.mosalsalat.ui.components.BadgeStyle
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.shimmer
import coil3.compose.AsyncImage

/**
 * Remote-friendly focus look: the item lifts, grows and glows gold. Holding OK
 * calls [onLongClick] (quick menu) instead of [onClick].
 */
@Composable
fun Modifier.tvFocus(
    shape: RoundedCornerShape = Corners.card,
    scale: Float = 1.08f,
    glow: Boolean = true,
    onFocus: (Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    /** Fixed focus colour (the side menu); by default the colour of the series on screen. */
    accentColor: Color? = null,
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    var longPressed by remember { mutableStateOf(false) }
    // Animated values are read inside graphicsLayer / draw only, so focus moves don't
    // recompose the card; only the focused card reads the series colour.
    val s = animateFloatAsState(if (focused) scale else 1f, Motion.tap(), label = "tv-focus")
    val elevation = animateFloatAsState(if (focused && glow) 1f else 0f, label = "tv-glow")
    val accentState = LocalTvAccent.current
    val accent = if (focused) accentColor ?: accentState.value else Color.Transparent
    val interaction = remember { MutableInteractionSource() }
    return this
        .graphicsLayer {
            scaleX = s.value
            scaleY = s.value
            val e = elevation.value
            shadowElevation = 22.dp.toPx() * e
            this.shape = shape
            clip = false
            ambientShadowColor = accent
            spotShadowColor = accent
        }
        .border(if (focused) BorderStroke(3.dp, accent) else BorderStroke(0.dp, Color.Transparent), shape)
        .clip(shape)
        .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
        .onPreviewKeyEvent { e ->
            if (onLongClick == null) return@onPreviewKeyEvent false
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (!ok) return@onPreviewKeyEvent false
            when (e.type) {
                KeyEventType.KeyDown -> {
                    val native: AndroidKeyEvent = e.nativeKeyEvent
                    if (!longPressed && (native.isLongPress || native.repeatCount >= 1)) {
                        longPressed = true
                        onLongClick()
                    }
                    longPressed
                }
                KeyEventType.KeyUp -> if (longPressed) { longPressed = false; true } else false
                else -> false
            }
        }
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        // Screen readers: holding OK (quick menu) is offered as the long-press action.
        .then(if (onLongClick != null) Modifier.semantics { onLongClick { onLongClick(); true } } else Modifier)
}

/** Dims a card while another row has focus, without recomposing it. */
@Composable
private fun Modifier.rowDim(focused: Boolean): Modifier {
    val active = LocalRowActive.current || focused
    val a = animateFloatAsState(if (active) 1f else 0.55f, label = "row-dim")
    return graphicsLayer { alpha = a.value }
}

/** Soft dark glow behind text that sits on artwork. */
val TextOnArt = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 2f), 14f)

/** "2019 • 30 ح • 🇸🇾 • ★ 7.9" */
@Composable
fun tvMetaLine(series: Series): String {
    val parts = mutableListOf<String>()
    series.year?.let { parts += app.mosalsalat.ui.localNumber(it) }
    if (series.episodeCount > 0) parts += stringResource(R.string.episodes_short, series.episodeCount)
    if (series.isEnglish) parts += "EN" else series.countries.firstOrNull()?.let { parts += flagOf(it) }
    series.rating?.takeIf { it > 0 }?.let { parts += "★ " + app.mosalsalat.ui.localDecimal(it) }
    return parts.joinToString(" • ")
}

/** Poster card for TV rows; the focused card shows year, episodes, country and rating under it. */
@Composable
fun TvPosterCard(
    series: Series,
    onFocus: (Series) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 140.dp,
    focusModifier: Modifier = Modifier,
    newEpisodes: Int = 0,
    /** Shown on the poster instead of the count of new episodes (a time, "Out now"). */
    badge: String? = null,
) {
    val chrome = LocalTvChrome.current
    var focused by remember { mutableStateOf(false) }
    SafePinning {
        Column((if (width > 0.dp) modifier.width(width) else modifier.fillMaxWidth()).rowDim(focused)) {
            Box(
                focusModifier.tvFocus(
                    onFocus = { focused = it; if (it) onFocus(series) },
                    onLongClick = { chrome.quickMenu = series },
                    onClick = onClick,
                ),
            ) {
                PosterImage(series, Modifier.fillMaxWidth())
                val mark = badge ?: if (newEpisodes > 0) plural(R.plurals.new_episodes_badge, newEpisodes, newEpisodes) else null
                if (mark != null) {
                    AppBadge(mark, BadgeStyle.COUNT,
                        Modifier.align(Alignment.TopStart).padding(6.dp))
                }
            }
            Text(
                series.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            )
            // Reserved space, so rows don't jump when the line appears.
            Text(
                app.mosalsalat.ui.components.activityLine(series) ?: tvMetaLine(series),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp).alpha(if (focused) 1f else 0f),
            )
        }
    }
}

/** Wide 16:9 card (episodes, continue watching). */
@Composable
fun TvWideCard(
    image: String?,
    title: String,
    subtitle: String?,
    progress: Float,
    onClick: () -> Unit,
    /** Applied to the focusable picture (focus restore / first-of-row targets). */
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit = {},
    width: Dp = 260.dp,
    badge: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    SafePinning {
        Column(Modifier.width(width).rowDim(focused)) {
            Box(
                modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .tvFocus(onFocus = { focused = it; onFocus(it) }, onLongClick = onLongClick, onClick = onClick)
                    // The texts sit under the picture, outside the part that takes focus: read them out here.
                    .semantics { contentDescription = listOfNotNull(title, subtitle).joinToString(", ") }
                    .shimmer(),
            ) {
                AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (progress > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x66FFFFFF)))
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(5.dp)
                        .background(MaterialTheme.colorScheme.primary))
                }
                if (badge != null) {
                    Icon(badge, null, tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp))
                }
            }
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(top = 8.dp))
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Row title + horizontal list that dims while another row has focus and keeps its place. */
@Composable
fun TvRowFrame(title: String, content: @Composable () -> Unit) {
    var active by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 20.dp).onFocusChanged { active = it.hasFocus }) {
        val color by animateColorAsState(
            if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant, label = "row-title",
        )
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color,
            modifier = Modifier.padding(start = TvPadH, bottom = 10.dp).semantics { heading() })
        CompositionLocalProvider(LocalRowActive provides active) {
            TvPivot(leading = TvPadH) { content() }
        }
    }
}

/** Titled horizontal row of posters. */
@Composable
fun TvSeriesRow(
    title: String,
    rowKey: String,
    items: List<Series>,
    memory: TvScreenMemory,
    onFocus: (Series) -> Unit,
    onOpen: (Series) -> Unit,
    firstFocus: FocusRequester? = null,
    newEpisodes: (Series) -> Int = { 0 },
    badge: (Series) -> String? = { null },
    ranked: Boolean = false,
) {
    if (items.isEmpty()) return
    TvRowFrame(title) {
        LazyRow(
            state = memory.row(rowKey),
            contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(items, key = { _, it -> it.id }, contentType = { _, _ -> "card" }) { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ranked) {
                        app.mosalsalat.ui.components.RankNumber(
                            i + 1, size = 120.sp, modifier = Modifier.offset(x = 14.dp).padding(bottom = 36.dp),
                        )
                    }
                    TvPosterCard(
                        s,
                        onFocus = { memory.onFocused(rowKey, s.id, i); onFocus(it) },
                        onClick = { onOpen(s) },
                        focusModifier = memory.modifierFor(rowKey, s.id, i)
                            .then(if (i == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier),
                        newEpisodes = newEpisodes(s),
                        badge = badge(s),
                    )
                }
            }
        }
    }
}

/** Focusable pill button for TV (play, My List, ...). */
@Composable
fun TvButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onFocus: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> MaterialTheme.colorScheme.primary
        primary -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
    }
    val fg = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    SafePinning {
        Row(
            modifier
                .tvFocus(Corners.pill, scale = 1.06f, onFocus = { focused = it; onFocus(it) }, onClick = onClick)
                .background(bg, Corners.pill)
                .padding(horizontal = 24.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = fg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Keeps focus inside an element that can't otherwise take it (used for empty states). */
fun Modifier.tvFocusTrap(): Modifier = this.focusable()
