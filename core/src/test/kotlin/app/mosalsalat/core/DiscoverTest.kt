package app.mosalsalat.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DiscoverTest {
    private fun s(id: String, title: String, cast: List<String> = emptyList(), genres: List<String> = listOf("drama"),
                  countries: List<String> = listOf("SY"), year: Int? = 2010, rating: Double? = null, eps: Int = 30,
                  poster: String? = null, updated: Long = 0) =
        Series(id = id, title = title, cast = cast, genres = genres, countries = countries, year = year, rating = rating,
            poster = poster, updatedAt = updated, channelId = "c",
            seasons = listOf(Season(1, null, (1..eps).map { Episode("v$id$it", it) })))

    private val all = listOf(
        s("1", "باب الحارة", cast = listOf("عباس النوري", "سامر المصري"), genres = listOf("shami")),
        s("2", "الخوالي", cast = listOf("عباس النوري"), genres = listOf("shami"), rating = 8.1, poster = "p"),
        s("3", "ليالي الصالحية", cast = listOf("سامر المصري", "بسام كوسا"), genres = listOf("shami"), rating = 7.0),
        s("4", "الاختيار", cast = listOf("أمير كرارة"), countries = listOf("EG"), genres = listOf("action"), year = 2020, eps = 12),
        s("5", "جلطة", countries = listOf("JO"), genres = listOf("comedy"), eps = 15, poster = "p"),
    )
    private val index = CatalogIndex(Catalog(series = all))

    @Test fun similarPrefersSharedCast() {
        val sim = Discover.similarTo(all[0], all)
        assertEquals(setOf("2", "3"), sim.take(2).map { it.id }.toSet())
        assertTrue(sim.none { it.id == "4" })
    }

    @Test fun becauseYouWatchedSkipsWatched() {
        val r = Discover.becauseYouWatched(listOf("1"), index, exclude = setOf("1", "2"), limit = 5)
        // only one candidate left (3) -> fewer than 3 results -> no row
        assertEquals(null, r)
        val r2 = Discover.becauseYouWatched(listOf("1"), index, exclude = setOf("1"), limit = 5)
        assertEquals(null, r2) // 2 candidates: still too few for a row
    }

    @Test fun rows() {
        assertEquals(listOf("2", "3"), Discover.topRated(all).map { it.id })
        assertEquals(listOf("4", "5"), Discover.shortSeries(all).map { it.id }.sorted())
        assertEquals(listOf("4"), Discover.decade(all, 2020).map { it.id })
    }

    @Test fun surprisePrefersArtwork() {
        repeat(20) { assertNotNull(Discover.surprise(all, Random(it))?.poster) }
    }

    @Test fun suggestionsAndDidYouMean() {
        val e = SearchEngine(Catalog(series = all))
        assertEquals(listOf("باب الحارة"), e.suggest("باب"))
        assertTrue(e.suggest("الخو").contains("الخوالي"))
        assertEquals("الخوالي", e.didYouMean("الخوالى"))   // ى vs ي handled by normalize; 0 distance
        assertEquals("جلطة", e.didYouMean("جلطا"))
    }
}

class KindTest {
    @Test fun filterAndParseKinds() {
        val json = """{"series":[
            {"id":"a","title":"باب الحارة","seasons":[]},
            {"id":"b","title":"خواطر الشعراوي","kind":"show","genres":["religious"],"seasons":[]},
            {"id":"c","title":"كابتن ماجد","kind":"cartoon","genres":["animation","sports"],"seasons":[]}]}"""
        val idx = CatalogIndex(Catalog.parse(json))
        assertEquals("series", idx.byId["a"]!!.kind)                       // default for old catalogs
        assertEquals(listOf("b"), idx.browse(Filter(kind = Series.KIND_SHOW)).map { it.id })
        assertEquals(listOf("c"), idx.ofKind(Series.KIND_CARTOON).map { it.id })
        assertEquals(setOf("animation", "sports"), idx.genresFor(Series.KIND_CARTOON).map { it.value }.toSet())
        assertEquals(3, idx.browse(Filter()).size)
    }
}
