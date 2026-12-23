package app.mosalsalat.core

enum class SortOrder { RECENT, NEWEST_YEAR, OLDEST_YEAR, RATING, TITLE, EPISODES }

/** Every way the catalog can be narrowed down. All fields are optional. */
data class Filter(
    val countries: Set<String> = emptySet(),
    val genres: Set<String> = emptySet(),
    val ramadan: Int? = null,
    val decade: Int? = null,
    val channelId: String? = null,
    val status: String? = null,
    val person: String? = null,
    val sort: SortOrder = SortOrder.RECENT,
    /** Series / programme / cartoon; null = all. */
    val kind: String? = null,
    /** [Series.LANG_EN] = English only, [Series.LANG_AR] = Arabic only; null = all. */
    val lang: String? = null,
    /** Dubbed, subtitled or original language ([Series.audio]); null = all. */
    val audio: String? = null,
) {
    val isEmpty: Boolean
        get() = countries.isEmpty() && genres.isEmpty() && ramadan == null && decade == null &&
            channelId == null && status == null && person == null && lang == null && audio == null

    val activeCount: Int
        get() = listOf(countries.isNotEmpty(), genres.isNotEmpty(), ramadan != null, decade != null,
            channelId != null, status != null, person != null, lang != null, audio != null).count { it }

    fun matches(s: Series): Boolean {
        if (kind != null && s.kind != kind) return false
        if (lang != null && (s.lang ?: Series.LANG_AR) != lang) return false
        if (countries.isNotEmpty() && s.countries.none { it in countries }) return false
        if (genres.isNotEmpty() && s.genres.none { it in genres }) return false
        if (ramadan != null && s.ramadan != ramadan) return false
        if (decade != null && (s.year == null || s.year / 10 * 10 != decade)) return false
        if (channelId != null && s.channelId != channelId) return false
        if (status != null && s.status != status) return false
        if (status == Series.STATUS_ONGOING && s.rerun) return false
        if (audio != null && s.audio != audio) return false
        if (person != null && person !in s.cast && person !in s.directors) return false
        return true
    }
}

data class Facet<T>(val value: T, val count: Int)

/**
 * Pre-computed categories for browsing.
 *
 * [listKey] names the series list (the same list with more episodes loaded keeps it): an
 * index made for the same list as [previous] takes over its categories and search words
 * instead of working them out again, and pages can keep results that only depend on the list.
 */
class CatalogIndex(val catalog: Catalog, val listKey: Any = Any(), previous: CatalogIndex? = null) {
    val byId: Map<String, Series> = catalog.series.associateBy { it.id }
    val channels: Map<String, Channel> = catalog.channels.associateBy { it.id }

    /** This exact index (episodes included), for results that depend on the episodes too. */
    val version: Any = Any()

    // Only used while this index is being made (kept, it would chain every older index).
    private var same: CatalogIndex? = previous?.takeIf { it.listKey == listKey }
    private val searchHolder: Lazy<SearchEngine> = same?.searchHolder ?: lazy { SearchEngine(catalog) }
    val search: SearchEngine get() = searchHolder.value

    val countries: List<Facet<String>> = same?.countries ?: facet(catalog.series.flatMap { it.countries })
    val genres: List<Facet<String>> = same?.genres ?: facet(catalog.series.flatMap { it.genres })
    val ramadanSeasons: List<Facet<Int>> = same?.ramadanSeasons ?: facet(catalog.series.mapNotNull { it.ramadan })
        .sortedByDescending { it.value }
    val decades: List<Facet<Int>> = same?.decades ?: facet(catalog.series.mapNotNull { s -> s.year?.let { it / 10 * 10 } })
        .sortedByDescending { it.value }
    val channelFacets: List<Facet<String>> = same?.channelFacets ?: facet(catalog.series.map { it.channelId })
    val people: List<Facet<String>> = same?.people ?: facet(catalog.series.flatMap { it.cast })

    init { same = null }

    /** Genres present among titles of one kind (all kinds when null). */
    fun genresFor(kind: String?): List<Facet<String>> =
        if (kind == null) genres else facet(catalog.series.filter { it.kind == kind }.flatMap { it.genres })

