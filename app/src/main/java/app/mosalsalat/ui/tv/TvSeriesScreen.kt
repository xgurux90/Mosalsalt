package app.mosalsalat.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import app.mosalsalat.data.resumePoint
import app.mosalsalat.ui.components.PersonAvatar
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.YouTubeLinks
import coil.compose.AsyncImage

@Composable
fun TvSeriesScreen(nav: TvNav, seriesId: String) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    val series = index?.byId?.get(seriesId)
    if (index == null || series == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LaunchedEffect(series.id) { container.userData.markSeen(series) }
    val resume = remember(series, user.lastWatched, user.watched, user.progress) { user.resumePoint(series) }
    var seasonIdx by remember(series.id) {
        mutableIntStateOf(series.seasons.indexOf(resume?.ref?.season).coerceAtLeast(0))
    }
    val season = series.seasons.getOrNull(seasonIdx)
    val similar = remember(series, index) { Discover.similarTo(series, index.catalog.series, 20) }
    val people = remember(series) { (series.cast + series.directors).distinct().take(16) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(series.id) { runCatching { playFocus.requestFocus() } }
    val inList = series.id in user.myList

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = series.backdrop ?: YouTubeLinks.thumbnail(series.allEpisodes.firstOrNull()?.episode?.v ?: "", "maxresdefault"),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        val bg = MaterialTheme.colorScheme.background
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.55f), bg.copy(alpha = 0.92f), bg))))
        LazyColumn(contentPadding = PaddingValues(top = 56.dp, bottom = 56.dp)) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 56.dp).widthIn(max = 900.dp)) {
                    Text(series.title, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    series.titleEn?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(seriesMeta(series), style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    series.overview?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                    Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (resume != null) {
                            TvButton(
                                text = if (resume.isContinue) stringResource(R.string.continue_episode, resume.ref.episode.n)
                                else stringResource(R.string.play_episode, resume.ref.episode.n),
                                icon = Icons.Filled.PlayArrow,
                                primary = true,
                                onClick = { nav.go(TvDest.Play(series.id, resume.ref.episode.v)) },
                                modifier = Modifier.focusRequester(playFocus),
                            )
                        }
                        TvButton(
                            text = stringResource(if (inList) R.string.in_mylist else R.string.add_mylist),
                            icon = if (inList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            onClick = { container.userData.toggleMyList(series) },
                        )
                        resume?.let { r ->
                            TvButton(
                                text = stringResource(R.string.open_youtube),
                                icon = Icons.Filled.OpenInNew,
                                onClick = {
                                    YouTubeLinks.open(context, r.ref.episode.v, r.ref.season.playlistId, r.ref.indexInSeason, r.startSeconds)
                                },
                            )
                        }
                    }
                }
            }
            if (series.seasons.size > 1) {
                item(key = "seasons") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 28.dp),
                    ) {
                        itemsIndexed(series.seasons) { i, s ->
                            TvButton(stringResource(R.string.season_n, s.n), null, onClick = { seasonIdx = i }, primary = i == seasonIdx)
                        }
                    }
                }
            }
            if (season != null) {
                item(key = "episodes-$seasonIdx") {
                    val rowState = rememberLazyListState(
                        initialFirstVisibleItemIndex = resume?.takeIf { it.ref.season == season }?.ref?.indexInSeason ?: 0,
                    )
                    Column {
                    Text(stringResource(R.string.episodes_count, season.episodes.size), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 56.dp, top = 24.dp, bottom = 8.dp))
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        items(season.episodes, key = { it.v }) { ep ->
                            val watched = ep.v in user.watched
                            TvWideCard(
                                image = YouTubeLinks.thumbnail(ep.v),
                                title = episodeLabel(series, season.n, ep.n),
                                subtitle = if (ep.d > 0) stringResource(R.string.minutes, (ep.d + 30) / 60) else null,
                                progress = if (watched) 0f else user.progress[ep.v]?.fraction ?: 0f,
                                onClick = { nav.go(TvDest.Play(series.id, ep.v)) },
                                width = 240.dp,
                                badge = if (watched) Icons.Filled.CheckCircle else null,
                            )
                        }
                    }
                    }
                }
            }
            if (people.isNotEmpty()) {
                item(key = "people") {
                    Column {
                    Text(stringResource(R.string.cast), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 56.dp, top = 24.dp, bottom = 8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        items(people, key = { it }) { name ->
                            Column(Modifier.width(120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.tvFocus(CircleShape, onClick = { nav.go(TvDest.Person(name)) })) {
                                    PersonAvatar(name, index.catalog.people[name], 96.dp)
                                }
                                Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            }
                        }
                    }
                    }
                }
            }
            if (similar.isNotEmpty()) {
                item(key = "similar") {
                    Box(Modifier.padding(top = 24.dp)) {
                        TvSeriesRow(stringResource(R.string.row_similar), similar, onFocus = {}, onOpen = { nav.go(TvDest.Detail(it.id)) })
                    }
                }
            }
        }
    }
}

/** All works of an actor / director. */
@Composable
fun TvPersonScreen(nav: TvNav, name: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val index = state.index
    if (index == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val works = remember(index, name) { index.browse(Filter(person = name, sort = SortOrder.NEWEST_YEAR)) }
    val first = remember { FocusRequester() }
    LaunchedEffect(name) { runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
        Row(Modifier.padding(horizontal = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            PersonAvatar(name, index.catalog.people[name], 110.dp)
            Column(Modifier.padding(start = 24.dp)) {
                Text(name, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.person_works, works.size), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TvGrid(works, nav, first, Modifier.padding(top = 16.dp))
    }
}

/** Poster grid used by person, search and My List. */
@Composable
fun TvGrid(items: List<Series>, nav: TvNav, firstFocus: FocusRequester?, modifier: Modifier = Modifier) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(items, key = { it.id }) { s ->
            TvPosterCard(
                s, onFocus = {}, onClick = { nav.go(TvDest.Detail(s.id)) }, width = 0.dp,
                focusModifier = if (firstFocus != null && s == items.first()) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
}
