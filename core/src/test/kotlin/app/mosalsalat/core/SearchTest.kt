package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchTest {
    private fun s(id: String, title: String, en: String? = null, cast: List<String> = emptyList(),
                  countries: List<String> = listOf("SY"), genres: List<String> = listOf("drama"),
                  year: Int? = 2010, ramadan: Int? = null, updated: Long = 0) =
        Series(id = id, title = title, titleEn = en, cast = cast, countries = countries, genres = genres,
            year = year, ramadan = ramadan, updatedAt = updated, channelId = "c1",
            seasons = listOf(Season(1, null, listOf(Episode("v$id", 1)))))

    private val catalog = Catalog(
        channels = listOf(Channel("c1", "Drama Syria")),
        series = listOf(
            s("1", "باب الحارة", "Bab Al Hara", cast = listOf("عباس النوري", "سامر المصري"), genres = listOf("shami")),
            s("2", "الهيبة", "Al Hayba", cast = listOf("تيم حسن"), countries = listOf("LB", "SY"), year = 2017, ramadan = 2017),
            s("3", "ضيعة ضايعة", "Dayaa Dayaa", cast = listOf("باسم ياخور"), genres = listOf("comedy")),
            s("4", "أم هارون", null, cast = listOf("حياة الفهد"), countries = listOf("KW"), year = 2020, ramadan = 2020),
            s("5", "الاختيار", "The Choice", cast = listOf("أمير كرارة"), countries = listOf("EG"), year = 2020, ramadan = 2020),
            s("6", "جلطة", "Jalta", countries = listOf("JO"), genres = listOf("comedy"), year = 2015),
        ),
    )
    private val engine = SearchEngine(catalog)

    private fun top(q: String) = engine.search(q).series.firstOrNull()?.series?.id

    @Test fun exactArabic() = assertEquals("1", top("باب الحارة"))
    @Test fun spellingVariantsTaMarbuta() = assertEquals("1", top("باب الحاره"))
    @Test fun spellingVariantsAlef() = assertEquals("4", top("ام هارون"))
    @Test fun diacritics() = assertEquals("2", top("الهَيبة"))
    @Test fun withoutArticle() = assertEquals("2", top("هيبة"))
    @Test fun typo() = assertEquals("3", top("ضيعه ضايعا"))
    @Test fun englishTitle() = assertEquals("5", top("the choice"))
    @Test fun transliterationNoEnglishTitle() = assertEquals("4", top("om haroun"))
    @Test fun transliterationLoose() = assertEquals("1", top("bab el hara"))
    @Test fun arabizi() = assertEquals("3", top("day3a day3a"))
    @Test fun actor() {
        val r = engine.search("تيم حسن")
        assertEquals("2", r.series.first().series.id)
        assertEquals("تيم حسن", r.people.first().name)
    }

    private val stories = SearchEngine(Catalog(series = listOf(
        s("a", "الياسمين").copy(overview = "يعود الطبيب عادل إلى حارته في دمشق القديمة بعد سنوات من الغربة"),
        s("b", "النيل", countries = listOf("EG")).copy(overview = "ضابط شرطة يحقق في جريمة قتل غامضة بالقاهرة"),
        s("c", "البحر").copy(overview = "صياد يبحث عن كنز في جزيرة بعيدة"),
        s("d", "الدار").copy(overview = "تتشابك حياة عائلة كبيرة في دمشق"),
    )))

    private fun story(q: String) = stories.search(q).story.map { it.id }

    @Test fun findsByStoryInArabic() {
        assertEquals("a", story("طبيب في دمشق القديمة").first())
        assertEquals(listOf("b"), story("جريمة قتل في القاهرة"))
    }

    @Test fun findsByStoryInEnglish() {
        assertEquals("a", story("a doctor in old Damascus").first())
        assertEquals(listOf("c"), story("treasure on an island"))
    }

    @Test fun storySearchKeepsQuietForTitlesAndSingleWords() {
        assertTrue(engine.search("باب الحارة").story.isEmpty())
        assertTrue(story("دمشق").isEmpty())
    }

    @Test fun storyResultsFollowTheFilterAndDoNotRepeatTitles() {
        val r = stories.search("جريمة قتل", Filter(countries = setOf("SY")))
        assertTrue(r.story.isEmpty())
        val all = stories.search("عائلة كبيرة دمشق")
        assertTrue(all.series.none { h -> h.series.id in all.story.map { it.id } })
    }

    @Test fun filterApplied() {
        val r = engine.search("ة", Filter(countries = setOf("JO")))
        assertTrue(r.series.all { "JO" in it.series.countries })
    }

    @Test fun skeletons() {
        assertEquals(ArabicText.skeleton("باب الحارة"), ArabicText.skeleton("bab al hara"))
        assertEquals(ArabicText.skeleton("الهيبة"), ArabicText.skeleton("al hayba"))
        assertEquals(ArabicText.skeleton("خالد"), ArabicText.skeleton("khaled"))
    }

    @Test fun browseFacets() {
        val idx = CatalogIndex(catalog)
        assertEquals(listOf(2020, 2017), idx.ramadanSeasons.map { it.value })
        assertEquals(listOf("6", "3"), idx.browse(Filter(genres = setOf("comedy"), sort = SortOrder.NEWEST_YEAR)).map { it.id })
        assertEquals(listOf("5"), idx.browse(Filter(countries = setOf("EG"))).map { it.id })
        assertEquals(listOf("4", "5"), idx.browse(Filter(decade = 2020, sort = SortOrder.TITLE)).map { it.id }.sorted())
        assertEquals(listOf("1"), idx.browse(Filter(person = "عباس النوري")).map { it.id })
    }

    @Test fun toleratesNullEpisodeNumbers() {
        val c = Catalog.parse("""{"series":[{"id":"s","title":"t","seasons":[{"n":1,"episodes":[{"v":"a","n":null,"d":null}]}]}]}""")
        assertEquals(0, c.series.single().seasons.single().episodes.single().n)
    }

    @Test fun parsesPipelineJson() {
        val json = """{"version":1,"generatedAt":"x","channels":[{"id":"c","title":"t","thumb":null,"countries":["SY"]}],
            "series":[{"id":"s1","title":"الندم","titleEn":null,"year":null,"rating":null,"ramadan":2024,
            "countries":["SY"],"genres":["drama"],"status":"complete","cast":[],"directors":[],"channelId":"c",
            "updatedAt":5,"seasons":[{"n":1,"playlistId":"PL","episodes":[{"v":"a","n":1,"d":100,"p":5},{"v":"b","n":2,"d":100,"p":6,"x":1}]}],
            "newField":true}]}"""
        val c = Catalog.parse(json)
        val series = c.series.single()
        assertEquals(2, series.episodeCount)
        assertEquals(false, series.seasons[0].episodes[1].embeddable)
        assertEquals("b", series.episodeAfter("a")?.episode?.v)
    }
}
