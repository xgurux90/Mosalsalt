package app.mosalsalat.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * How things move in the app. Two characters: a TAP is small, quick and a little springy; CLOTH
 * is large and heavy and settles without bouncing. Fades come in a short and a long one. Screens
 * use these instead of times of their own (Android's "remove animations" makes them all instant).
 */
object Motion {
    /** Buttons, cards, the focus on TV, chips. */
    fun <T> tap(visibilityThreshold: T? = null): SpringSpec<T> = spring(0.7f, 900f, visibilityThreshold)

    /** Pages, posters that fly, bars that slide away. */
    fun <T> cloth(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(Spring.DampingRatioNoBouncy, 420f, visibilityThreshold)

    /** One page in place of another. Short: a page takes taps only once its animation is over (see Nav.go). */
    const val PAGE_IN = 180
    const val PAGE_OUT = 120

    fun <T> pageIn(): TweenSpec<T> = tween(PAGE_IN)
    fun <T> pageOut(): TweenSpec<T> = tween(PAGE_OUT)

    /** Artwork behind the page changing to another. */
    fun <T> lights(light: Boolean = false): FiniteAnimationSpec<T> = tween(if (light) 200 else 550)
}
