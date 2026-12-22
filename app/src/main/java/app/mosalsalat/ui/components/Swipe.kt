package app.mosalsalat.ui.components

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Where the content is while it is dragged sideways (read while drawing, so nothing else is redone). */
private class SwipeState {
    var x by mutableFloatStateOf(0f)
    var width = 0
    val moved by derivedStateOf { x != 0f }
}

/**
 * Drag a row sideways (either way) far enough and let go to do [onSwiped]; [icon] shows in the
 * gap. The row slides back, or out when it [leaves] the list. Every action has a button as well:
 * this is only the quicker way.
 */
@Composable
fun SwipeAction(
    icon: ImageVector,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier,
    leaves: Boolean = false,
    content: @Composable () -> Unit,
) {
    val state = remember { SwipeState() }
    val haptic = LocalHapticFeedback.current
    val far = with(LocalDensity.current) { 88.dp.toPx() }
    val action by rememberUpdatedState(onSwiped)
    val drag = rememberDraggableState { delta ->
        val before = abs(state.x) >= far
        // Heavier once it is far enough: there is nothing more to reach.
        state.x += if (before && delta * state.x > 0) delta * 0.25f else delta
        if (!before && abs(state.x) >= far) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    Box(
        modifier
            .onSizeChanged { state.width = it.width }
            .draggable(drag, Orientation.Horizontal, onDragStopped = {
                val done = abs(state.x) >= far
                if (done && leaves) {
                    animate(state.x, (if (state.x > 0) state.width else -state.width).toFloat()) { v, _ -> state.x = v }
                    action()
                } else {
                    if (done) action()
                    animate(state.x, 0f) { v, _ -> state.x = v }
                }
            }),
    ) {
        if (state.moved) {
            val c = MaterialTheme.colorScheme
            val toRight = remember { derivedStateOf { state.x > 0 } }
            val armed = remember { derivedStateOf { abs(state.x) >= far } }
            Box(
                Modifier.matchParentSize()
                    // Only in the gap the row has left: rows have no background of their own.
                    .drawWithContent {
                        val x = state.x
                        clipRect(left = if (x > 0) 0f else size.width + x, right = if (x > 0) x else size.width) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .background(if (armed.value) c.primary else c.surfaceContainerHigh, RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (toRight.value) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
            ) {
                Icon(icon, null, Modifier.size(26.dp), tint = if (armed.value) c.onPrimary else c.onSurfaceVariant)
            }
        }
        Box(Modifier.graphicsLayer { translationX = state.x }) { content() }
    }
}
