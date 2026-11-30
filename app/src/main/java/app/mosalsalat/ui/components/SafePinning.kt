package app.mosalsalat.ui.components

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer

/**
 * Guards list items against a Compose crash seen on Android TV (1.0.56, Changhong TV):
 * when a card gets focus, Compose "pins" its list item so it stays alive off screen,
 * and if the item has just been removed from the list that pin throws
 * "Pin should not be called on an already disposed item". The item is gone anyway,
 * so here the pin is skipped instead. Wrap focusable content of lazy list items.
 */
@Composable
fun SafePinning(content: @Composable () -> Unit) {
    val parent = LocalPinnableContainer.current
    val safe = remember(parent) { parent?.let(::SafePinnableContainer) }
    CompositionLocalProvider(LocalPinnableContainer provides safe, content = content)
}

private class SafePinnableContainer(private val parent: PinnableContainer) : PinnableContainer {
    override fun pin(): PinnableContainer.PinnedHandle {
        val handle = try {
            parent.pin()
        } catch (e: IllegalStateException) {
            Log.w("SafePinning", "item already removed; not pinned", e)
            return NoPin
        }
        return object : PinnableContainer.PinnedHandle {
            override fun release() {
                runCatching { handle.release() }
            }
        }
    }

    private object NoPin : PinnableContainer.PinnedHandle {
        override fun release() = Unit
    }
}
