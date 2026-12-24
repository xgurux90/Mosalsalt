package app.mosalsalat.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import app.mosalsalat.ui.theme.Effects
import app.mosalsalat.ui.theme.rememberEffects

/** A pen: sets off, hurries, and lifts gently. */
private val Pen = CubicBezierEasing(0.35f, 0.1f, 0.3f, 1f)

/**
 * A title that appears as if it were being written: from right to left in Arabic, left to right
 * in English, line after line, with a glint where the pen is. Once per visit; on small devices,
 * in light mode and with animations off it is simply there. The text is laid out and readable to
 * screen readers from the start: only what is drawn is uncovered.
 */
@Composable
fun WrittenTitle(title: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, maxLines: Int = 2) {
    val full = rememberEffects() == Effects.FULL
    var written by rememberSaveable(title) { mutableStateOf(!full) }
    if (written) {
        Text(title, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val pen = remember(title) { Animatable(0f) }
    LaunchedEffect(title) {
        pen.animateTo(1f, tween(800, delayMillis = 140, easing = Pen))
        written = true
    }
    TitleBeingWritten(title, style, modifier, color, maxLines) { pen.value }
}

/** The title with [pen] (0 to 1) of it written. */
@Composable
internal fun TitleBeingWritten(title: String, style: TextStyle, modifier: Modifier, color: Color, maxLines: Int, pen: () -> Float) {
    val laidOut = remember(title) { arrayOfNulls<TextLayoutResult>(1) }
    val glint = MaterialTheme.colorScheme.primary
    Text(
        title, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { laidOut[0] = it },
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val text = laidOut[0] ?: return@drawWithContent
                val t = pen() * text.lineCount
                val soft = size.height / text.lineCount * 0.6f
                for (i in 0 until text.lineCount) {
                    val top = if (i == 0) 0f else text.getLineTop(i)
                    val bottom = if (i == text.lineCount - 1) size.height else text.getLineBottom(i)
                    val area = Size(size.width, bottom - top)
                    val k = (t - i).coerceIn(0f, 1f)
                    if (k >= 1f) continue
                    val rtl = text.getParagraphDirection(text.getLineStart(i)) == ResolvedTextDirection.Rtl
                    // The pen goes from one end of the line to past the other.
                    val left = text.getLineLeft(i)
                    val right = text.getLineRight(i)
                    val x = if (rtl) right - (right - left + soft) * k else left + (right - left + soft) * k
                    val mask = if (rtl) {
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = x, endX = x + soft)
                    } else {
                        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = x - soft, endX = x)
                    }
                    drawRect(mask, Offset(0f, top), area, blendMode = BlendMode.DstIn)
                    if (k > 0f) {
                        // Only on the letters: wet ink under the pen.
                        val ink = Brush.horizontalGradient(
                            listOf(Color.Transparent, glint, Color.Transparent), startX = x - soft, endX = x + soft)
                        drawRect(ink, Offset(0f, top), area, blendMode = BlendMode.SrcAtop)
                    }
                }
            },
    )
}
