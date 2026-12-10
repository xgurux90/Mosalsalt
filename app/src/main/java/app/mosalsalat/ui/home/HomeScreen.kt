@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.home

import app.mosalsalat.data.almostDone

import app.mosalsalat.ui.plural
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import app.mosalsalat.ui.components.LoadEpisodes
import app.mosalsalat.ui.components.rememberCached
import app.mosalsalat.ui.components.rememberCachedAsync
import app.mosalsalat.ui.components.FirstLoad
import app.mosalsalat.ui.theme.titleLettering
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import app.mosalsalat.data.UserData
import app.mosalsalat.data.CONTINUE_DAYS
import app.mosalsalat.data.continueWatching
import app.mosalsalat.data.newEpisodes
import app.mosalsalat.data.resumePoint
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.ContinueCard
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.SectionHeader
import app.mosalsalat.ui.components.SeriesRow
import app.mosalsalat.ui.components.Top10Row
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.sharedPoster
import app.mosalsalat.ui.components.shimmer
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

private const val ROW_SIZE = 20

@Composable
fun HomeScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val index = state.index
    // "Fully drawn" for Android and the start-up measurements: Home with the catalog in it.
    androidx.activity.compose.ReportDrawnWhen { !index?.catalog?.series.isNullOrEmpty() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val kind = Labels.kinds[tab]

    Scaffold(
        topBar = {
            Column {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                },
                actions = {
                    IconButton(
                        onClick = {
                            index?.let { idx ->
                                Discover.surprise(idx.ofKind(kind).ifEmpty { idx.catalog.series })?.let {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    nav.openSeries(it.id)
                                }
                            }
                        },
                        enabled = index != null,
                    ) { Icon(Icons.Filled.Casino, stringResource(R.string.surprise_me)) }
                    IconButton(onClick = nav::stats) { Icon(Icons.Filled.BarChart, stringResource(R.string.stats_title)) }
                    IconButton(onClick = nav::settings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                },
            )
            PrimaryTabRow(selectedTabIndex = tab) {
                Labels.kinds.forEachIndexed { i, k ->
                    Tab(
                        selected = tab == i,
                        onClick = { tab = i },
                        text = { Text(stringResource(Labels.kindRes(k)), fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal) },
                    )
                }
            }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { container.catalog.refreshAsync() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (index == null || index.catalog.series.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.refreshing) {
                        FirstLoad(state.progress)
                    } else {
                        EmptyState(
                            title = stringResource(R.string.catalog_empty_title),
                            body = state.error?.let { stringResource(R.string.catalog_error, it) }
                                ?: stringResource(R.string.catalog_empty_body),
                            art = if (state.error != null) EmptyArt.OFFLINE else EmptyArt.SPARKLE,
                        ) {
                            Button(onClick = { container.catalog.refreshAsync() }) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            } else if (index.ofKind(kind).isEmpty()) {
                EmptyState(stringResource(R.string.kind_empty))
            } else {
                HomeContent(nav, index, user, kind)
            }
        }
    }
}

/** Home's rows that only depend on the series list (not on what was watched): built once per
 *  list, section and favourites, and kept (see [HomeWarmup], which builds them at start-up). */
internal class HomeLists(
    val all: List<Series>, val featured: List<Series>, val top10: List<Series>, val newThisWeek: List<Series>,
    val ramadan: List<Series>, val latestRamadan: Int?, val byCountry: Map<String, List<Series>>,
    val topRated: List<Series>, val ongoing: List<Series>, val genreRows: List<Pair<String, List<Series>>>,
    val short: List<Series>, val moods: List<Pair<String, List<Series>>>, val classics: List<Series>,
    val decades: List<Pair<Int, List<Series>>>,
    /** Cartoons in English (cartoon section only). */
    val english: List<Series> = emptyList(),
)

internal fun homeLists(index: CatalogIndex, kind: String, disliked: Set<String>, countries: List<String>, genres: List<String>): HomeLists {
    val isSeries = kind == Series.KIND_SERIES
    val now = System.currentTimeMillis() / 1000
    val all = index.ofKind(kind).filter { it.id !in disliked && !it.isFragment }
    fun shown(list: List<Series>) = list.filter { !it.isFragment }
    val latestRamadan = all.mapNotNull { it.ramadan }.maxOrNull()
    return HomeLists(
        all = all,
        featured = Discover.featured(all, now),
        top10 = Discover.topThisWeek(all),
        newThisWeek = index.newSince(now, 7).filter { it.kind == kind && it.id !in disliked }.take(ROW_SIZE),
        latestRamadan = latestRamadan,
        ramadan = latestRamadan?.let { shown(index.browse(Filter(ramadan = it, kind = kind))).take(ROW_SIZE) }.orEmpty(),
        byCountry = if (kind == Series.KIND_CARTOON) emptyMap() else countries.associateWith { c ->
            shown(index.sort(index.browse(Filter(countries = setOf(c), kind = kind)), SortOrder.RECENT))
                .sortedByDescending { it.poster != null }.take(ROW_SIZE)
        },
        topRated = Discover.topRated(all),
        ongoing = if (isSeries) index.browse(Filter(status = Series.STATUS_ONGOING, kind = kind)).take(ROW_SIZE) else emptyList(),
        // Favourite genres (first-start choice) first.
        genreRows = (genres + when (kind) {
            Series.KIND_SHOW -> listOf("talk", "religious", "fawazir", "cooking", "competition", "kidsshow", "sports", "documentary")
            Series.KIND_CARTOON -> listOf("action", "comedy", "fantasy", "kids", "family", "mystery", "romance")
            else -> listOf("bedouin", "shami", "comedy", "history", "crime", "saidi")
        }).distinct().map { g ->
            g to shown(index.browse(Filter(genres = setOf(g), kind = kind))).sortedByDescending { it.poster != null }.take(ROW_SIZE)
        }.filter { it.second.size >= if (isSeries) 4 else 2 },
        short = if (isSeries) Discover.shortSeries(all) else emptyList(),
        moods = if (isSeries) Discover.moods(all) else emptyList(),
        classics = if (kind == Series.KIND_CARTOON) all.filter { !it.isEnglish }.sortedWith(compareByDescending<Series> { it.poster != null }
            .thenByDescending { it.episodeCount }).take(ROW_SIZE) else emptyList(),
        english = if (kind == Series.KIND_CARTOON) all.filter { it.isEnglish }.sortedWith(compareByDescending<Series> { it.views }
            .thenByDescending { it.episodeCount }).take(ROW_SIZE) else emptyList(),
        decades = if (kind == Series.KIND_SHOW) emptyList()
        else listOf(2010, 2000, 1990, 1980).map { it to Discover.decade(all, it) }.filter { it.second.size >= 4 },
    )
}

/** The cache key of [homeLists] (shared with the start-up warm-up, so Home finds them ready). */
internal fun homeListsKey(index: CatalogIndex, kind: String, disliked: Set<String>, countries: List<String>, genres: List<String>) =
    listOf("h.lists", index, kind, disliked, countries, genres)

/** Builds the first Home section's rows off the main thread, at start-up. */
object HomeWarmup {
    fun warm(index: CatalogIndex, disliked: Set<String>) {
        val kind = Labels.kinds.first()
        val countries = Labels.favouriteCountries
        val genres = Labels.favouriteGenres
        app.mosalsalat.ui.components.ScreenCache.get(homeListsKey(index, kind, disliked, countries, genres)) {
            homeLists(index, kind, disliked, countries, genres)
        }
    }
}

@Composable
private fun HomeContent(nav: Nav, index: CatalogIndex, user: UserData, kind: String) {
    // "Not for me" series are kept out of suggestions; loved ones seed more of the same.
    val disliked = rememberCached("h.disliked", user.ratings) { user.disliked }
    val homeCountries = Labels.favouriteCountries
    val favouriteGenres = Labels.favouriteGenres
    val lists = remember(index, kind, disliked, homeCountries, favouriteGenres) {
        app.mosalsalat.ui.components.ScreenCache.get(homeListsKey(index, kind, disliked, homeCountries, favouriteGenres)) {
            homeLists(index, kind, disliked, homeCountries, favouriteGenres)
        }
    }
    val isSeries = kind == Series.KIND_SERIES
    val now = remember(index) { System.currentTimeMillis() / 1000 }
    val featured = lists.featured
    val top10 = lists.top10
    val newThisWeek = lists.newThisWeek
    val latestRamadan = lists.latestRamadan
    val ramadan = lists.ramadan
    val byCountry = lists.byCountry
    val topRated = lists.topRated
    val ongoing = lists.ongoing
    val genreRows = lists.genreRows
    val short = lists.short
    val moods = lists.moods
    val classics = lists.classics
    val english = lists.english
    val decades = lists.decades
    val loved by rememberCachedAsync<Pair<Series, List<Series>>?>(null, "h.loved", index, kind, user.ratings, user.lastWatched.keys) {
        val seeds = user.loved.filter { index.byId[it]?.kind == kind }
        Discover.becauseYouWatched(seeds, index, exclude = user.lastWatched.keys + user.ratings.keys)
            ?.let { (seed, list) -> seed to list.filter { it.kind == kind && it.id !in disliked } }?.takeIf { it.second.size >= 3 }
    }
    val container = LocalContainer.current
    val homeScope = rememberCoroutineScope()
    // Continue watching needs those series' episodes (the series list has none).
    LoadEpisodes(user.lastWatched.entries.sortedByDescending { it.value.at }.take(30).map { it.key })
    val continueItems = rememberCached("h.continue", index, index.version, kind, user.lastWatched, user.watched) {
        user.continueWatching(index, CONTINUE_DAYS).filter { it.series.kind == kind }
    }
    val myListNew = rememberCached("h.mylistnew", index, index.version, kind, user.myList, user.seenCounts) {
        user.myList.keys.mapNotNull { index.byId[it] }.filter { it.kind == kind && user.newEpisodes(it) > 0 }
    }
    val because by rememberCachedAsync<Pair<Series, List<Series>>?>(null, "h.because", index, kind, disliked, user.lastWatched.keys,
        user.lastWatched.entries.maxByOrNull { it.value.at }?.key) {
        val recent = user.lastWatched.entries.sortedByDescending { it.value.at }.map { it.key }
            .filter { index.byId[it]?.kind == kind }
            .filter { it !in disliked }
        Discover.becauseYouWatched(recent, index, exclude = user.lastWatched.keys + disliked)
            ?.let { (seed, list) -> seed to list.filter { it.kind == kind } }?.takeIf { it.second.size >= 3 }
    }
    // Started series 70%+ of the way through (episode lists of recently watched series are loaded above).
    val almostDone = rememberCached("h.almost", index, index.version, kind, user.lastWatched, user.watched) {
        user.almostDone(index).filter { it.first.kind == kind && it.first.id !in disliked }
    }
    val open: (Series, String) -> Unit = { s, key -> nav.openSeries(s.id, key) }

    // The parts of Home in the order chosen in Settings (Arrange Home), without the hidden ones.
    val sections: Map<String, LazyListScope.() -> Unit> = mapOf(
        HomeSections.CONTINUE to section {
            if (continueItems.isNotEmpty()) {
                item(key = "continue") {
                    // Older ones (not played for 60 days) are in My List > History.
                    SectionHeader(stringResource(R.string.row_continue), onSeeAll = {
                        app.mosalsalat.ui.mylist.MyListStart.history = true
                        nav.tab(app.mosalsalat.ui.Routes.MY_LIST)
                    })
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(continueItems, key = { it.series.id }, contentType = { "continue" }) { item ->
                            ContinueCard(item) { nav.play(item.series.id, item.ref.episode.v) }
                        }
                    }
                }
            }
        },
        HomeSections.ALMOST to section {
            if (almostDone.size >= 2) {
                item(key = "almost-done", contentType = "row") {
                    val left = almostDone.toMap()
                    SeriesRow(stringResource(R.string.row_almost_done), almostDone.map { it.first }, "almost", open,
                        badge = { s -> left[s]?.let { plural(R.plurals.episodes_left, it, it) } })
                }
            }
        },
        HomeSections.MY_LIST to section {
            item(key = "mylist-new") {
                SeriesRow(stringResource(R.string.row_mylist_new), myListNew, "mylistnew", open,
                    badge = { user.newEpisodes(it).let { n -> plural(R.plurals.new_episodes_badge, n, n) } })
            }
        },
        HomeSections.TOP10 to section {
            if (top10.isNotEmpty()) {
                item(key = "top10") { Top10Row(stringResource(R.string.row_top10), top10, open) }
            }
        },
        HomeSections.FOR_YOU to section {
            loved?.let { (seed, list) ->
                item(key = "loved", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_loved, seed.title), list, "loved", open)
                }
            }
            because?.let { (seed, list) ->
                item(key = "because", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_because, seed.title), list, "because", open)
                }
            }
        },
        HomeSections.NEW to section {
            item(key = "new-week", contentType = "row") {
                SeriesRow(stringResource(R.string.row_new_week), newThisWeek, "new", open,
                    onSeeAll = { nav.browse(Filter(sort = SortOrder.RECENT, kind = kind)) })
            }
        },
        HomeSections.RAMADAN to section {
            val season = index.catalog.ramadan
            val today = app.mosalsalat.ui.ramadan.localToday()
            if (season != null && season.phase(today) != app.mosalsalat.core.RamadanSeason.Phase.AFTER && kind == Series.KIND_SERIES) {
                // The coming / current Ramadan: countdown or day of Ramadan, then today's episodes.
                item(key = "ramadan-banner") {
                    app.mosalsalat.ui.ramadan.RamadanBanner(season, today, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                        onClick = { nav.ramadan() })
                }
                val seasonSeries = app.mosalsalat.core.RamadanGuide.seasonSeries(index, season)
                val tonight = if (season.phase(today) == app.mosalsalat.core.RamadanSeason.Phase.DURING)
                    app.mosalsalat.core.RamadanGuide.today(seasonSeries, now) else emptyList()
                if (tonight.isNotEmpty()) {
                    item(key = "ramadan-tonight", contentType = "row") {
                        val times = tonight.toMap()
                        SeriesRow(stringResource(R.string.ramadan_tonight), tonight.map { it.first }, "rtoday", open,
                            badge = { s -> times[s]?.let { app.mosalsalat.ui.ramadan.timeOfDay(it) } })
                    }
                } else if (seasonSeries.isNotEmpty()) {
                    item(key = "ramadan-season", contentType = "row") {
                        SeriesRow(stringResource(R.string.ramadan_on_app, season.year), seasonSeries.take(ROW_SIZE), "rseason", open,
                            onSeeAll = { nav.ramadan() })
                    }
                }
            } else if (latestRamadan != null) {
                item(key = "ramadan", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_ramadan, latestRamadan), ramadan, "ramadan", open,
                        onSeeAll = { nav.browse(Filter(ramadan = latestRamadan, kind = kind)) })
                }
            }
        },
        HomeSections.CLASSICS to section {
            if (classics.isNotEmpty()) {
                item(key = "classics", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_cartoon_classics), classics, "classics", open,
                        onSeeAll = { nav.browse(Filter(sort = SortOrder.EPISODES, kind = kind, lang = Series.LANG_AR)) })
                }
            }
            if (english.isNotEmpty()) {
                item(key = "english", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_english_cartoons), english, "english", open,
                        onSeeAll = { nav.browse(Filter(kind = kind, lang = Series.LANG_EN)) })
                }
            }
        },
        HomeSections.COUNTRIES to section {
            byCountry.keys.forEach { code ->
                item(key = "country-$code", contentType = "row") {
                    val title = when (code) {
                        "SY" -> stringResource(R.string.row_country_SY)
                        "EG" -> stringResource(R.string.row_country_EG)
                        "JO" -> stringResource(R.string.row_country_JO)
                        else -> null
                    }
                    val rowTitle = if (isSeries && title != null) title else "${stringResource(Labels.kindRes(kind))} ${countryLabel(code)}"
                    SeriesRow("${flagOf(code)}  $rowTitle", byCountry[code].orEmpty(), "c$code", open,
                        onSeeAll = { nav.browse(Filter(countries = setOf(code), kind = kind)) })
                }
            }
        },
        HomeSections.TOP to section {
            item(key = "top", contentType = "row") {
                SeriesRow(stringResource(R.string.row_top_rated), topRated, "top", open,
                    onSeeAll = { nav.browse(Filter(sort = SortOrder.RATING, kind = kind)) })
            }
        },
        HomeSections.ONGOING to section {
            item(key = "ongoing", contentType = "row") {
                SeriesRow(stringResource(R.string.row_ongoing), ongoing, "ongoing", open,
                    onSeeAll = { nav.browse(Filter(status = Series.STATUS_ONGOING, kind = kind)) })
            }
        },
        HomeSections.GENRES to section {
            item(key = "genres") {
                SectionHeader(stringResource(R.string.row_genres))
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    index.genresFor(kind).forEach { g ->
                        SuggestionChip(onClick = { nav.browse(Filter(genres = setOf(g.value), kind = kind)) },
                            label = { Text(genreLabel(g.value)) })
                    }
                }
            }
            genreRows.forEach { (g, list) ->
                item(key = "genre-$g", contentType = "row") {
                    SeriesRow(genreLabel(g), list, "g$g", open, onSeeAll = { nav.browse(Filter(genres = setOf(g), kind = kind)) })
                }
            }
        },
        HomeSections.MOODS to section {
            moods.forEach { (mood, list) ->
                item(key = "mood-$mood", contentType = "row") {
                    SeriesRow(stringResource(moodTitle(mood)), list, "mood-$mood", open)
                }
            }
        },
        HomeSections.SHORT to section {
            item(key = "short", contentType = "row") {
                SeriesRow(stringResource(R.string.row_short), short, "short", open,
                    onSeeAll = { nav.browse(Filter(sort = SortOrder.EPISODES, kind = kind)) })
            }
        },
        HomeSections.DECADES to section {
            decades.forEach { (d, list) ->
                item(key = "decade-$d", contentType = "row") {
                    SeriesRow(stringResource(R.string.row_decade, d, d + 9), list, "d$d", open,
                        onSeeAll = { nav.browse(Filter(decade = d, kind = kind)) })
                }
            }
        },
    )
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    app.mosalsalat.ui.ScrollToTopOnReselect(app.mosalsalat.ui.Routes.HOME) { listState.animateScrollToItem(0) }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (featured.isNotEmpty()) {
            item(key = "featured") {
                FeaturedBanner(
                    featured,
                    onOpen = open,
                    onPlay = { s ->
                        homeScope.launch {
                            container.catalog.withEpisodes(s.id)?.let { full ->
                                user.resumePoint(full)?.let { nav.play(s.id, it.ref.episode.v) }
                            } ?: nav.openSeries(s.id)
                        }
                    },
                    inMyList = { it.id in user.myList },
                )
            }
        }
        // "Take it with you": the episode just stopped part-way on the TV.
        item(key = "handoff") { app.mosalsalat.ui.components.HandoffCard(index, onPlay = { s, v -> nav.play(s, v) }) }
        HomeSections.order.filter { it in HomeSections.PHONE && it !in HomeSections.hidden }
            .forEach { sections[it]?.invoke(this) }
        item(key = "end") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun FeaturedBanner(
    items: List<Series>,
    onOpen: (Series, String) -> Unit,
    onPlay: (Series) -> Unit,
    inMyList: (Series) -> Boolean,
) {
    val container = LocalContainer.current
    val pager = rememberPagerState { items.size }
    LaunchedEffect(pager, items.size) {
        while (items.size > 1) {
            delay(6_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    Column(Modifier.padding(top = 4.dp)) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 10.dp,
        ) { page ->
            val s = items[page]
            val key = "banner/${s.id}"
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(16.dp))
                    .shimmer()
                    .clickable { onOpen(s, key) },
            ) {
                AsyncImage(
                    model = s.backdrop ?: s.thumb,
                    contentDescription = s.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33000000), Color(0xF0000000)))),
                )
                Row(
                    Modifier.align(Alignment.BottomStart).padding(14.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (s.poster != null) {
                        AsyncImage(
                            model = s.poster,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(64.dp)
                                .aspectRatio(2f / 3f)
                                .sharedPoster(key)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = titleLettering(26f), color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                s.year?.toString(),
                                s.countries.firstOrNull()?.let { flagOf(it) },
                                s.genres.firstOrNull()?.let { genreLabel(it) },
                                plural(R.plurals.episodes_count, s.episodeCount, s.episodeCount),
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xDDFFFFFF),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onPlay(s) }) {
                                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.watch_now))
                            }
                            val listed = inMyList(s)
                            FilledTonalButton(onClick = { container.userData.toggleMyList(s) }) {
                                Icon(if (listed) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.nav_mylist))
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(items.size) { i ->
                val selected = i == pager.currentPage
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = if (selected) 18.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                )
            }
        }
    }
}

/** Title of a mood row (Discover.moods). */
fun moodTitle(key: String): Int = when (key) {
    Discover.MOOD_SHORT_COMEDY -> R.string.mood_short_comedy
    Discover.MOOD_FAMILY -> R.string.mood_family
    else -> R.string.mood_ramadan_classics
}

/** A part of Home: what it adds to the list. */
private fun section(block: LazyListScope.() -> Unit): LazyListScope.() -> Unit = block
