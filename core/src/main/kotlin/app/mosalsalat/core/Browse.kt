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
) {
    val isEmpty: Boolean
        get() = countries.isEmpty() && genres.isEmpty() && ramadan == null && decade == null &&
            channelId == null && status == null && person == null

    val activeCount: Int
        get() = listOf(countries.isNotEmpty(), genres.isNotEmpty(), ramadan != null, decade != null,
            channelId != null, status != null, person != null).count { it }

    fun matches(s: Series): Boolean {
        if (countries.isNotEmpty() && s.countries.none { it in countries }) return false
        if (genres.isNotEmpty() && s.genres.none { it in genres }) return false
        if (ramadan != null && s.ramadan != ramadan) return false
        if (decade != null && (s.year == null || s.year / 10 * 10 != decade)) return false
        if (channelId != null && s.channelId != channelId) return false
        if (status != null && s.status != status) return false
        if (person != null && person !in s.cast && person !in s.directors) return false
        return true
    }
}

data class Facet<T>(val value: T, val count: Int)

/** Pre-computed categories for browsing. */
class CatalogIndex(val catalog: Catalog) {
    val byId: Map<String, Series> = catalog.series.associateBy { it.id }
    val channels: Map<String, Channel> = catalog.channels.associateBy { it.id }
    val search by lazy { SearchEngine(catalog) }

    val countries: List<Facet<String>> = facet(catalog.series.flatMap { it.countries })
    val genres: List<Facet<String>> = facet(catalog.series.flatMap { it.genres })
    val ramadanSeasons: List<Facet<Int>> = facet(catalog.series.mapNotNull { it.ramadan })
        .sortedByDescending { it.value }
    val decades: List<Facet<Int>> = facet(catalog.series.mapNotNull { s -> s.year?.let { it / 10 * 10 } })
        .sortedByDescending { it.value }
    val channelFacets: List<Facet<String>> = facet(catalog.series.map { it.channelId })
    val people: List<Facet<String>> = facet(catalog.series.flatMap { it.cast })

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
        return catalog.series.filter { it.updatedAt >= since }.sortedByDescending { it.updatedAt }
    }

    private fun <T> facet(values: List<T>): List<Facet<T>> =
        values.groupingBy { it }.eachCount().map { Facet(it.key, it.value) }.sortedByDescending { it.count }
}
