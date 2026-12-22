package app.mosalsalat.core

/** One searchable series with pre-computed normalized fields. */
private class Indexed(val series: Series, channelTitle: String?) {
    val title = ArabicText.normalize(series.title)
    val titleWords = title.split(' ')
    val titleEn = ArabicText.normalize(series.titleEn.orEmpty())
    val titleSkeleton = ArabicText.skeleton(series.title)
    val titleEnSkeleton = ArabicText.skeleton(series.titleEn.orEmpty())
    val people = (series.cast + series.directors).map { ArabicText.normalize(it) }
    val peopleSkeleton = (series.cast + series.directors).map { ArabicText.skeleton(it) }
    val aka = series.aka.map { ArabicText.normalize(it) }
    val akaSkeletons = series.aka.map { ArabicText.skeleton(it) }
    val channel = ArabicText.normalize(channelTitle.orEmpty())
}

data class SearchHit(val series: Series, val score: Int, val matchedPerson: String? = null)

data class PersonHit(val name: String, val seriesCount: Int)

/** [story]: series found by what they are about, for queries that describe one (never also in [series]). */
data class SearchResult(val series: List<SearchHit>, val people: List<PersonHit>, val story: List<Series> = emptyList()) {
    val isEmpty: Boolean get() = series.isEmpty() && people.isEmpty() && story.isEmpty()
}

/** Below this a title match is only partly right (one word of several). */
private const val GOOD_MATCH = 50

/**
 * In-memory search over the catalog. Catalogs are a few thousand series at most,
 * so a linear scan with good normalization is fast and simple.
 */
class SearchEngine(catalog: Catalog) {
    private val channelTitles = catalog.channels.associate { it.id to it.title }
    private val items = catalog.series.map { Indexed(it, channelTitles[it.channelId]) }
    private val people: List<Pair<String, Int>> = catalog.series
        .flatMap { it.cast + it.directors }
        .groupingBy { it }.eachCount()
        .toList()
    /** Built the first time a query describes a story (it goes through every story). */
    private val stories by lazy { StorySearch(catalog.series) }
    private val peopleNorm = people.map { Triple(it, ArabicText.normalize(it.first), ArabicText.skeleton(it.first)) }

    fun search(query: String, filter: Filter = Filter(), limit: Int = 200): SearchResult {
        val q = ArabicText.normalize(query)
        if (q.isEmpty()) return SearchResult(emptyList(), emptyList())
        val tokens = q.split(' ').filter { it.isNotEmpty() }
        val qSkel = ArabicText.skeleton(query)
        val arabic = ArabicText.hasArabic(q)

        val hits = items.asSequence()
            .filter { filter.matches(it.series) }
            .mapNotNull { score(it, q, tokens, qSkel, arabic) }
            .sortedWith(compareByDescending<SearchHit> { it.score }.thenByDescending { it.series.updatedAt })
            .take(limit)
            .toList()

        val personHits = peopleNorm.asSequence()
            .mapNotNull { (p, norm, skel) ->
                val s = when {
                    norm == q -> 100
                    norm.startsWith(q) || norm.split(' ').any { it.startsWith(q) } -> 80
                    q.length >= 3 && norm.contains(q) -> 60
                    !arabic && qSkel.length >= 3 && skel.contains(qSkel) -> 40
                    else -> 0
                }
                if (s > 0) Triple(p.first, p.second, s) else null
            }
            .sortedWith(compareByDescending<Triple<String, Int, Int>> { it.third }.thenByDescending { it.second })
            .take(10)
            .map { PersonHit(it.first, it.second) }
            .toList()
        // Several words that aren't a name or a title: look for them in the stories.
        val good = hits.filter { it.score >= GOOD_MATCH }
        if (tokens.size < 2 || good.any { it.score >= 95 }) return SearchResult(hits, personHits)
        val known = good.mapTo(HashSet()) { it.series.id }
        val story = stories.search(query, filter, STORY_LIMIT + known.size).filter { it.id !in known }.take(STORY_LIMIT)
        return SearchResult(if (story.isEmpty()) hits else good, personHits, story)
    }