    /** Some titles are in English (shown with a language choice and an "EN" mark). */
    val hasEnglish: Boolean by lazy { catalog.series.any { it.isEnglish } }

    /** Some series say whether they are dubbed (shown with a choice of its own). */
    val hasAudio: Boolean by lazy { catalog.series.any { it.audio != null } }

    /** Countries outside the Arab world with at least [atLeast] titles of [kind], most titles first. */
    fun foreignCountries(kind: String, atLeast: Int = 6): List<String> =
        facet(ofKind(kind).filter { !it.isFragment }.mapNotNull { s -> s.countries.firstOrNull()?.takeIf { s.isForeign } })
            .filter { it.count >= atLeast }.map { it.value }

    fun ofKind(kind: String): List<Series> = byKind[kind].orEmpty()

    private val byKind: Map<String, List<Series>> by lazy { catalog.series.groupBy { it.kind } }

    fun browse(filter: Filter): List<Series> = sort(catalog.series.filter { filter.matches(it) }, filter.sort)

    fun sort(list: List<Series>, order: SortOrder): List<Series> = when (order) {
        SortOrder.RECENT -> list.sortedByDescending { it.updatedAt }
        SortOrder.NEWEST_YEAR -> list.sortedWith(compareByDescending<Series> { it.year ?: 0 }.thenByDescending { it.updatedAt })
        SortOrder.OLDEST_YEAR -> list.sortedWith(compareBy<Series> { it.year ?: Int.MAX_VALUE }.thenByDescending { it.updatedAt })
        SortOrder.RATING -> list.sortedWith(compareByDescending<Series> { it.rating ?: 0.0 }.thenByDescending { it.updatedAt })
        SortOrder.TITLE -> list.sortedBy { ArabicText.normalize(it.title) }
        SortOrder.EPISODES -> list.sortedByDescending { it.episodeCount }
    }

    /** Series with an episode published in the last [days] days. */
    fun newSince(nowEpochSeconds: Long, days: Int = 7): List<Series> {
        val since = nowEpochSeconds - days * 86_400L
        return catalog.series.filter { it.updatedAt >= since && !it.rerun }.sortedByDescending { it.updatedAt }
    }

    private fun <T> facet(values: List<T>): List<Facet<T>> =
        values.groupingBy { it }.eachCount().map { Facet(it.key, it.value) }.sortedByDescending { it.count }
}

