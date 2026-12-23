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

    @Test fun oftenWithNeedsTwoSharedSeries() {
        val works = listOf(all[0], all[2], s("6", "x", cast = listOf("عباس النوري", "سامر المصري")))
        assertEquals(listOf("عباس النوري"), Discover.oftenWith("سامر المصري", works))
    }

    @Test fun episodeSkipsFromChapters() {
        val ep = Episode("v", 1, skips = listOf(listOf(0, 70, 1), listOf(70, 185, 0)), creditsAt = 2480)
        assertEquals(Skip(70, Skip.Kind.RECAP), ep.skipAt(10))
        assertEquals(Skip(185, Skip.Kind.INTRO), ep.skipAt(100))
        assertEquals(null, ep.skipAt(184))   // too close to the end to bother
        assertEquals(null, ep.skipAt(500))
    }

    @Test fun similarPrefersSharedCast() {
        val sim = Discover.similarTo(all[0], all)
        assertEquals(setOf("2", "3"), sim.take(2).map { it.id }.toSet())
        assertTrue(sim.none { it.id == "4" })
    }

    @Test fun otherPartsComeFirst() {
        val part = all[3].copy(related = listOf("5", "gone"))
        assertEquals(listOf("5"), Discover.relatedTo(part, index).map { it.id })   // (one not in the catalog is left out)
        assertEquals("5", Discover.similarTo(part, all).first().id)
    }

    @Test fun storyFallsBackToTheFacts() {
        assertEquals("قصة", all[0].copy(overview = "قصة", about = "مسلسل سوري").story)
        assertEquals("مسلسل سوري", all[0].copy(overview = " ", about = "مسلسل سوري").story)
        assertEquals(null, all[0].story)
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

    @Test fun topThisWeekRanksByWeeklyViews() {
        val ranked = (1..6).map { Series(id = "t$it", title = "t$it", weekViews = it * 100L) }
        assertEquals(listOf("t6", "t5", "t4", "t3", "t2"), Discover.topThisWeek(ranked, exclude = setOf("t1")).map { it.id })
        assertTrue(Discover.topThisWeek(ranked.take(3)).isEmpty())   // too few to rank
    }

    @Test fun airsFindsNextAiring() {
        // 2026-01-05 is a Monday; 18:00 UTC on Monday and Thursday.
        val monday = 1_767_571_200L   // 2026-01-05T00:00:00Z
        val airs = Airs(days = listOf(0, 3), h = 18)
        assertEquals(monday + 18 * 3_600, airs.nextAfter(monday + 3_600))
        assertEquals(monday + 3 * 86_400 + 18 * 3_600, airs.nextAfter(monday + 19 * 3_600))
        assertEquals(null, Airs().nextAfter(monday))
    }

    @Test fun sameListKeepsCategoriesAndSearch() {
        val all = listOf("1" to "SY", "2" to "EG", "3" to "JO").map { (id, c) ->
            Series(id = id, title = "t$id", countries = listOf(c), channelId = "c")
        }
        val key = Any()
        val first = CatalogIndex(Catalog(series = all), key)
        val search = first.search
        val more = CatalogIndex(Catalog(series = all.map { it.copy(title = it.title) }), key, previous = first)
        assertTrue(more.search === search)
        assertTrue(more.countries === first.countries)
        assertTrue(more.version !== first.version)
        val other = CatalogIndex(Catalog(series = all.take(2)), Any(), previous = first)
        assertTrue(other.search !== search)
        assertEquals(2, other.countries.sumOf { it.count })
    }
}
