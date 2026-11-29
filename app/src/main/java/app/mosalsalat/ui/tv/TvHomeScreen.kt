package app.mosalsalat.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import app.mosalsalat.data.continueWatching
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.YouTubeLinks
import coil.compose.AsyncImage

private const val ROW = 24

private data class TvRow(val title: String, val items: List<Series>)

/** Home (kind = null) or one section: big preview of the focused title + rows. */
@Composable
fun TvHomeScreen(nav: TvNav, kind: String?) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    if (index == null || index.catalog.series.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.refreshing) CircularProgressIndicator()
            else Text(state.error?.let { stringResource(R.string.catalog_error, it) } ?: stringResource(R.string.tv_link_hint),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(48.dp))
        }
        return
    }
    val rows = tvRows(index, user, kind)
    val continueItems = remember(index, user.lastWatched, user.watched, kind) {
        user.continueWatching(index).filter { kind == null || it.series.kind == kind }
    }
    var focused by remember(kind) { mutableStateOf(rows.firstOrNull()?.items?.firstOrNull()) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(kind) { runCatching { firstFocus.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        Hero(focused, Modifier.fillMaxWidth().height(300.dp))
        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp), modifier = Modifier.weight(1f)) {
            if (continueItems.isNotEmpty()) {
                item(key = "continue") {
                    Column(Modifier.padding(bottom = 18.dp)) {
                        Text(stringResource(R.string.row_continue), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            items(continueItems, key = { it.series.id }) { item ->
                                TvWideCard(
                                    image = YouTubeLinks.thumbnail(item.ref.episode.v, "hqdefault"),
                                    title = item.series.title,
                                    subtitle = stringResource(R.string.episode_n, item.ref.episode.n),
                                    progress = item.fraction,
                                    onClick = { nav.go(TvDest.Play(item.series.id, item.ref.episode.v)) },
                                    onFocus = { if (it) focused = item.series },
                                    focusModifier = if (item == continueItems.first()) Modifier.focusRequester(firstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }
            rows.forEachIndexed { i, row ->
                item(key = "row-$i-${row.title}") {
                    TvSeriesRow(
                        row.title, row.items,
                        onFocus = { focused = it },
                        onOpen = { nav.go(TvDest.Detail(it.id)) },
                        firstFocus = if (i == 0 && continueItems.isEmpty()) firstFocus else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun Hero(series: Series?, modifier: Modifier) {
    Crossfade(targetState = series, label = "hero", modifier = modifier) { s ->
        Box(Modifier.fillMaxSize()) {
            if (s != null) {
                AsyncImage(
                    model = s.backdrop ?: YouTubeLinks.thumbnail(s.allEpisodes.firstOrNull()?.episode?.v ?: "", "maxresdefault"),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val bg = MaterialTheme.colorScheme.background
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), bg))))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.85f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 16.dp).widthIn(max = 720.dp)) {
                    Text(s.title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(seriesMeta(s), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    s.overview?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun tvRows(index: CatalogIndex, user: UserData, kind: String?): List<TvRow> {
    val titleMyList = stringResource(R.string.nav_mylist)
    val titleNew = stringResource(R.string.row_new_week)
    val titleTop = stringResource(R.string.row_top_rated)
    val titleClassics = stringResource(R.string.row_cartoon_classics)
    val sectionTitles = Labels.kinds.associateWith { stringResource(Labels.kindRes(it)) }
    val countryTitles = Labels.favouriteCountries.associateWith { "${flagOf(it)}  ${countryLabel(it)}" }
    val genreKeys = when (kind) {
        Series.KIND_SHOW -> listOf("talk", "religious", "fawazir", "cooking", "competition", "kidsshow", "sports")
        Series.KIND_CARTOON -> listOf("action", "comedy", "fantasy", "kids", "family")
        Series.KIND_SERIES -> listOf("bedouin", "shami", "comedy", "history", "crime", "saidi", "social")
        else -> emptyList()
    }
    val genreTitles = genreKeys.associateWith { genreLabel(it) }
    val ramadanTitle = stringResource(R.string.ramadan_badge, 0).substringBefore("0").trim()
    return remember(index, kind, user.myList) {
        val now = System.currentTimeMillis() / 1000
        val pool = if (kind == null) index.catalog.series else index.ofKind(kind)
        fun poster(list: List<Series>) = list.sortedByDescending { it.poster != null }.take(ROW)
        buildList {
            val mine = user.myList.keys.mapNotNull { index.byId[it] }.filter { kind == null || it.kind == kind }
            if (mine.isNotEmpty()) add(TvRow(titleMyList, mine.take(ROW)))
            add(TvRow(titleNew, index.newSince(now, 7).filter { kind == null || it.kind == kind }.take(ROW)))
            if (kind == null) {
                Labels.kinds.forEach { k -> add(TvRow(sectionTitles.getValue(k), Discover.featured(index.ofKind(k), now, ROW))) }
            }
            if (kind == Series.KIND_CARTOON) {
                add(TvRow(titleClassics, pool.sortedWith(compareByDescending<Series> { it.poster != null }
                    .thenByDescending { it.episodeCount }).take(ROW)))
            }
            pool.mapNotNull { it.ramadan }.maxOrNull()?.let { y ->
                add(TvRow("$ramadanTitle $y", poster(index.browse(Filter(ramadan = y, kind = kind)))))
            }
            if (kind != Series.KIND_CARTOON) {
                Labels.favouriteCountries.forEach { c ->
                    add(TvRow(countryTitles.getValue(c), poster(index.sort(index.browse(Filter(countries = setOf(c), kind = kind)), SortOrder.RECENT))))
                }
            }
            add(TvRow(titleTop, Discover.topRated(pool, ROW)))
            genreKeys.forEach { g -> add(TvRow(genreTitles.getValue(g), poster(index.browse(Filter(genres = setOf(g), kind = kind))))) }
        }.filter { it.items.size >= 3 }
    }
}