    private fun score(ix: Indexed, q: String, tokens: List<String>, qSkel: String, arabic: Boolean): SearchHit? {
        var best = 0
        var person: String? = null

        fun bump(s: Int) { if (s > best) best = s }

        // Exact / substring on the Arabic title
        when {
            ix.title == q -> bump(150)
            ix.title.startsWith(q) -> bump(120)
            ix.title.contains(q) -> bump(100)
        }
        if (ix.titleEn.isNotEmpty()) {
            when {
                ix.titleEn == q -> bump(140)
                ix.titleEn.startsWith(q) -> bump(115)
                ix.titleEn.contains(q) -> bump(95)
            }
        }
        // Another name it goes by
        ix.aka.forEachIndexed { i, a ->
            when {
                a == q -> bump(145)
                a.startsWith(q) -> bump(112)
                a.contains(q) -> bump(92)
                qSkel.length >= 4 && ix.akaSkeletons[i].contains(qSkel) -> bump(60)
            }
        }
        // Every query word appears (any order)
        if (tokens.size > 1 && tokens.all { t -> ix.title.contains(t) || ix.titleEn.contains(t) }) bump(85)

        // Typos: each token is close to some title word
        if (best < 85 && arabic) {
            val matched = tokens.count { t ->
                ix.titleWords.any { w ->
                    w.startsWith(t) || (t.length >= 4 && ArabicText.editDistance(stripAl(t), stripAl(w), 1) <= 1)
                }
            }
            if (matched == tokens.size) bump(70) else if (matched > 0 && tokens.size > 1) bump(30 * matched / tokens.size)
        }

        // Transliteration ("bab al hara" -> باب الحارة) and loose spelling
        if (qSkel.length >= 2) {
            val skelHit = if (qSkel.length <= 3) ix.titleSkeleton.startsWith(qSkel) else ix.titleSkeleton.contains(qSkel)
            if (skelHit) bump(if (arabic) 55 else 75)
            if (ix.titleEnSkeleton.isNotEmpty() && ix.titleEnSkeleton.contains(qSkel)) bump(65)
        }

        // People (cast / directors)
        if (q.length >= 3) {
            ix.people.forEachIndexed { i, p ->
                val s = when {
                    p == q -> 60
                    p.contains(q) -> 50
                    !arabic && qSkel.length >= 4 && ix.peopleSkeleton[i].contains(qSkel) -> 35
                    else -> 0
                }
                if (s > best) { best = s; person = (ix.series.cast + ix.series.directors)[i] }
            }
        }
        // Channel name
        if (q.length >= 3 && ix.channel.contains(q)) bump(40)

        return if (best > 0) SearchHit(ix.series, best, person) else null
    }

    private fun stripAl(w: String) = if (w.startsWith("ال") && w.length > 3) w.substring(2) else w

    private companion object { const val STORY_LIMIT = 40 }

    /** Title completions while typing. */
    fun suggest(query: String, limit: Int = 6): List<String> {
        val q = ArabicText.normalize(query)
        if (q.length < 2) return emptyList()
        val qs = ArabicText.skeleton(query)
        return items.asSequence()
            .filter { it.title.startsWith(q) || it.titleWords.any { w -> w.startsWith(q) || stripAl(w).startsWith(q) } ||
                it.titleEn.startsWith(q) || (qs.length >= 3 && it.titleSkeleton.startsWith(qs)) }
            .sortedWith(compareByDescending<Indexed> { it.title.startsWith(q) }.thenByDescending { it.series.updatedAt })
            .map { it.series.title }
            .distinct()
            .take(limit)
            .toList()
    }

    /** When nothing matches: the closest title, for a "did you mean" hint. */
    fun didYouMean(query: String): String? {
        val q = ArabicText.normalize(query)
        if (q.length < 3) return null
        val max = if (q.length <= 5) 1 else 2
        return items.asSequence()
            .map { it to ArabicText.editDistance(q, it.title, max) }
            .filter { it.second <= max }
            .minByOrNull { it.second }
            ?.first?.series?.title
    }
}
