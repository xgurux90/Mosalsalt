package app.mosalsalat.ui.tv

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import app.mosalsalat.core.Series
import kotlinx.coroutines.delay

/**
 * Remembers where the user was on a screen (scroll positions and the focused card),
 * so that coming back with Back lands on the same card.
 */
class TvScreenMemory {
    val column = LazyListState()
    val grid = LazyGridState()
    private val rows = mutableMapOf<String, LazyListState>()
    private val rowStarts = mutableMapOf<String, FocusRequester>()
    val restore = FocusRequester()

    /** Search screen: typed text and keyboard layout. */
    var text by mutableStateOf("")   // the open page follows it (a search sent from the phone)
    var latin: Boolean = false

    /** Series page: chosen season (-1 = the one being watched). */
    var season: Int = -1

    /** "rowKey/itemKey" of the last focused card. */
    var focusKey: String? = null
        private set
    var focusedRow: String? = null
        private set
    var focusedIndex: Int = 0
        private set

    fun row(key: String): LazyListState = rows.getOrPut(key) { LazyListState() }
    fun rowStart(key: String): FocusRequester = rowStarts.getOrPut(key) { FocusRequester() }

    fun onFocused(rowKey: String, itemKey: String, index: Int) {
        focusKey = "$rowKey/$itemKey"
        focusedRow = rowKey
        focusedIndex = index
    }

    /** Focus requesters a card needs: restore target and/or first-of-row target. */
    // A state holder's method, not a Modifier extension: it reads this screen's remembered focus.
    @SuppressLint("ModifierFactoryExtensionFunction")
    fun modifierFor(rowKey: String, itemKey: String, index: Int): Modifier {
        var m: Modifier = Modifier
        if (focusKey == "$rowKey/$itemKey") m = m.focusRequester(restore)
        if (index == 0) m = m.focusRequester(rowStart(rowKey))
        return m
    }

    /**
     * Puts focus back on the remembered card, or on [fallback]. The screen may still be
     * filling in (rows, the Play button after the episodes load), so it tries again for
     * a moment; the remembered card gets about half a second before the fallback is used.
     * (requestFocus answers false, rather than failing, when the target isn't there yet.)
     */
    suspend fun restoreFocus(fallback: FocusRequester?) {
        Log.i(TAG, "restoring (remembered: $focusKey)")
        delay(60)
        repeat(40) { attempt ->
            if (focusKey != null && runCatching { restore.requestFocus() }.getOrDefault(false)) {
                Log.i(TAG, "restored $focusKey (try ${attempt + 1})")
                return
            }
            if ((focusKey == null || attempt >= 10) && fallback != null &&
                runCatching { fallback.requestFocus() }.getOrDefault(false)
            ) {
                Log.i(TAG, "fallback focus (remembered: $focusKey, try ${attempt + 1})")
                return
            }
            delay(50)
        }
        Log.w(TAG, "no focus restored (remembered: $focusKey)")
    }

    private companion object { const val TAG = "TvFocus" }
}

/** App-wide TV state: the side menu, the quick menu and the active profile. */
class TvChrome {
    val railFocus = FocusRequester()
    var railHasFocus by mutableStateOf(false)
    var quickMenu by mutableStateOf<Series?>(null)
    /** The quick profile switch (hold OK on the menu's profile picture) is open. */
    var quickProfiles by mutableStateOf(false)
    /** The colour of the series Home shows, falling softly on the edge of the menu (null: none). */
    var light by mutableStateOf<State<androidx.compose.ui.graphics.Color>?>(null)
    /** Video id of the muted preview playing behind Home, or null. */
    var preview by mutableStateOf<String?>(null)
}

val LocalTvChrome = staticCompositionLocalOf { TvChrome() }

/** Colour taken from the series on screen; the focus glow and tints follow it. */
val LocalTvAccent = staticCompositionLocalOf<State<androidx.compose.ui.graphics.Color>> {
    mutableStateOf(androidx.compose.ui.graphics.Color(0xFFECB59E))
}

/** True while a kids profile is active. */
val LocalKids = compositionLocalOf { false }

/** Whether the row a card sits in has focus (other rows are dimmed). */
val LocalRowActive = compositionLocalOf { true }

/** Side margins for TV (about 5% of the screen). */
val TvPadH = Dp(48f)
val TvPadV = Dp(27f)

/**
 * Keeps the focused item at a fixed place while scrolling ([fraction] of the
 * container, or [leadingPx] from the start), instead of jumping around.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPivot(fraction: Float = 0f, leading: Dp = Dp(0f), content: @Composable () -> Unit) {
    val leadingPx = with(LocalDensity.current) { leading.toPx() }
    val spec = remember(fraction, leadingPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val target = fraction * containerSize + leadingPx
                val target2 = if (size <= containerSize && containerSize - target < size) containerSize - size else target
                return offset - target2
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
