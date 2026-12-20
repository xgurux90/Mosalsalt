package app.mosalsalat.ui.components

import app.mosalsalat.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mosalsalat.core.Series
import coil3.compose.AsyncImage
import kotlin.math.cos
import kotlin.math.sin

/** Accent colour per kind, from the theme: series the accent, programmes the second colour, cartoons coral. */
@Composable
fun kindAccent(kind: String): Color = when (kind) {
    Series.KIND_SHOW -> MaterialTheme.colorScheme.tertiary
    Series.KIND_CARTOON -> Color(0xFFE8775A)
    else -> MaterialTheme.colorScheme.primary
}

/**
 * Shows the first image of [urls] that loads. YouTube's small grey "no image"
 * stand-in counts as missing.
 */
@Composable
fun FallbackImage(urls: List<String>, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    var i by remember(urls) { mutableIntStateOf(0) }
    if (urls.isEmpty()) return
    AsyncImage(
        model = urls[i.coerceAtMost(urls.lastIndex)],
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
        onError = { if (i < urls.lastIndex) i++ },
        onSuccess = { st ->
            if (st.result.image.width in 1..130 && i < urls.lastIndex) i++
        },
    )
}

/** Eight-pointed star (khatam) outline centred at [c]. */
private fun DrawScope.star(c: Offset, r: Float, color: Color, width: Float) {
    val path = Path()
    for (k in 0 until 16) {
        val radius = if (k % 2 == 0) r else r * 0.62f
        val a = Math.toRadians(k * 22.5 - 90).toFloat()
        val p = Offset(c.x + radius * cos(a), c.y + radius * sin(a))
        if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color, style = Stroke(width, join = StrokeJoin.Round))
}

/** Subtle Arabic geometric pattern behind content. */
fun Modifier.arabesque(color: Color, alpha: Float = 0.07f, tile: Dp = 46.dp): Modifier = drawBehind {
    val t = tile.toPx()
    val c = color.copy(alpha = alpha)
    val w = 1.dp.toPx()
    var y = 0f
    var row = 0
    while (y < size.height + t) {
        var x = if (row % 2 == 0) 0f else t / 2
        while (x < size.width + t) {
            star(Offset(x, y), t * 0.34f, c, w)
            drawCircle(c, t * 0.05f, Offset(x, y))
            x += t
        }
        y += t * 0.87f
        row++
    }
}

/** The badge kinds used across the app, so they all look alike. */
enum class BadgeStyle { NEW, RAMADAN, ONGOING, COMPLETE, COUNT, NEUTRAL }

