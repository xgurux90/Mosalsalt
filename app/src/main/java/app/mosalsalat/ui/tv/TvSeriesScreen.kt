package app.mosalsalat.ui.tv

import app.mosalsalat.ui.components.starsOf
import app.mosalsalat.ui.components.StarPanel
import app.mosalsalat.ui.components.WrittenTitle
import app.mosalsalat.data.UserData
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import app.mosalsalat.ui.theme.Corners
import androidx.compose.foundation.lazy.items

import androidx.compose.material.icons.filled.Person

import app.mosalsalat.ui.components.SafePinning
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.components.LoadEpisodes
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import app.mosalsalat.data.CatalogRefreshWorker
import app.mosalsalat.ui.components.airsLabel
import app.mosalsalat.ui.components.popularityText
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.components.rememberImageColor
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.YouTubeLinks

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)   // BringIntoViewRequester on older Compose
@Composable
fun TvSeriesScreen(nav: TvNav, seriesId: String) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    val series = index?.byId?.get(seriesId)
    LoadEpisodes(listOf(seriesId))   // the series list has no episodes; they arrive in a moment
    if (index == null || series == null) {
        app.mosalsalat.ui.components.WaitingOrUnavailable(missing = index != null, onBack = { nav.back() })
        return
    }
    val memory = nav.memoryFor(TvDest.Detail(seriesId))
    LaunchedEffect(series.id) { container.userData.markSeen(series) }
    val resume = remember(series, user.lastWatched, user.watched, user.progress) { user.resumePoint(series) }
    var seasonIdx by remember(series.id) {
        mutableIntStateOf(
            if (memory.season >= 0) memory.season else series.seasons.indexOf(resume?.ref?.season).coerceAtLeast(0),
        )
    }
    val season = series.seasons.getOrNull(seasonIdx)
    // Goes through every series: worked out off the main thread (the row is below the episodes).
    val profileNow = app.mosalsalat.data.CurrentProfile.value
    val similar by app.mosalsalat.ui.components.rememberCachedAsync(emptyList<Series>(), "tv.similar", series.id, index, kids, profileNow) {
        Discover.similarTo(series, index.catalog.series, 20).filter { !kids || profileNow.sees(it) }
    }
    val related = remember(series, index, kids, profileNow) {
        Discover.relatedTo(series, index).filter { !kids || profileNow.sees(it) }
    }
    val people = remember(series, kids) { if (kids) emptyList() else (series.cast + series.directors).distinct().take(16) }
    val resources = androidx.compose.ui.platform.LocalResources.current
    val headerRequester = remember { BringIntoViewRequester() }
    val headerScope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(series.id) { memory.restoreFocus(playFocus) }
    val inList = series.id in user.myList

    val accent = rememberUpdatedState(
        rememberImageColor(series.poster ?: series.thumb, MaterialTheme.colorScheme.primary, vivid = true),
    )
    CompositionLocalProvider(LocalTvAccent provides accent) {
    Box(Modifier.fillMaxSize()) {
        TvBackdrop(series, strong = true)
        TvPivot(fraction = 0.1f) {
            LazyColumn(state = memory.column, contentPadding = PaddingValues(top = TvPadV + 24.dp, bottom = 60.dp)) {
                item(key = "header") {
                    // Focus on the buttons shows the whole header (title, story) rather than
                    // scrolling the title off the top.
                    Column(
                        Modifier.padding(horizontal = TvPadH).widthIn(max = 860.dp)
                            .bringIntoViewRequester(headerRequester)
                            .onFocusChanged { if (it.hasFocus) headerScope.launch { delay(120); headerRequester.bringIntoView() } },
                    ) {
                        WrittenTitle(series.title, titleLettering(if (series.title.length > 18) 44f else 56f))
                        series.titleEn?.let {
                            Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        // One line of facts, then the story: the rest is behind More.
                        val genres = series.genres.take(3).map { genreLabel(it) }
                        Text((listOf(seriesMeta(series)) + genres).joinToString(" • "), style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp))
                        series.story?.let {
                            Text(it, style = tvReading().copy(shadow = TextOnArt), maxLines = 4, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 14.dp))
                        }
                        series.airs?.takeIf { series.isOngoing && it.days.isNotEmpty() }?.let {
                            Text(airsLabel(it), style = MaterialTheme.typography.titleSmall.copy(shadow = TextOnArt),
                                color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 10.dp))
                        }
                        // (Not a scrolling row: it would cut the glow around the focused button.)
                        var more by remember { mutableStateOf(false) }
                        FlowRow(
                            Modifier.padding(top = 26.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (resume != null) {
                                TvButton(
                                    text = if (resume.isContinue) stringResource(R.string.continue_episode, resume.ref.episode.n)
                                    else stringResource(R.string.play_episode, resume.ref.episode.n),
                                    icon = Icons.Filled.PlayArrow,
                                    primary = true,
                                    onClick = { nav.go(TvDest.Play(series.id, resume.ref.episode.v)) },
                                    onFocus = { if (it) memory.onFocused("buttons", "play", 0) },
                                    modifier = Modifier.focusRequester(playFocus).then(memory.modifierFor("buttons", "play", 1)),
                                )
                            }
                            TvButton(
                                text = stringResource(if (inList) R.string.in_mylist else R.string.add_mylist),
                                icon = if (inList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                onClick = { container.userData.toggleMyList(series) },
                                onFocus = { if (it) memory.onFocused("buttons", "list", 1) },
                                modifier = memory.modifierFor("buttons", "list", 1),
                            )
                            TvButton(
                                text = stringResource(R.string.more_actions),
                                icon = Icons.Filled.MoreHoriz,
                                onClick = { more = true },
                                onFocus = { if (it) memory.onFocused("buttons", "more", 2) },
                                modifier = memory.modifierFor("buttons", "more", 2),
                            )
                        }
                        if (more) {
                            TvSeriesMore(series, user, nav, onDismiss = { more = false }, onRemind = {
                                container.userData.toggleReminder(series)
                                state.index?.let { CatalogRefreshWorker.scheduleReminder(context, it, container.userData.data.value) }
                            })
                        }
                    }
                }
                if (series.seasons.size > 1) {
                    item(key = "seasons") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = TvPadH, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 28.dp),
                        ) {
                            itemsIndexed(series.seasons) { i, s ->
                                TvButton(stringResource(R.string.season_n, s.n), null, primary = i == seasonIdx,
                                    onClick = { seasonIdx = i; memory.season = i })
                            }
                        }
                    }
                }
                if (season != null) {
                    item(key = "season-tools-$seasonIdx") {
                        val allWatched = season.episodes.all { it.v in user.watched }
                        Row(Modifier.padding(start = TvPadH, end = TvPadH, top = 20.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            TvButton(
                                stringResource(if (allWatched) R.string.season_mark_unwatched else R.string.season_mark_watched),
                                if (allWatched) Icons.Filled.RadioButtonUnchecked else Icons.Filled.DoneAll,
                                onClick = { container.userData.setSeasonWatched(series.id, season.episodes.map { it.v }, !allWatched) },
                            )
                            // One star for each episode, lit when watched (nothing to press: it isn't in the remote's way).
                            if (!series.isShow) {
                                val stars = remember(season, user.watched, user.progress) { starsOf(season, user) }
                                StarPanel(stars, resume?.ref?.takeIf { it.season == season }?.indexInSeason, accent.value, maxStar = 30.dp)
                            }
                        }
                    }
                    item(key = "episodes-$seasonIdx") {
                        val rowKey = "episodes-$seasonIdx"
                        // The focused episode's summary (from elCinema) shows under the row.
                        var focusedSummary by remember(rowKey) { mutableStateOf<String?>(null) }
                        Column {
                        Box(Modifier.padding(top = 24.dp)) {
                            TvRowFrame(plural(R.plurals.episodes_count, season.size, season.size)) {
                                val rowState = memory.row(rowKey)
                                LaunchedEffect(rowKey) {
                                    if (memory.focusedRow != rowKey && resume?.ref?.season == season) {
                                        rowState.scrollToItem(resume.ref.indexInSeason)
                                    }
                                }
                                LazyRow(
                                    state = rowState,
                                    contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                ) {
                                    itemsIndexed(season.episodes, key = { _, e -> e.v }, contentType = { _, _ -> "episode" }) { i, ep ->
                                        val watched = ep.v in user.watched
                                        TvWideCard(
                                            image = YouTubeLinks.thumbnail(ep.v),
                                            title = episodeLabel(series, season.n, ep.n),
                                            subtitle = listOfNotNull(
                                                ep.title,
                                                if (ep.d > 0) stringResource(R.string.minutes, (ep.d + 30) / 60) else null,
                                            ).joinToString(" · ").ifEmpty { null },
                                            progress = if (watched) 0f else user.progress[ep.v]?.fraction ?: 0f,
                                            onClick = { nav.go(TvDest.Play(series.id, ep.v)) },
                                            onFocus = { if (it) { memory.onFocused(rowKey, ep.v, i); focusedSummary = ep.summary } },
                                            width = 240.dp,
                                            badge = if (watched) Icons.Filled.CheckCircle else null,
                                            // Hold OK: this episode and all before it are marked watched.
                                            onLongClick = {
                                                val n = container.userData.markWatchedUpTo(series, ep.v)
                                                android.widget.Toast.makeText(context,
                                                    resources.getQuantityString(R.plurals.marked_watched, n, n),
                                                    android.widget.Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = memory.modifierFor(rowKey, ep.v, i),
                                        )
                                    }
                                }
                            }
                        }
                        focusedSummary?.let {
                            Text(it, style = tvReading(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = TvPadH).widthIn(max = 900.dp))
                        }
                        }
                    }
                }
                // Programmes with many episodes: where to start (the most watched ones).
                val best = series.best.mapNotNull { series.find(it) }
                if (best.isNotEmpty()) {
                    item(key = "best") {
                        TvRowFrame(stringResource(R.string.most_watched_episodes)) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                items(best, key = { it.episode.v }, contentType = { "episode" }) { ref ->
                                    TvWideCard(
                                        image = YouTubeLinks.thumbnail(ref.episode.v),
                                        title = ref.episode.title ?: stringResource(R.string.episode_n, ref.episode.n),
                                        subtitle = null,
                                        progress = user.progress[ref.episode.v]?.fraction ?: 0f,
                                        onClick = { nav.go(TvDest.Play(series.id, ref.episode.v)) },
                                        width = 220.dp,
                                    )
                                }
                            }
                        }
                    }
                }
                if (people.isNotEmpty()) {
                    item(key = "people") {
                        TvRowFrame(stringResource(R.string.cast)) {
                            LazyRow(
                                state = memory.row("people"),
                                contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                itemsIndexed(people, key = { _, it -> it }) { i, name ->
                                    SafePinning {
                                        Column(Modifier.width(120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                memory.modifierFor("people", name, i).tvFocus(
                                                    CircleShape,
                                                    onFocus = { if (it) memory.onFocused("people", name, i) },
                                                    onClick = { nav.go(TvDest.Person(name)) },
                                                ),
                                            ) { PersonAvatar(name, index.catalog.people[name], 96.dp) }
                                            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, textAlign = TextAlign.Center,
                                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (related.isNotEmpty()) {
                    item(key = "related") {
                        TvSeriesRow(stringResource(R.string.row_related), "related", related, memory,
                            onFocus = {}, onOpen = { nav.go(TvDest.Detail(it.id)) })
                    }
                }
                val others = similar - related.toSet()
                if (others.isNotEmpty()) {
                    item(key = "similar") {
                        TvSeriesRow(stringResource(R.string.row_similar), "similar", others, memory,
                            onFocus = {}, onOpen = { nav.go(TvDest.Detail(it.id)) })
                    }
                }
            }
        }
    }
    }
}

/**
 * Everything about a series that isn't needed to start watching it: what is missing on YouTube, its
 * other names and how popular it is, then rating, reminder, shuffle, YouTube and "Report a problem".
 */
@Composable
internal fun TvSeriesMore(series: Series, user: UserData, nav: TvNav, onDismiss: () -> Unit, onRemind: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    var reporting by remember { mutableStateOf(false) }
    if (reporting) {
        TvProblemReport(series, onDismiss = onDismiss)
        return
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val rating = user.ratings[series.id] ?: 0
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 720.dp).heightIn(max = 500.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, Corners.sheet)
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(series.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() })
            listOfNotNull(
                app.mosalsalat.ui.detail.completenessLine(series),
                series.aka.takeIf { it.isNotEmpty() }?.let { app.mosalsalat.ui.detail.alsoKnownAs(series) },
                if (series.rerun && series.isOngoing) stringResource(R.string.rerun_note) else null,
                popularityText(series),
            ).forEach {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TvButton(
                    text = stringResource(R.string.rate_love),
                    icon = if (rating > 0) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    primary = rating > 0,
                    onClick = { container.userData.rate(series.id, 1) },
                    modifier = Modifier.focusRequester(first),
                )
                TvButton(
                    text = stringResource(R.string.rate_dislike),
                    icon = if (rating < 0) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                    primary = rating < 0,
                    onClick = { container.userData.rate(series.id, -1) },
                )
                if (series.isOngoing && series.airs?.days?.isNotEmpty() == true) {
                    val reminded = series.id in user.reminders
                    TvButton(
                        text = stringResource(if (reminded) R.string.reminder_on else R.string.remind_me),
                        icon = if (reminded) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
                        primary = reminded,
                        onClick = onRemind,
                    )
                }
                // Programmes and cartoons: random episodes one after another.
                if ((series.isShow || series.kind == Series.KIND_CARTOON) && series.hasEpisodes && series.episodeCount > 2) {
                    TvButton(
                        text = stringResource(R.string.shuffle_play),
                        icon = Icons.Filled.Shuffle,
                        onClick = {
                            onDismiss()
                            app.mosalsalat.data.PlayQueue.shuffle(series, user)?.let { (sid, vid) -> nav.go(TvDest.Play(sid, vid)) }
                        },
                    )
                }
                user.resumePoint(series)?.let { r ->
                    TvButton(
                        text = stringResource(R.string.open_youtube),
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = {
                            YouTubeLinks.open(context, r.ref.episode.v, r.ref.season.playlistId, r.ref.indexInSeason, r.startSeconds)
                        },
                    )
                }
                TvButton(stringResource(R.string.problem_title), Icons.Outlined.Flag, onClick = { reporting = true })
                TvButton(stringResource(R.string.close), null, onClick = onDismiss)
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
    val memory = nav.memoryFor(TvDest.Person(name))
    val works = remember(index, name) { index.browse(Filter(person = name, sort = SortOrder.NEWEST_YEAR)) }
    val info = app.mosalsalat.ui.components.rememberPersonInfo(name)
    val first = remember { FocusRequester() }
    LaunchedEffect(name) { memory.restoreFocus(first) }
    val oftenWith = remember(works) { app.mosalsalat.core.Discover.oftenWith(name, works) }
    // One scrolling page: the artist's details and "often with" sit above their series, so the
    // posters get the whole screen once you move down to them (Up brings the details back).
    TvGrid(works, nav, memory, "works", first, Modifier.fillMaxSize()) {
        item(key = "person-header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            Row(Modifier.padding(top = TvPadV + 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(name, index.catalog.people[name], 110.dp)
                Column(Modifier.padding(start = 24.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(name, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                        info?.nick?.let {
                            Text("  «$it»", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        listOfNotNull(info?.let { app.mosalsalat.ui.components.personFacts(it) },
                            plural(R.plurals.series_count, works.size, works.size)).joinToString(" • "),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    info?.bio?.let { bio ->
                        // A focusable block: Select shows the whole biography, Back / Select again shortens it.
                        var expanded by remember(name) { mutableStateOf(false) }
                        Column(
                            Modifier.padding(top = 10.dp).widthIn(max = 1100.dp)
                                .tvFocus(onClick = { expanded = !expanded }, shape = Corners.card, scale = 1.02f, glow = false)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(bio, style = tvReading(),
                                maxLines = if (expanded) 14 else 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(if (expanded) R.string.person_less else R.string.person_more) +
                                    "   ·   " + stringResource(R.string.person_source),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        if (oftenWith.isNotEmpty()) item(key = "often-with", span = { GridItemSpan(maxLineSpan) }, contentType = "often") {
            Column {
                Text(stringResource(R.string.often_with), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
                LazyRow(
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(oftenWith, key = { it }) { other ->
                        Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.tvFocus(CircleShape, onClick = { nav.go(TvDest.Person(other)) })) {
                                PersonAvatar(other, index.catalog.people[other], 72.dp)
                            }
                            Text(other, style = MaterialTheme.typography.titleSmall, maxLines = 2, textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Poster grid used by person, search and My List; remembers the focused poster. */
@Composable
fun TvGrid(
    items: List<Series>,
    nav: TvNav,
    memory: TvScreenMemory,
    gridKey: String,
    firstFocus: FocusRequester?,
    modifier: Modifier = Modifier,
    onOpen: (Series) -> Unit = {},
    header: (LazyGridScope.() -> Unit)? = null,
) {
    TvPivot(fraction = 0.15f) {
        LazyVerticalGrid(
            state = memory.grid,
            columns = GridCells.Adaptive(140.dp),
            contentPadding = PaddingValues(horizontal = TvPadH, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = modifier.fillMaxWidth(),
        ) {
            header?.invoke(this)
            itemsIndexed(items, key = { _, it -> it.id }, contentType = { _, _ -> "card" }) { i, s ->
                TvPosterCard(
                    s,
                    onFocus = { memory.onFocused(gridKey, s.id, i) },
                    onClick = { onOpen(s); nav.go(TvDest.Detail(s.id)) },
                    width = 0.dp,
                    focusModifier = memory.modifierFor(gridKey, s.id, i)
                        .then(if (firstFocus != null && i == 0) Modifier.focusRequester(firstFocus) else Modifier),
                )
            }
        }
    }
}

/** Longer text on the TV (story, biography, episode summary): read from the sofa, so bigger and airier. */
@Composable
internal fun tvReading() = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 30.sp)