/** Recommendations and extra home rows. */
object Discover {
    /** People who appear with [name] in at least two of [works], most shared first. */
    fun oftenWith(name: String, works: List<Series>, limit: Int = 12): List<String> =
        works.flatMap { (it.cast + it.directors).distinct() }
            .filter { it != name }
            .groupingBy { it }.eachCount()
            .filterValues { it >= 2 }
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit).map { it.key }

    /** How alike two series are: shared cast counts most, then genre, country, channel and era. */
    fun similarity(a: Series, b: Series): Double {
        if (a.id == b.id) return 0.0
        var s = if (b.id in a.related) 100.0 else 0.0   // its other parts and remakes come first
        // (Cast lists are short: a plain look-up beats making a set for each of 8,000+ series.)
        s += 3.0 * a.cast.count { it in b.cast }
        s += 2.0 * a.directors.count { it in b.directors }
        s += 1.0 * a.genres.count { it in b.genres && it != "drama" }
        if (a.countries.any { it in b.countries }) s += 1.0
        if (a.channelId.isNotEmpty() && a.channelId == b.channelId) s += 0.5
        val ya = a.year
        val yb = b.year
        if (ya != null && yb != null && kotlin.math.abs(ya - yb) <= 5) s += 0.5
        return s
    }

    /** The other parts of [series] and its remakes that are in the catalog. */
    fun relatedTo(series: Series, index: CatalogIndex): List<Series> =
        series.related.mapNotNull { index.byId[it] }.filter { it.id != series.id }

    fun similarTo(series: Series, all: List<Series>, limit: Int = 20): List<Series> =
        all.asSequence()
            .map { it to similarity(series, it) }
            .filter { it.second >= 1.5 }
            .sortedWith(compareByDescending<Pair<Series, Double>> { it.second }.thenByDescending { it.first.updatedAt })
            .take(limit)
            .map { it.first }
            .toList()

    /** Series like the ones in [recentIds] (most recent first), minus what was already watched. */
    fun becauseYouWatched(recentIds: List<String>, index: CatalogIndex, exclude: Set<String>, limit: Int = 20): Pair<Series, List<Series>>? {
        for (id in recentIds) {
            val seed = index.byId[id] ?: continue
            val list = similarTo(seed, index.catalog.series, limit + exclude.size).filter { it.id !in exclude }.take(limit)
            if (list.size >= 3) return seed to list
        }
        return null
    }

    /** Most watched this week on YouTube; empty until there's enough to rank. */
    fun topThisWeek(all: List<Series>, exclude: Set<String> = emptySet(), limit: Int = 10): List<Series> {
        val ranked = all.filter { it.weekViews > 0 && it.id !in exclude }.sortedByDescending { it.weekViews }.take(limit)
        return if (ranked.size >= 5) ranked else emptyList()
    }

    fun topRated(all: List<Series>, limit: Int = 20): List<Series> =
        all.filter { (it.rating ?: 0.0) >= 6.0 }
            .sortedWith(compareByDescending<Series> { it.rating ?: 0.0 }.thenByDescending { it.episodeCount })
            .take(limit)

    /** Rows by mood or occasion, from genres, length and Ramadan year: (key, series), only rows with 4+. */
    fun moods(all: List<Series>, limit: Int = 20): List<Pair<String, List<Series>>> {
        fun pick(list: List<Series>) = list
            .sortedWith(compareByDescending<Series> { it.poster != null }.thenByDescending { it.views })
            .take(limit)
        return listOf(
            MOOD_SHORT_COMEDY to pick(all.filter { "comedy" in it.genres && it.episodeCount in 1..15 }),
            MOOD_FAMILY to pick(all.filter { "family" in it.genres || ("social" in it.genres && "comedy" in it.genres) }),
            MOOD_RAMADAN_CLASSICS to pick(all.filter { (it.ramadan ?: Int.MAX_VALUE) <= 2010 }),
        ).filter { it.second.size >= 4 }
    }

    const val MOOD_SHORT_COMEDY = "short-comedy"
    const val MOOD_FAMILY = "family"
    const val MOOD_RAMADAN_CLASSICS = "ramadan-classics"

    /** A row per country outside the Arab world ([limit] titles each, most watched first; four countries at most). */
    fun worldRows(index: CatalogIndex, kind: String, limit: Int = 20, disliked: Set<String> = emptySet()): List<Pair<String, List<Series>>> =
        index.foreignCountries(kind).take(4).map { c ->
            c to index.ofKind(kind).filter { it.countries.firstOrNull() == c && !it.isFragment && it.id !in disliked }
                .sortedWith(compareByDescending<Series> { it.poster != null }.thenByDescending { it.views }).take(limit)
        }

    fun shortSeries(all: List<Series>, limit: Int = 20): List<Series> =
        all.filter { it.episodeCount in 5..15 }.sortedByDescending { it.updatedAt }.take(limit)

    fun decade(all: List<Series>, decade: Int, limit: Int = 20): List<Series> =
        all.filter { it.year != null && it.year / 10 * 10 == decade }
            .sortedWith(compareByDescending<Series> { it.poster != null }.thenByDescending { it.rating ?: 0.0 })
            .take(limit)

    /** A random series, preferring ones with artwork and a story. */
    fun surprise(all: List<Series>, random: kotlin.random.Random = kotlin.random.Random.Default): Series? {
        val good = all.filter { it.poster != null && it.episodeCount >= 5 }
        return (good.ifEmpty { all }).randomOrNull(random)
    }

    /** Series for the home banner: recent ones with big artwork first. */
    fun featured(all: List<Series>, nowEpochSeconds: Long, limit: Int = 8): List<Series> {
        val recent = nowEpochSeconds - 21 * 86_400L
        return all.sortedWith(
            compareByDescending<Series> { it.backdrop != null }
                .thenByDescending { it.updatedAt >= recent }
                .thenByDescending { it.poster != null }
                .thenByDescending { it.rating ?: 0.0 }
                .thenByDescending { it.updatedAt },
        ).take(limit)
    }
}
