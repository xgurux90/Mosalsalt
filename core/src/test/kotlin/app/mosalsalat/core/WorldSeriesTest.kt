package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Foreign series, their audio, other names and reruns. */
class WorldSeriesTest {
    private fun s(id: String, title: String, countries: List<String>, audio: String? = null, aka: List<String> = emptyList(),
                  rerun: Boolean = false, status: String = Series.STATUS_COMPLETE, views: Long = 0) =
        Series(id = id, title = title, countries = countries, audio = audio, aka = aka, rerun = rerun, status = status, views = views,
            updatedAt = 1_000_000, seasons = listOf(Season(count = 30)))

    private val turkish = (1..6).map { s("t$it", "تركي $it", listOf("TR"), Series.AUDIO_DUBBED, views = it.toLong()) }
    private val index = CatalogIndex(Catalog(series = turkish + listOf(
        s("e1", "بائعة الورد", listOf("TR"), Series.AUDIO_SUBTITLED, aka = listOf("خاطفة القلب"), views = 99),
        s("a1", "زمن البرغوث", listOf("SY"), rerun = true, status = Series.STATUS_ONGOING),
        s("a2", "الجديد", listOf("SY"), status = Series.STATUS_ONGOING),
        s("i1", "هندي", listOf("IN")),
    )))

    @Test fun foundByItsOtherName() {
        assertEquals("e1", index.search.search("خاطفة القلب").series.first().series.id)
        assertEquals("e1", index.search.search("خاطفه").series.first().series.id)
    }

    @Test fun rerunsAreNotAiring() {
        assertEquals(listOf("a2"), index.browse(Filter(status = Series.STATUS_ONGOING)).map { it.id })
        assertFalse(index.newSince(1_000_100).any { it.id == "a1" })
        assertTrue(index.byId.getValue("a2").isAiring)
    }

    @Test fun audioFilter() {
        assertEquals(6, index.browse(Filter(audio = Series.AUDIO_DUBBED)).size)
        assertEquals(1, Filter(audio = Series.AUDIO_DUBBED).activeCount)
        assertFalse(Filter(audio = Series.AUDIO_DUBBED).isEmpty)
        assertTrue(index.hasAudio)
    }

    @Test fun countriesWithEnoughTitlesGetARow() {
        assertEquals(listOf("TR"), index.foreignCountries(Series.KIND_SERIES))
        val rows = Discover.worldRows(index, Series.KIND_SERIES, limit = 3, disliked = setOf("t6"))
        assertEquals(listOf("e1", "t5", "t4"), rows.single().second.map { it.id })
    }

    @Test fun olderCatalogsStillLoad() {
        val s = Catalog.parse("""{"series":[{"id":"x","title":"قديم","seasons":[{"n":1,"c":3}]}]}""").series.single()
        assertEquals(null, s.audio)
        assertEquals(0, s.seasons[0].first)
        assertFalse(s.rerun)
    }
}
