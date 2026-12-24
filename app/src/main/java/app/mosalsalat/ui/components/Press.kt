package app.mosalsalat.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import app.mosalsalat.ui.theme.Motion
import kotlinx.coroutines.launch

/**
 * What a card does under the finger: it gives a little and springs back. Used as the "indication"
 * of a click, so a card costs nothing until it is first touched, and nothing is recomposed.
 * Reached with a keyboard it is lightened, as Material's own cards are.
 */
object PressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    override fun hashCode(): Int = 27
    override fun equals(other: Any?): Boolean = other === this
}

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val pressed = Animatable(0f)
    private val focused = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> launch { pressed.animateTo(1f, Motion.tap()) }
                    is PressInteraction.Release, is PressInteraction.Cancel -> launch { pressed.animateTo(0f, Motion.tap()) }
                    is FocusInteraction.Focus -> launch { focused.animateTo(1f, Motion.tap()) }
                    is FocusInteraction.Unfocus -> launch { focused.animateTo(0f, Motion.tap()) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val p = pressed.value
        val f = focused.value.coerceIn(0f, 1f)
        if (p == 0f) drawContent() else scale(1f - 0.04f * p) { this@draw.drawContent() }
        val light = 0.06f * p.coerceIn(0f, 1f) + 0.14f * f
        if (light > 0f) drawRect(Color.White.copy(alpha = light))
    }
}
