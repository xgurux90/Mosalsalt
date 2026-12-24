package app.mosalsalat.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cards stand out from the page in every theme, and texts stay readable on them. */
class ThemeContrastTest {
    private val themes = mapOf("velvet" to VelvetScheme, "majlis" to MajlisScheme, "black" to BlackScheme, "paper" to PaperScheme)

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun atLeast(min: Float, name: String, what: String, a: Color, b: Color) {
        val c = contrast(a, b)
        assertTrue("$name: $what is %.2f, not $min".format(c), c >= min)
    }

    private fun each(check: (String, ColorScheme) -> Unit) = themes.forEach { (n, c) -> check(n, c) }

    @Test fun surfacesStandOutFromThePage() = each { n, c ->
        atLeast(1.12f, n, "card on page", c.surfaceContainer, c.background)
        atLeast(1.1f, n, "raised on page", c.surfaceContainerHigh, c.background)
        atLeast(1.2f, n, "chip on page", c.surfaceContainerHighest, c.background)
        atLeast(1.8f, n, "line on page", c.outlineVariant, c.background)
    }

    @Test fun textsAreReadableOnEverySurface() = each { n, c ->
        for (s in listOf(c.background, c.surfaceContainer, c.surfaceContainerHigh, c.surfaceContainerHighest)) {
            atLeast(7f, n, "text", c.onSurface, s)
            atLeast(4.5f, n, "second text", c.onSurfaceVariant, s)
        }
        for (s in listOf(c.background, c.surfaceContainer, c.surfaceContainerHigh)) atLeast(4.5f, n, "accent text", c.primary, s)
        atLeast(4.5f, n, "button", c.onPrimary, c.primary)
    }
}
