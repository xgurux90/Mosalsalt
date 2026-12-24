package app.mosalsalat.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.Season
import app.mosalsalat.core.StarGrid
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.localNumber
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.theme.Effects
import app.mosalsalat.ui.theme.rememberEffects
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** How much of each episode has been seen: 1 watched, 0 not started. */
fun starsOf(season: Season, user: UserData): List<Float> =
    season.episodes.map { if (it.v in user.watched) 1f else user.progress[it.v]?.fraction ?: 0f }

/**
 * A season as a panel of eight-pointed stars, one for each episode: watched ones are lit in the
 * series' colour, a started one as far as it was watched, and the one to watch now has a bright
 * edge. When all are watched the stars are joined and a light runs across them once.
 * The words under it say the same, and a screen reader meets one element.
 */
@Composable
fun StarPanel(
    stars: List<Float>,
    current: Int?,
    color: Color,
    modifier: Modifier = Modifier,
    maxStar: Dp = 34.dp,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val grid = StarGrid.of(stars.size) ?: return
    val watched = stars.count { it >= 1f }
    val complete = watched == stars.size
    val effects = rememberEffects()
    val run = remember { Animatable(0f) }
    LaunchedEffect(complete, effects) {
        if (complete && effects != Effects.STILL) run.animateTo(1f, tween(1_100, delayMillis = 250, easing = FastOutSlowInEasing))
    }
    Column(
        modifier
            .clip(Corners.card)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { }
            .padding(6.dp),
    ) {
        StarGridDrawing(grid, stars, current, color, complete, { run.value },
            Modifier.widthIn(max = maxStar * grid.columns).fillMaxWidth().aspectRatio(grid.columns / grid.rows.toFloat()))
        Text(
            androidx.compose.ui.res.stringResource(R.string.stars_watched, localNumber(watched), localNumber(stars.size)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
        )
    }
}

/** The drawing alone, with the light at [run] (0 to 1) of its way across. */
@Composable
internal fun StarGridDrawing(
    grid: StarGrid, stars: List<Float>, current: Int?, color: Color, complete: Boolean, run: () -> Float, modifier: Modifier,
) {
    val unlit = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val bright = MaterialTheme.colorScheme.onSurface
    Spacer(
        modifier.drawWithCache {
            val cell = size.width / grid.columns
            val rtl = layoutDirection == LayoutDirection.Rtl
            val centres = List(grid.count) { i ->
                val c = grid.column(i) + 0.5f
                Offset(if (rtl) size.width - c * cell else c * cell, (grid.row(i) + 0.5f) * cell)
            }
            val r = cell * 0.4f
            val star = khatam(r)
            val line = Stroke((cell * 0.045f).coerceIn(1f, 2.dp.toPx()), join = StrokeJoin.Round)
            val edge = Stroke(line.width * 2f, join = StrokeJoin.Round)
            val links = if (complete) grid.links() else emptyList()
            val pale = lerp(color, Color.White, 0.65f)
            // All the unlit ones, and all the lit ones, as one shape each: two draws instead of one per episode.
            fun together(which: (Float) -> Boolean) = Path().apply {
                centres.forEachIndexed { i, c -> if (which(stars[i])) addPath(star, c) }
            }
            val dark = together { it <= 0f }
            val lit = together { it >= 1f }
            onDrawBehind {
                links.forEach { (a, b) -> drawLine(color.copy(alpha = 0.8f), centres[a], centres[b], line.width * 1.6f) }
                val t = run()
                // Along the reading direction, from before the first star to past the last.
                val at = if (t <= 0f || t >= 1f) null else size.width * (if (rtl) 1.2f - 1.4f * t else 1.4f * t - 0.2f)
                drawPath(dark, unlit, style = line)
                if (at == null) drawPath(lit, color)
                centres.forEachIndexed { i, c ->
                    val seen = stars[i]
                    // Drawn above already, unless the light is passing or it has the bright edge.
                    if ((seen <= 0f && i != current) || (seen >= 1f && at == null)) return@forEachIndexed
                    val glow = at?.let { (1f - abs(c.x - it) / (size.width * 0.18f)).coerceAtLeast(0f) } ?: 0f
                    translate(c.x, c.y) {
                        when {
                            seen >= 1f -> drawPath(star, if (glow > 0f) lerp(color, pale, glow) else color)
                            seen > 0f -> clipRect(-r, r - 2 * r * seen, r, r) { drawPath(star, color) }
                        }
                        if (seen > 0f && seen < 1f) drawPath(star, color, style = line)
                        if (i == current && seen < 1f) drawPath(star, bright, style = edge)
                    }
                }
            }
        },
    )
}

/** The eight-pointed star of two squares, around (0, 0). */
private fun khatam(r: Float) = Path().apply {
    for (k in 0 until 16) {
        val radius = if (k % 2 == 0) r else r * 0.765f
        val a = Math.toRadians(k * 22.5 - 90)
        val x = radius * cos(a).toFloat()
        val y = radius * sin(a).toFloat()
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
