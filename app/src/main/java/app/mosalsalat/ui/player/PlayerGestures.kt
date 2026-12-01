package app.mosalsalat.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Touch input that is also passed on to the views underneath (here: YouTube's player,
 * whose own controls keep working). Events are only watched, never consumed.
 */
private class SharedPointerInputNode(var handler: suspend PointerInputScope.() -> Unit) :
    DelegatingNode(), PointerInputModifierNode {
    val input = delegate(SuspendingPointerInputModifierNode { handler.invoke(this) })
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) =
        input.onPointerEvent(pointerEvent, pass, bounds)
    override fun onCancelPointerInput() = input.onCancelPointerInput()
    override fun sharePointerInputWithSiblings() = true
}

private data class SharedPointerInputElement(val key: Any?, val handler: suspend PointerInputScope.() -> Unit) :
    ModifierNodeElement<SharedPointerInputNode>() {
    override fun create() = SharedPointerInputNode(handler)
    override fun update(node: SharedPointerInputNode) {
        node.handler = handler
        node.input.resetPointerInputHandler()
    }
    override fun equals(other: Any?) = other is SharedPointerInputElement && other.key == key
    override fun hashCode() = key.hashCode()
}

private fun Modifier.sharedPointerInput(key: Any?, handler: suspend PointerInputScope.() -> Unit) =
    this then SharedPointerInputElement(key, handler)

private enum class Feedback { BACK, FORWARD, BRIGHTNESS, VOLUME }

/**
 * Over the video: double-tap the right side to skip 10 s ahead, the left side to go back
 * 10 s (mirrored in Arabic); swipe up or down on the left for brightness, on the right
 * for volume. A single tap calls [onTap] (shows the app's own buttons). [enabled] false
 * while the screen is locked.
 */
@Composable
fun PlayerGestureLayer(onSeek: (Int) -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val context = LocalContext.current
    val activity = remember(context) {
        var c: Context? = context
        while (c is android.content.ContextWrapper && c !is Activity) c = c.baseContext
        c as? Activity
    }
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slop = with(LocalDensity.current) { 24.dp.toPx() }
    val seek by rememberUpdatedState(onSeek)
    val tap by rememberUpdatedState(onTap)

    var feedback by remember { mutableStateOf(Feedback.FORWARD) }
    var visible by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf("") }
    var shownAt by remember { mutableLongStateOf(0L) }
    var seekTotal by remember { mutableIntStateOf(0) }
    LaunchedEffect(shownAt) {
        if (shownAt == 0L) return@LaunchedEffect
        delay(700)
        visible = false
        seekTotal = 0
    }
    // The brightness chosen here only lasts while the player is open.
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { w ->
                w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
        }
    }

    Box(
        modifier.fillMaxSize().sharedPointerInput(enabled) {
            if (!enabled) return@sharedPointerInput
            var lastUpAt = 0L
            var lastUpX = 0f
            var pendingTap = false
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val leftSide = down.position.x < w / 2
                var dragging: Feedback? = null
                var startLevel = 0f
                var upped = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) { upped = true; break }
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (dragging == null && abs(dy) > slop && abs(dy) > abs(dx) * 1.5f) {
                        dragging = if (leftSide) Feedback.BRIGHTNESS else Feedback.VOLUME
                        startLevel = if (dragging == Feedback.BRIGHTNESS) currentBrightness(activity)
                        else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    }
                    if (dragging != null) {
                        val level = (startLevel - dy / (h * 0.8f)).coerceIn(0f, 1f)
                        if (dragging == Feedback.BRIGHTNESS) {
                            activity?.window?.let { win -> win.attributes = win.attributes.apply { screenBrightness = level.coerceAtLeast(0.02f) } }
                        } else {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max + 0.5f).toInt(), 0) }
                        }
                        feedback = dragging
                        visible = true
                        feedbackText = "${(level * 100).toInt()}%"
                        shownAt = System.currentTimeMillis()
                    }
                }
                if (!upped || dragging != null) return@awaitEachGesture
                val now = System.currentTimeMillis()
                val x = down.position.x
                val forward = (x > w / 2) != rtl
                if (pendingTap && now - lastUpAt < 300 && abs(x - lastUpX) < w / 3) {
                    // Double tap: skip (further taps keep adding 10 s).
                    seekTotal += if (forward) 10 else -10
                    seek(if (forward) 10 else -10)
                    feedback = if (forward) Feedback.FORWARD else Feedback.BACK
                    visible = true
                    feedbackText = "${if (seekTotal > 0) "+" else ""}$seekTotal"
                    shownAt = now
                    lastUpAt = now   // allows triple, quadruple... taps
                    lastUpX = x
                } else {
                    pendingTap = true
                    lastUpAt = now
                    lastUpX = x
                    tap()
                }
            }
        },
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(
                when (feedback) {
                    Feedback.FORWARD -> if (rtl) Alignment.CenterStart else Alignment.CenterEnd
                    Feedback.BACK -> if (rtl) Alignment.CenterEnd else Alignment.CenterStart
                    Feedback.BRIGHTNESS, Feedback.VOLUME -> Alignment.Center
                },
            ).padding(horizontal = 40.dp),
        ) {
            val icon: ImageVector = when (feedback) {
                Feedback.FORWARD -> Icons.Filled.FastForward
                Feedback.BACK -> Icons.Filled.FastRewind
                Feedback.BRIGHTNESS -> Icons.Filled.BrightnessMedium
                Feedback.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
            }
            Row(
                Modifier.background(Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Text(feedbackText, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun currentBrightness(activity: Activity?): Float {
    val set = activity?.window?.attributes?.screenBrightness ?: -1f
    if (set >= 0f) return set
    val system = runCatching {
        android.provider.Settings.System.getInt(activity?.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128)
    return system / 255f
}
