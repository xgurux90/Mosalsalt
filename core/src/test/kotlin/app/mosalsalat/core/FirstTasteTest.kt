package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FirstTasteTest {
    private fun s(id: String, country: String, views: Long, vararg genres: String, poster: String? = "p", kind: String = Series.KIND_SERIES) =
        Series(id, id, poster = poster, countries = listOf(country), genres = genres.toList(), views = views, kind = kind)

    @Test fun `countries take turns, most watched first`() {
        val all = listOf(s("e1", "EG", 90), s("e2", "EG", 80), s("e3", "EG", 70), s("s1", "SY", 10), s("k1", "KW", 5))
        assertEquals(listOf("s1", "e1", "e2"), FirstTaste.posters(all, listOf("SY", "EG"), 3).map { it.id })
        assertEquals(5, FirstTaste.posters(all, listOf("SY"), 18).size)
    }

    @Test fun `only series with a real poster are asked about`() {
        val all = listOf(s("a", "SY", 9, poster = null), s("b", "SY", 8, kind = Series.KIND_SHOW), s("c", "SY", 1))
        assertEquals(listOf("c"), FirstTaste.posters(all, listOf("SY")).map { it.id })
        assertTrue(FirstTaste.posters(emptyList(), listOf("SY")).isEmpty())
    }

    @Test fun `the liked ones say which genres and countries`() {
        val liked = listOf(s("a", "SY", 1, "shami", "social"), s("b", "EG", 1, "social", "unknown"), s("c", "TR", 1, "crime"))
        assertEquals(listOf("social", "shami", "crime"), FirstTaste.genres(liked, listOf("social", "comedy", "shami", "crime")))
        assertEquals(listOf("SY", "EG"), FirstTaste.countries(liked, listOf("SY", "EG", "JO")))
        assertTrue(FirstTaste.genres(emptyList(), listOf("social")).isEmpty())
    }
}
