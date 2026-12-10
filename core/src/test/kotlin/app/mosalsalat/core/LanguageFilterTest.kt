package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** English cartoons are marked "en" by the catalog job; Arabic titles carry no language. */
class LanguageFilterTest {
    private val arabic = Series(id = "a", title = "كابتن ماجد", kind = Series.KIND_CARTOON)
    private val english = Series(id = "e", title = "PAW Patrol", kind = Series.KIND_CARTOON, lang = Series.LANG_EN)

    @Test fun filtersByLanguage() {
        assertTrue(Filter(lang = Series.LANG_EN).matches(english))
        assertFalse(Filter(lang = Series.LANG_EN).matches(arabic))
        assertTrue(Filter(lang = Series.LANG_AR).matches(arabic))
        assertFalse(Filter(lang = Series.LANG_AR).matches(english))
        assertTrue(Filter().matches(english) && Filter().matches(arabic))
        assertEquals(1, Filter(lang = Series.LANG_EN).activeCount)
        assertFalse(Filter(lang = Series.LANG_EN).isEmpty)
    }

    @Test fun indexKnowsAboutEnglish() {
        assertTrue(CatalogIndex(Catalog(series = listOf(arabic, english))).hasEnglish)
        assertFalse(CatalogIndex(Catalog(series = listOf(arabic))).hasEnglish)
        assertTrue(english.isEnglish && !arabic.isEnglish)
    }
}
