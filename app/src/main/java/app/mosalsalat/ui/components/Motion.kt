@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.mosalsalat.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.BoundsTransform
import app.mosalsalat.ui.theme.Motion
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush

/** Set by the navigation host so posters can fly between screens. */
val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** How a poster moves and grows on its way. */
private val Flight = BoundsTransform { _, _ -> Motion.cloth(Rect.VisibilityThreshold) }

/** Shared-element transition for a poster; [key] must be unique on screen. */
@Composable
fun Modifier.sharedPoster(key: String?): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalNavScope.current ?: return this
    if (key == null) return this
    return with(shared) {
        this@sharedPoster.sharedElement(rememberSharedContentState("poster:$key"), anim, boundsTransform = Flight)
    }
}

/** Animated grey placeholder shown behind images while they load. */
fun Modifier.shimmer(): Modifier = composed {
    // Animate only briefly while the image loads; a never-ending shimmer behind every
    // card kept the whole screen redrawing (slow scrolling, especially on TVs).
    var running by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(2500)
        running = false
    }
    val base = MaterialTheme.colorScheme.surfaceVariant
    if (!running) {
        drawBehind { drawRect(base) }
    } else {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val progress = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
            label = "shimmer-x",
        )
        val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
        drawBehind {
            val w = size.width
            val start = -w + 2 * w * progress.value
            drawRect(
                Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(start, 0f),
                    end = Offset(start + w, size.height),
                ),
            )
        }
    }
}

/** Whether the phone's animations are switched off (accessibility settings): decoration stays still then. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
    return remember {
        android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
