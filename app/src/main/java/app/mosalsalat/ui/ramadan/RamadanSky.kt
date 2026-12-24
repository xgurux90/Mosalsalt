package app.mosalsalat.ui.ramadan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.mosalsalat.core.Moon
import app.mosalsalat.core.RamadanSeason
import app.mosalsalat.core.lanternsLit
import app.mosalsalat.core.nights
import app.mosalsalat.ui.theme.Effects
import app.mosalsalat.ui.theme.rememberEffects
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal val MoonGold = Color(0xFFF6D98B)
private val Lit = Color(0xFFFFC65C)
private val Unlit = Color(0x40F6D98B)
private val City = Color(0xFF07131F)

/** Height of the city and its lanterns at the bottom of the sky: texts stay above it. */
val SKYLINE = 56.dp

/**
 * The night sky of the season: the moon as it is that evening, a city below, and a string of
 * lanterns, one lit for each night so far. A picture: the texts beside it say the same.
 * Shapes are worked out once; only the stars change, for a few seconds, on devices that can.
 */
@Composable
fun RamadanSky(season: RamadanSeason, today: Long, modifier: Modifier = Modifier, moon: Dp = 22.dp) {
    val age = remember(season, today) { Moon.age(season, today) }
    val lit = remember(season, today) { season.lanternsLit(today) }
    val full = rememberEffects() == Effects.FULL
    val time = remember { Animatable(0f) }
    LaunchedEffect(full) { if (full) time.animateTo(1f, tween(8_000, easing = LinearEasing)) }
    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val rtl = layoutDirection == LayoutDirection.Rtl
            val sky = Brush.verticalGradient(
                0f to Color(0xFF081627), 0.55f to Color(0xFF15394C), 0.86f to Color(0xFF4A3A2E), 1f to Color(0xFF6B4524),
            )
            val random = Random(27)
            val stars = List(46) { Star(random.nextFloat() * w, random.nextFloat() * h * 0.66f, 0.4f + random.nextFloat(), random.nextFloat()) }
            val r = moon.toPx()
            val at = Offset(if (rtl) r * 2.1f else w - r * 2.1f, r * 1.9f)
            val crescent = moonPath(at, r, age)
            val glow = Brush.radialGradient(listOf(MoonGold.copy(alpha = 0.30f), Color.Transparent), at, r * 3.2f)
            val city = cityPath(w, h, SKYLINE.toPx())
            // The string of lanterns hangs across, the first night at the side reading starts.
            val n = season.nights
            val side = 14.dp.toPx()
            val top = h - SKYLINE.toPx() * 0.92f
            fun point(i: Float): Offset {
                val t = i / (n - 1)
                val x = side + (w - 2 * side) * (if (rtl) 1 - t else t)
                return Offset(x, top + 9.dp.toPx() * abs(sin(t * PI * 3)).toFloat())
            }
            val string = Path().apply {
                moveTo(point(0f).x, point(0f).y)
                for (i in 1..(n - 1) * 2) point(i / 2f).let { lineTo(it.x, it.y) }
            }
            val lanterns = List(n) { point(it.toFloat()) }
            // (On a very wide sky they don't grow with it.)
            val size1 = ((w - 2 * side) / n * 0.30f).coerceAtMost(5.dp.toPx())
            val lantern = lanternPath(size1)
            val line = 1.dp.toPx()
            onDrawBehind {
                drawRect(sky)
                val t = time.value
                stars.forEach { s ->
// Each at its own moment; still at the beginning and the end.
                    val twinkle = 1f - 0.45f * sin(PI * t).toFloat() * (0.5f + 0.5f * cos(2 * PI * (t * 4 + s.phase)).toFloat())
                    drawCircle(Color.White.copy(alpha = 0.55f * twinkle * s.size.coerceAtMost(1f)), s.size * line, Offset(s.x, s.y))
                }
                drawCircle(glow, r * 3.2f, at)
                drawCircle(MoonGold.copy(alpha = 0.10f), r, at)
                // The setting crescent of these latitudes lies back a little.
                rotate(if (Moon.growing(age)) 28f else -28f, at) {
                    scale(if (Moon.growing(age)) 1f else -1f, 1f, at) { drawPath(crescent, MoonGold) }
                }
                drawPath(city, City)
                drawPath(string, Unlit, style = Stroke(line))
                lanterns.forEachIndexed { i, p -> drawLantern(lantern, p, size1, i < lit) }
            }
        },
    )
}

private class Star(val x: Float, val y: Float, val size: Float, val phase: Float)

private fun DrawScope.drawLantern(path: Path, at: Offset, r: Float, on: Boolean) {
    if (on) drawCircle(Lit.copy(alpha = 0.22f), r * 2.4f, Offset(at.x, at.y + r * 1.6f))
    translate(at.x, at.y) { drawPath(path, if (on) Lit else Unlit) }
}

/** A small six-sided lantern hanging from (0, 0). */
private fun lanternPath(r: Float) = Path().apply {
    moveTo(0f, 0f)
    lineTo(r * 0.45f, r * 0.7f)
    lineTo(r, r * 1.3f)
    lineTo(r * 0.6f, r * 2.7f)
    lineTo(-r * 0.6f, r * 2.7f)
    lineTo(-r, r * 1.3f)
    lineTo(-r * 0.45f, r * 0.7f)
    close()
}

/** The lit part of a moon of [age] days at [c], lit on the right (mirrored by the caller when it shrinks). */
internal fun moonPath(c: Offset, r: Float, age: Double): Path {
    val k = cos(2 * PI * age / Moon.MONTH)            // 1 new, 0 half, -1 full
    // Never thinner than can be seen: the first night's crescent is what everyone looks for.
    val half = r * abs(k).toFloat().coerceIn(0.02f, if (k > 0) 0.86f else 1f)
    return Path().apply {
        moveTo(c.x, c.y - r)
        arcTo(Rect(c, r), -90f, 180f, false)
        arcTo(Rect(Offset(c.x - half, c.y - r), Size(half * 2, r * 2)), 90f, if (k >= 0) -180f else 180f, false)
        close()
    }
}

/** Domes, minarets and roofs along the bottom, [height] at the highest. */
private fun cityPath(w: Float, h: Float, height: Float): Path = Path().apply {
    val u = height / 10
    addRect(Rect(0f, h - u * 1.4f, w, h))
    var x = -u * 2
    var i = 0
    while (x < w + u * 4) {
        when (i % 5) {
            0 -> addRect(Rect(x, h - u * 2.6f, x + u * 5, h))
            1 -> {   // a dome
                addRect(Rect(x, h - u * 2.4f, x + u * 6, h))
                addOval(Rect(x + u * 0.6f, h - u * 4.6f, x + u * 5.4f, h - u * 0.4f))
                addRect(Rect(x + u * 2.9f, h - u * 5.5f, x + u * 3.1f, h - u * 4.4f))
            }
            2 -> {   // a minaret
                addRect(Rect(x + u * 0.5f, h - u * 5.4f, x + u * 1.5f, h))
                addRect(Rect(x + u * 0.1f, h - u * 4.4f, x + u * 1.9f, h - u * 4f))
                moveTo(x + u * 0.4f, h - u * 5.4f)
                lineTo(x + u, h - u * 6.9f)
                lineTo(x + u * 1.6f, h - u * 5.4f)
                close()
            }
            3 -> addRect(Rect(x, h - u * 3.2f, x + u * 4, h))
            else -> addRect(Rect(x, h - u * 2f, x + u * 6, h))
        }
        x += u * floatArrayOf(5f, 6f, 2f, 4f, 6f)[i % 5]
        i++
    }
}
