@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.home

import app.mosalsalat.data.followed
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.mosalsalat.ui.LocalBarSpace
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

    // December and January: the card of the year, in the menu too.
    val inYearSeason = remember { app.mosalsalat.data.YearReview.inSeason(System.currentTimeMillis()) }

    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Height of the bar over the top of Home (it changes with the text size).
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(statusTop + 100.dp) }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { container.catalog.refreshAsync() },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (index == null || index.catalog.series.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(top = headerHeight), contentAlignment = Alignment.Center) {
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
            Box(Modifier.fillMaxSize().padding(top = headerHeight)) { EmptyState(stringResource(R.string.kind_empty)) }
        } else {
            HomeContent(nav, index, user, kind, listState, headerHeight)
        }
        HomeTopBar(
            statusTop = statusTop,
            tab = tab,
            onTab = { tab = it },
            listState = listState,
            onSurprise = if (index == null) null else ({
                Discover.surprise(index.ofKind(kind).ifEmpty { index.catalog.series })?.let {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    nav.openSeries(it.id)
                }
            }),
            onSchedule = nav::schedule,
            onYear = if (inYearSeason) nav::year else null,
            onStats = nav::stats,
            onSettings = nav::settings,
            modifier = Modifier.onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
        )
    }
}

/**
 * The top of Home, over the banner: the app's name, the Series / Programmes / Cartoons switch
 * and one menu button (surprise me, stats, settings). Clear over the artwork; it fills in with the
 * page colour once the banner has scrolled away (the fill is drawn only, nothing recomposes).
 */
@Composable
private fun HomeTopBar(
    statusTop: Dp,
    tab: Int,
    onTab: (Int) -> Unit,
    listState: LazyListState,
    onSurprise: (() -> Unit)?,
    onSchedule: () -> Unit,
    onYear: (() -> Unit)?,
    onStats: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scrolled by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }
    val fill = animateFloatAsState(if (scrolled) 1f else 0f, label = "home-bar")
    val page = colors.background
    val light = page.luminance() > 0.5f
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // A soft shade keeps the status bar and the switch readable over bright artwork.
                // (Light on Paper, where the clock and the name are dark.)
                drawRect(
                    if (light) Brush.verticalGradient(0f to page.copy(alpha = 0.92f), 0.6f to page.copy(alpha = 0.75f), 1f to Color.Transparent)
                    else Brush.verticalGradient(listOf(Color(0x88000000), Color.Transparent)),
                )
                drawRect(page.copy(alpha = fill.value * 0.97f))
            }
            .padding(top = statusTop),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                // No blurred shadow: the bar sits on a dark fade already, and it is redrawn on every scroll frame.
                style = titleLettering(24f, shadow = false),
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            HomeMenu(onSurprise, onSchedule, onYear, onStats, onSettings)
        }
        KindSwitch(tab, onTab, Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp))
    }
}

