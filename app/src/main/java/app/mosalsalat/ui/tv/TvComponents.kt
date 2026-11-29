package app.mosalsalat.ui.tv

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mosalsalat.core.Series
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.components.shimmer
import coil.compose.AsyncImage

/** Remote-friendly focus look: grows and gets a bright border when selected. */
@Composable
fun Modifier.tvFocus(
    shape: RoundedCornerShape = RoundedCornerShape(12.dp),
    scale: Float = 1.08f,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) scale else 1f, label = "tv-focus")
    val interaction = remember { MutableInteractionSource() }
    return this
        .scale(s)
        .border(
            if (focused) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.dp, Color.Transparent),
            shape,
        )
        .clip(shape)
        .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Poster card for TV rows. */
@Composable
fun TvPosterCard(
    series: Series,
    onFocus: (Series) -> Unit,
    onClick: () -> Unit,
    width: Dp = 150.dp,
    modifier: Modifier = Modifier,
    focusModifier: Modifier = Modifier,
) {
    Column(if (width > 0.dp) modifier.width(width) else modifier.fillMaxWidth()) {
        Box(focusModifier.tvFocus(onFocus = { if (it) onFocus(series) }, onClick = onClick)) {
            PosterImage(series, Modifier.fillMaxWidth())
        }
        Text(
            series.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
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
    onFocus: (Boolean) -> Unit = {},
    width: Dp = 260.dp,
    badge: ImageVector? = null,
    focusModifier: Modifier = Modifier,
) {
    Column(Modifier.width(width)) {
        Box(
            focusModifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocus(onFocus = onFocus, onClick = onClick)
                .shimmer(),
        ) {
            AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp)
                    .background(MaterialTheme.colorScheme.primary))
            }
            if (badge != null) {
                Icon(badge, null, tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Titled horizontal row of posters. */
@Composable
fun TvSeriesRow(
    title: String,
    items: List<Series>,
    onFocus: (Series) -> Unit,
    onOpen: (Series) -> Unit,
    firstFocus: FocusRequester? = null,
) {
    if (items.isEmpty()) return
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { i, s ->
                TvPosterCard(s, onFocus, onClick = { onOpen(s) },
                    focusModifier = if (i == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
            }
        }
    }
}

/** Focusable pill button for TV (play, My List, ...). */
@Composable
fun TvButton(text: String, icon: ImageVector?, onClick: () -> Unit, primary: Boolean = false, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> MaterialTheme.colorScheme.primary
        primary -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .tvFocus(RoundedCornerShape(50), scale = 1.05f, onFocus = { focused = it }, onClick = onClick)
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.titleSmall)
    }
}

/** Keeps focus inside an element that can't otherwise take it (used for empty states). */
fun Modifier.tvFocusTrap(): Modifier = this.focusable()
