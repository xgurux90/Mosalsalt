package app.mosalsalat.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.theme.Effects
import app.mosalsalat.ui.theme.colorSchemeFor
import app.mosalsalat.ui.theme.rememberEffects
import app.mosalsalat.ui.theme.titleLettering
import kotlin.math.PI
import kotlin.math.sin

/**
 * The curtain between a series and its player. It belongs to the change of page only:
 *
 * * the player's page opens under it at once, so an episode starts as soon as it would without it;
 * * it hurries when the video starts loading and is gone the moment it plays: nothing of ours ever
 *   lies over YouTube's playing video;
 * * going on to the next episode, links from outside and "play on TV" don't use it.
 */
object Curtain {
    class Start(val seriesId: String, val videoId: String)

    /** An episode has just been started from inside the app. */
    var start by mutableStateOf<Start?>(null)
        private set
    internal var hurry by mutableStateOf(false)
        private set

    fun raise(seriesId: String, videoId: String) { hurry = false; start = Start(seriesId, videoId) }

    /** The video is loading: open now, without the pause. */
    fun hurry() { if (start != null) hurry = true }

    /** The video plays, or the player was left: gone at once. */
    fun clear() { start = null; hurry = false }
}

private const val CLOSE_MS = 210
private const val HOLD_MS = 130
private const val OPEN_MS = 340

/** Draws [Curtain] over the whole app while it is moving. Takes no touches. */
@Composable
fun CurtainHost() {
    val start = Curtain.start ?: return
    val container = LocalContainer.current
    val effects = rememberEffects()
    if (effects != Effects.FULL || !container.settings.curtain) {
        LaunchedEffect(start) { Curtain.clear() }
        return
    }
    val series = container.catalog.state.value.index?.byId?.get(start.seriesId)
    val closed = remember(start) { Animatable(0f) }
    LaunchedEffect(start) {
        closed.animateTo(1f, tween(CLOSE_MS, easing = FastOutSlowInEasing))
        closed.animateTo(0f, tween(OPEN_MS, delayMillis = HOLD_MS, easing = FastOutSlowInEasing))
        Curtain.clear()
    }
    if (Curtain.hurry) LaunchedEffect(start) {
        closed.animateTo(0f, tween(180))
        Curtain.clear()
    }
    // (Programmes have no episode number worth announcing.)
    val number = series?.takeIf { !it.isShow }?.find(start.videoId)?.episode?.n
    CurtainFrame(curtainColour(series), number?.let { stringResource(R.string.episode_n, it) }, Modifier.fillMaxSize()) { closed.value }
}

/** Velvet in the series' colour, or the app's own wine red. */
internal fun curtainColour(series: Series?): Color =
    lerp(series?.color?.let { Color(0xFF000000.toInt() or it) } ?: Color(0xFF8C1D3A), Color(0xFF6B1230), 0.65f)

/** The two halves [closed] (0 open to 1 shut), with [label] on a gold-edged plate while they are together; [seam]: the gold line stays where they meet. */
@Composable
internal fun CurtainFrame(colour: Color, label: String?, modifier: Modifier = Modifier, seam: Boolean = true, closed: () -> Float) {
    Box(modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Spacer(Modifier.fillMaxSize().drawBehind {
            val c = closed()
            if (c <= 0f) return@drawBehind
            val gold = if (seam) 0.8f else 0.8f * (1f - c)
            half(colour, c, gold)
            scale(-1f, 1f) { half(colour, c, gold) }
        })
        if (label != null) {
            Text(label, style = titleLettering(40f), color = Color(0xFFF3C969),
                modifier = Modifier.graphicsLayer { alpha = ((closed() - 0.86f) / 0.14f).coerceIn(0f, 1f) }
                    .background(lerp(colour, Color.Black, 0.6f), Corners.pill)
                    .border(1.5.dp, Color(0xFFF3C969), Corners.pill)
                    .padding(horizontal = 28.dp, vertical = 6.dp))
        }
    }
}

/** The left half: folds that gather as it opens, its edge trailing behind at the bottom. */
private fun DrawScope.half(colour: Color, closed: Float, gold: Float) {
    val w = size.width / 2 * closed
    val trail = w * 0.16f * sin(closed * PI).toFloat()
    val cloth = Path().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        quadraticTo(w, size.height * 0.6f, w - trail, size.height)
        lineTo(0f, size.height)
        close()
    }
    val dark = lerp(colour, Color.Black, 0.55f)
    val shine = lerp(colour, Color.White, 0.14f)
    drawPath(cloth, Brush.horizontalGradient(
        0f to dark, 0.3f to colour, 0.5f to shine, 0.7f to colour, 1f to dark,
        startX = 0f, endX = (w / FOLDS).coerceAtLeast(1f), tileMode = TileMode.Repeated,
    ))
    // Darker towards the top, as if lit from the stage.
    drawPath(cloth, Brush.verticalGradient(0f to Color(0x80000000), 0.5f to Color.Transparent))
    val edge = Path().apply {
        moveTo(w, 0f)
        quadraticTo(w, size.height * 0.6f, w - trail, size.height)
    }
    if (gold > 0f) drawPath(edge, Color(0xFFF3C969).copy(alpha = gold), style = Stroke(2.dp.toPx()))
}

private const val FOLDS = 6

/**
 * The curtain closing behind the card at the end of a series, and staying shut. The cloth is dark
 * in every theme, so [content] is in the dark default theme's colours (Paper's ink would be lost on it).
 */
@Composable
fun ClosingCurtain(series: Series, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val full = rememberEffects() == Effects.FULL
    val closed = remember { Animatable(if (full) 0f else 1f) }
    LaunchedEffect(Unit) { if (full) closed.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
    Box(modifier) {
        CurtainFrame(curtainColour(series), null, Modifier.fillMaxSize(), seam = false) { closed.value }
        // The words stand on this, whatever the colour of the cloth.
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.62f * closed.value)) })
        val colours = colorSchemeFor(Settings.THEME_VELVET)
        MaterialTheme(colorScheme = colours, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            CompositionLocalProvider(LocalContentColor provides colours.onBackground, content = content)
        }
    }
}