/** Series / Programmes / Cartoons as one small pill with the chosen part lit. */
@Composable
private fun KindSwitch(tab: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainerHigh.copy(alpha = 0.88f),
        contentColor = colors.onSurface,
        modifier = modifier,
    ) {
        Row(Modifier.selectableGroup().padding(3.dp)) {
            Labels.kinds.forEachIndexed { i, k ->
                val selected = tab == i
                Text(
                    stringResource(Labels.kindRes(k)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) colors.primary else Color.Transparent)
                        .selectable(selected = selected, onClick = { onTab(i) }, role = Role.Tab)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** One button for the extras that used to crowd the top of Home. */
@Composable
private fun HomeMenu(onSurprise: (() -> Unit)?, onSchedule: () -> Unit, onYear: (() -> Unit)?, onStats: () -> Unit, onSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)) {
            IconButton(onClick = { open = true }) {
                Icon(Icons.Filled.MoreVert, stringResource(R.string.home_menu))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onSurprise != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.surprise_me)) },
                    leadingIcon = { Icon(Icons.Filled.Casino, null) },
                    onClick = { open = false; onSurprise() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.schedule_title)) },
                leadingIcon = { Icon(Icons.Filled.CalendarMonth, null) },
                onClick = { open = false; onSchedule() },
            )
            if (onYear != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.year_title)) },
                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, null) },
                    onClick = { open = false; onYear() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.stats_title)) },
                leadingIcon = { Icon(Icons.Filled.BarChart, null) },
                onClick = { open = false; onStats() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings)) },
                leadingIcon = { Icon(Icons.Filled.Settings, null) },
                onClick = { open = false; onSettings() },
            )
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
    /** Turkish, Indian, Chinese...: the countries outside the Arab world with the most titles. */
    val world: List<Pair<String, List<Series>>> = emptyList(),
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
        world = if (!isSeries) emptyList() else Discover.worldRows(index, kind, ROW_SIZE, disliked),
        topRated = Discover.topRated(all),
        ongoing = if (isSeries) index.browse(Filter(status = Series.STATUS_ONGOING, kind = kind)).take(ROW_SIZE) else emptyList(),
        // Favourite genres (first-start choice) first.
        genreRows = (genres + when (kind) {
            Series.KIND_SHOW -> listOf("talk", "religious", "fawazir", "cooking", "competition", "theatre", "music", "kidsshow", "sports", "documentary", "health", "comedy")
            Series.KIND_CARTOON -> listOf("action", "comedy", "fantasy", "kids", "family", "mystery", "romance")
            else -> listOf("bedouin", "shami", "comedy", "history", "romance", "crime", "family", "saidi")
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
private fun HomeContent(nav: Nav, index: CatalogIndex, user: UserData, kind: String, listState: LazyListState, headerHeight: Dp) {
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
                    val width = app.mosalsalat.ui.components.continueCardWidth(continueItems.size)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(continueItems, key = { it.series.id }, contentType = { "continue" }) { item ->
                            ContinueCard(
                                item,
                                onClick = { nav.play(item.series.id, item.ref.episode.v) },
                                modifier = Modifier.animateItem(),
                                width = width,
                                onDetails = { nav.openSeries(item.series.id) },
                                onRemove = { container.userData.removeFromHistory(item.series.id) },
                            )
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
                    app.mosalsalat.core.RamadanGuide.tonight(seasonSeries, now, user.followed()) else emptyList()
                if (tonight.isNotEmpty()) {
                    item(key = "ramadan-tonight", contentType = "row") {
                        app.mosalsalat.ui.ramadan.TonightRow(tonight, "rtoday", open)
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
        HomeSections.WORLD to section {
            lists.world.forEach { (code, list) ->
                item(key = "world-$code", contentType = "row") {
                    SeriesRow("${flagOf(code)}  ${stringResource(Labels.kindRes(kind))} ${countryLabel(code)}", list, "w$code", open,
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
    app.mosalsalat.ui.ScrollToTopOnReselect(app.mosalsalat.ui.Routes.HOME) { listState.animateScrollToItem(0) }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBarSpace.current)) {
        if (featured.isEmpty()) {
            // No banner: the rows start below the bar at the top.
            item(key = "top-space") { Spacer(Modifier.height(headerHeight)) }
        } else {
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
                    listState = listState,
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

/**
 * The full-bleed banner at the top of Home: the artwork runs edge to edge (under the status bar
 * and the bar over it) and fades into the page, with the title, details and buttons on the fade.
 */
@Composable
private fun FeaturedBanner(
    items: List<Series>,
    onOpen: (Series, String) -> Unit,
    onPlay: (Series) -> Unit,
    inMyList: (Series) -> Boolean,
    listState: LazyListState,
) {
    val still = app.mosalsalat.ui.components.rememberReducedMotion()
    val container = LocalContainer.current
    val pager = rememberPagerState { items.size }
    LaunchedEffect(pager, items.size) {
        while (items.size > 1) {
            delay(6_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    val page = MaterialTheme.colorScheme.background
    val onPage = MaterialTheme.colorScheme.onBackground
    val light = page.luminance() > 0.5f
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val wide = screen.screenWidthDp >= app.mosalsalat.ui.SIDE_MENU_FROM_DP
    Box(Modifier.fillMaxWidth().clipToBounds().heroHeight(if (wide) (screen.screenHeightDp * 0.7f).coerceIn(260f, 680f).dp else 520.dp)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { i ->
            val s = items[i]
            val key = "banner/${s.id}"
            Box(
                Modifier
                    .fillMaxSize()
                    .then(s.color?.let { Modifier.background(Color(0xFF000000.toInt() or it)) } ?: Modifier.shimmer())
                    .clickable { onOpen(s, key) },
            ) {
                AsyncImage(
                    model = s.backdrop ?: s.art ?: s.thumb,
                    contentDescription = s.title,
                    contentScale = app.mosalsalat.ui.components.CropBars,
                    // The picture moves slower than the page as it scrolls away (drawn only).
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        translationY = if (still || listState.firstVisibleItemIndex > 0) 0f
                        else listState.firstVisibleItemScrollOffset * 0.35f
                    },
                )
                // Into the page colour at the bottom, where the text sits.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent, 0.42f to Color.Transparent,
                            0.72f to page.copy(alpha = 0.82f), 1f to page,
                        ),
                    ),
                )
                Column(
                    Modifier.align(Alignment.BottomStart).widthIn(max = 640.dp).fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 26.dp),
                ) {
                    Text(s.title, style = titleLettering(if (wide) 42f else 30f, shadow = !light), color = onPage,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            s.year?.let { app.mosalsalat.ui.localNumber(it) },
                            s.countries.firstOrNull()?.let { flagOf(it) },
                            s.genres.firstOrNull()?.let { genreLabel(it) },
                            plural(R.plurals.episodes_count, s.episodeCount, s.episodeCount),
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = onPage.copy(alpha = 0.8f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    // Room for a taste of the story on a tall wide screen (not on a phone lying down).
                    s.overview?.takeIf { wide && screen.screenHeightDp >= 600 }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = onPage.copy(alpha = 0.9f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlay(s) }) {
                            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.watch_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val listed = inMyList(s)
                        FilledTonalButton(onClick = { container.userData.toggleMyList(s) }) {
                            Icon(if (listed) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.nav_mylist), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        // Which slide: small dots at the bottom edge.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) {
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

/** The banner's height: a little taller than wide on phones, at most [max]. */
private fun Modifier.heroHeight(max: Dp): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = minOf((w * 1.08f).toInt(), max.roundToPx())
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
    layout(w, h) { p.place(0, 0) }
}

/** Title of a mood row (Discover.moods). */
fun moodTitle(key: String): Int = when (key) {
    Discover.MOOD_SHORT_COMEDY -> R.string.mood_short_comedy
    Discover.MOOD_FAMILY -> R.string.mood_family
    else -> R.string.mood_ramadan_classics
}

/** A part of Home: what it adds to the list. */
private fun section(block: LazyListScope.() -> Unit): LazyListScope.() -> Unit = block
