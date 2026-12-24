package app.mosalsalat.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.mosalsalat.core.Airs
import app.mosalsalat.core.Series
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StageTest {
    private fun s(id: String, backdrop: String? = "b", poster: String? = "p", views: Long = 0, airs: Airs? = null) =
        Series(id = id, title = id, backdrop = backdrop, poster = poster, views = views, airs = airs)

    @Test fun theLightBlendsBetweenSlides() {
        val c = listOf(Color.Red, Color.Blue)
        assertEquals(Color.Red, blend(c, 0f))
        assertEquals(Color.Red, blend(c, -0.4f))
        assertEquals(Color.Blue, blend(c, 1f))
        assertEquals(Color.Blue, blend(c, 5f))
        val half = blend(c, 0.5f)
        assertTrue(half != Color.Red && half != Color.Blue)
        assertEquals(Color.Transparent, blend(emptyList(), 0f))
    }

    @Test fun deepOnDarkPagesPaleOnLightOnes() {
        val known = 0xC04030
        assertTrue(stageColour(known, Color.Black).luminance() < 0.2f)
        assertTrue(stageColour(known, Color(0xFFF2EDE4)).luminance() > 0.5f)
        assertEquals(Color.Black, stageColour(null, Color.Black))
    }

    @Test fun greyIsNearlyThePage() {
        val page = Color(0xFF14060A)
        fun away(c: Color) = c.red - page.red + c.green - page.green + c.blue - page.blue
        assertTrue(away(stageColour(0x808080, page)) < 0.35f)
        assertTrue(away(stageColour(0xC04030, page)) > 0.5f)
    }

    @Test fun eachSlideSuitsItsPicture() {
        assertEquals(Staging.WIDE, stagingOf(s("a")))
        assertEquals(Staging.POSTER, stagingOf(s("a", backdrop = null)))
        assertEquals(Staging.LETTERING, stagingOf(s("a", backdrop = null, poster = null)))
    }

    @Test fun recommendationsChangeWithTheDayAndRepeatNothing() {
        val best = (1..12).map { s("$it") } + s("bare", backdrop = null)
        val today = spotlights(best, featured = listOf(s("1")), started = setOf("2"), day = 20_000)
        assertEquals(3, today.map { it.id }.toSet().size)
        assertTrue(today.none { it.id in setOf("1", "2", "bare") })
        assertTrue(today != spotlights(best, listOf(s("1")), setOf("2"), 20_001))
        assertEquals(1, spotlights(listOf(s("9")), emptyList(), emptySet(), 5).size)
    }

    @Test fun tonightIsWithinHalfADay() {
        val now = 1_800_000_000L
        val hour = ((now % 86_400) / 3_600).toInt()
        val soon = s("soon", views = 5, airs = Airs((0..6).toList(), (hour + 2) % 24, 0))
        val later = s("later", views = 50, airs = Airs((0..6).toList(), (hour + 20) % 24, 0))
        assertEquals("soon", tonightsPick(listOf(soon, later), now)?.first?.id)
        assertNull(tonightsPick(listOf(later), now))
    }
}