@Composable
fun AppBadge(text: String, style: BadgeStyle, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (style) {
        BadgeStyle.NEW -> c.secondary to c.onSecondary
        BadgeStyle.RAMADAN -> c.tertiary.copy(alpha = 0.92f) to c.onTertiary
        BadgeStyle.ONGOING -> c.primary.copy(alpha = 0.92f) to c.onPrimary
        BadgeStyle.COMPLETE -> c.surfaceContainerHighest.copy(alpha = 0.85f) to c.onSurface
        BadgeStyle.COUNT -> c.primary to c.onPrimary
        BadgeStyle.NEUTRAL -> Color(0xB3000000) to Color.White
    }
    Box(modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(text, color = fg, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
    }
}

/** What the little TV in an empty / error screen shows. */
enum class EmptyArt { LIST, SEARCH, HISTORY, OFFLINE, STATS, SPARKLE }

/** The app's TV icon, drawn large, showing something that fits the empty screen. */
@Composable
fun EmptyIllustration(art: EmptyArt, modifier: Modifier = Modifier, size: Dp = 150.dp) {
    val gold = MaterialTheme.colorScheme.primary
    val bright = Color(0xFFFFE3A3)
    val screen = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = s * 0.035f
            // Soft glow.
            drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.28f), Color.Transparent)), s * 0.5f)
            // Antennae and stand.
            val top = s * 0.33f
            drawLine(gold, Offset(s * 0.5f, top), Offset(s * 0.39f, s * 0.2f), stroke, StrokeCap.Round)
            drawLine(gold, Offset(s * 0.5f, top), Offset(s * 0.62f, s * 0.19f), stroke, StrokeCap.Round)
            drawCircle(bright, stroke * 0.9f, Offset(s * 0.39f, s * 0.2f))
            drawCircle(bright, stroke * 0.9f, Offset(s * 0.62f, s * 0.19f))
            drawLine(gold, Offset(s * 0.41f, s * 0.84f), Offset(s * 0.59f, s * 0.84f), stroke, StrokeCap.Round)
            // Body.
            val l = s * 0.2f
            val r = s * 0.8f
            val b = s * 0.77f
            drawRoundRect(screen, Offset(l, top), Size(r - l, b - top), CornerRadius(s * 0.09f))
            drawRoundRect(gold, Offset(l, top), Size(r - l, b - top), CornerRadius(s * 0.09f), style = Stroke(stroke * 1.3f))
            val cx = s / 2
            val cy = (top + b) / 2
            val u = s * 0.1f
            val line = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (art) {
                EmptyArt.LIST -> {
                    val p = Path().apply {
                        moveTo(cx - u * 0.8f, cy - u * 1.1f); lineTo(cx + u * 0.8f, cy - u * 1.1f)
                        lineTo(cx + u * 0.8f, cy + u * 1.1f); lineTo(cx, cy + u * 0.45f)
                        lineTo(cx - u * 0.8f, cy + u * 1.1f); close()
                    }
                    drawPath(p, gold, style = line)
                    drawLine(bright, Offset(cx + u * 1.6f, cy - u * 1.2f), Offset(cx + u * 1.6f, cy - u * 0.5f), stroke, StrokeCap.Round)
                    drawLine(bright, Offset(cx + u * 1.25f, cy - u * 0.85f), Offset(cx + u * 1.95f, cy - u * 0.85f), stroke, StrokeCap.Round)
                }
                EmptyArt.SEARCH -> {
                    drawCircle(gold, u * 0.85f, Offset(cx - u * 0.25f, cy - u * 0.2f), style = line)
                    drawLine(gold, Offset(cx + u * 0.4f, cy + u * 0.45f), Offset(cx + u * 1.15f, cy + u * 1.15f), stroke * 1.3f, StrokeCap.Round)
                }
                EmptyArt.HISTORY -> {
                    drawCircle(gold, u * 1.1f, Offset(cx, cy), style = line)
                    drawLine(gold, Offset(cx, cy), Offset(cx, cy - u * 0.7f), stroke, StrokeCap.Round)
                    drawLine(gold, Offset(cx, cy), Offset(cx + u * 0.55f, cy + u * 0.3f), stroke, StrokeCap.Round)
                }
                EmptyArt.OFFLINE -> {
                    for (k in 0..2) {
                        val rr = u * (0.5f + k * 0.45f)
                        drawArc(gold.copy(alpha = 1f - k * 0.25f), 215f, 110f, false,
                            Offset(cx - rr, cy + u * 0.6f - rr), Size(rr * 2, rr * 2), style = line)
                    }
                    drawCircle(gold, stroke, Offset(cx, cy + u * 0.6f))
                    rotate(45f, Offset(cx + u * 1.2f, cy - u * 0.9f)) {
                        drawLine(Color(0xFFE5484D), Offset(cx + u * 0.9f, cy - u * 0.9f), Offset(cx + u * 1.5f, cy - u * 0.9f), stroke, StrokeCap.Round)
                        drawLine(Color(0xFFE5484D), Offset(cx + u * 1.2f, cy - u * 1.2f), Offset(cx + u * 1.2f, cy - u * 0.6f), stroke, StrokeCap.Round)
                    }
                }
                EmptyArt.STATS -> {
                    listOf(0.5f, 1.0f, 0.75f, 1.4f).forEachIndexed { k, h ->
                        val x = cx - u * 1.2f + k * u * 0.8f
                        drawLine(if (k == 3) bright else gold, Offset(x, cy + u), Offset(x, cy + u - h * u * 1.3f), stroke * 1.6f, StrokeCap.Round)
                    }
                }
                EmptyArt.SPARKLE -> {
                    star(Offset(cx, cy), u * 1.1f, gold, stroke)
                    drawCircle(bright, stroke * 0.8f, Offset(cx + u * 1.5f, cy - u * 0.9f))
                    drawCircle(bright, stroke * 0.6f, Offset(cx - u * 1.6f, cy + u * 0.7f))
                }
            }
        }
    }
}

/**
 * First launch: the catalog is downloading. Shows the app's TV, a progress bar with
 * the percentage, and that this happens only once.
 */
@Composable
fun FirstLoad(progress: Float?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().arabesque(MaterialTheme.colorScheme.primary, 0.05f, 48.dp).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyIllustration(EmptyArt.SPARKLE, size = 170.dp)
        Text(stringResource(R.string.first_load_title), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().height(6.dp))
            Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        } else {
            LinearProgressIndicator(modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().height(6.dp))
        }
        Text(stringResource(R.string.first_load_body), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp))
    }
}
