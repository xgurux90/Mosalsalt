@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.mosalsalat.ui.detail

import androidx.compose.ui.zIndex
import app.mosalsalat.ui.components.starsOf
import app.mosalsalat.ui.components.rememberGround
import app.mosalsalat.ui.components.StarPanel
import app.mosalsalat.ui.components.WrittenTitle
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.components.sharedPoster
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import app.mosalsalat.ui.zeroDigit
import app.mosalsalat.ui.withDigits
import app.mosalsalat.ui.audioLabel
import app.mosalsalat.ui.missingCount
import app.mosalsalat.ui.localDecimal
import app.mosalsalat.ui.components.SwipeAction
import app.mosalsalat.ui.components.CropBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.components.LoadEpisodes
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.MyLocation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import app.mosalsalat.ui.components.ProblemReportDialog
import androidx.compose.material.icons.outlined.Flag
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.components.BadgeStyle
import app.mosalsalat.ui.components.AppBadge
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import app.mosalsalat.ui.components.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import app.mosalsalat.core.Episode
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.data.CatalogRefreshWorker
import app.mosalsalat.data.Notifications
import app.mosalsalat.ui.components.SeriesFeedback
import app.mosalsalat.data.UserData
import app.mosalsalat.data.resumePoint
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.PeopleRow
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.components.SeriesRow
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.rememberImageColor
import app.mosalsalat.ui.components.shimmer
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.player.TvHintDialog
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.ui.statusLabel
import app.mosalsalat.util.YouTubeLinks
import coil3.compose.AsyncImage
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import app.mosalsalat.ui.LocalBarHidden
import app.mosalsalat.ui.LocalBarSpace
import app.mosalsalat.ui.components.PosterCard

@Composable
fun SeriesScreen(nav: Nav, seriesId: String, sharedKey: String?) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    val series = index?.byId?.get(seriesId)
    LoadEpisodes(listOf(seriesId))   // the series list has no episodes; they arrive in a moment

    // The buttons sit on the picture: a disc of the page's colour keeps them readable on any of them.
    val onPicture = IconButtonDefaults.iconButtonColors(
        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onBackground,
    )
    // The picture goes up under the clock. Once it has scrolled away, a bar in the page's colour
    // with the title takes its place (and the tabs stop under it).
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()
    val barPx = with(androidx.compose.ui.platform.LocalDensity.current) { (statusTop + SERIES_BAR).roundToPx() }
    val collapsed by remember(listState, barPx) {
        derivedStateOf { (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "tabs" }?.offset ?: Int.MAX_VALUE) < barPx }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = statusTop),
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    if (collapsed && series != null) {
                        Text(series.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = nav::back, colors = onPicture) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (series != null) {
                        IconButton(onClick = { app.mosalsalat.ui.mylist.AddToList.series = series }, colors = onPicture) {
                            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.add_to_list))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        if (index == null || series == null) {
            app.mosalsalat.ui.components.WaitingOrUnavailable(
                missing = index != null, onBack = nav::back, modifier = Modifier.padding(padding),
            )
        } else {
            // (A moment after the page opened: it draws everything again when the data changes.)
            LaunchedEffect(series.id, series.episodeCount) {
                kotlinx.coroutines.delay(700)
                container.userData.markSeen(series)
            }
            SeriesContent(nav, index, series, user, sharedKey, listState, statusTop)
        }
    }
}

@Composable
private fun SeriesContent(
    nav: Nav,
    index: CatalogIndex,
    series: Series,
    user: UserData,
    sharedKey: String?,
    listState: LazyListState,
    statusTop: Dp,
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val markedText = { n: Int -> resources.getQuantityString(R.plurals.marked_watched, n, n) }
    val haptic = LocalHapticFeedback.current
    val background = MaterialTheme.colorScheme.background
    // The title and details sit on the page under the picture: the page's text colour (dark on Paper).
    val onPage = MaterialTheme.colorScheme.onBackground
    val lightPage = background.luminance() > 0.5f
    val tint = rememberImageColor(series.poster ?: series.backdrop ?: series.thumb, background, known = series.color)
    val resume = remember(series, user.lastWatched, user.watched) { user.resumePoint(series) }
    var seasonIdx by rememberSaveable(series.id) {
        mutableIntStateOf(resume?.let { r -> series.seasons.indexOf(r.ref.season).coerceAtLeast(0) } ?: 0)
    }
    val season = series.seasons.getOrNull(seasonIdx) ?: series.seasons.firstOrNull()
    // Programmes: newest episode first.
    var descending by rememberSaveable(series.id) { mutableStateOf(series.isShow) }
    var overviewExpanded by remember { mutableStateOf(false) }
    // Phones: which tab under the series (Episodes first). Wide screens show everything side by side.
    var page by rememberSaveable(series.id) { mutableIntStateOf(0) }
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    var tvHintFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    val inMyList = series.id in user.myList
    val scope = rememberCoroutineScope()
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // The picture and buttons first; the long part (episodes) once the page has finished sliding
    // in, so opening it is smooth. Saved, so that coming back finds the list where it was.
    var settled by rememberSaveable(series.id) { mutableStateOf(false) }
    // What stays at the top of the page over the episodes: the bar, the tabs and the seasons.
    val headerPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        if (wide) 0 else (statusTop + SERIES_BAR + (if (series.seasons.size > 1) 104.dp else 52.dp)).roundToPx()
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    if (!settled) LaunchedEffect(series.id) {
        lifecycle.currentStateFlow.first { it.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        settled = true
    }
    // Goes through every series: worked out off the main thread, and only when it is looked at.
    val similar = if (settled && (wide || page == 2)) {
        app.mosalsalat.ui.components.rememberCachedAsync(emptyList<Series>(), "s.similar", series.id, index) {
            Discover.similarTo(series, index.catalog.series, 15)
        }.value
    } else {
        emptyList()
    }
    val related = remember(series, index) { Discover.relatedTo(series, index) }
    val nextUnwatched = remember(series, user.watched) {
        series.allEpisodes.firstOrNull { it.episode.v !in user.watched }
    }

    val sentToTv = stringResource(R.string.play_on_tv_sent)
    fun watchOnTv(episodeIndex: Int, episode: Episode) {
        val open = {
            YouTubeLinks.open(context, episode.v, season?.playlistId, episodeIndex, user.startSecondsFor(episode.v))
        }
        val youtube = { if (container.settings.showTvHint) tvHintFor = open else open() }
        // Paired with the TV app: play it there (at the same second), with the phone as remote.
        if (container.syncClient.pairedTvName != null) {
            scope.launch {
                if (container.syncClient.playOnTv(series.id, episode.v, user.startSecondsFor(episode.v), episode.d)) {
                    android.widget.Toast.makeText(context, sentToTv, android.widget.Toast.LENGTH_SHORT).show()
                    nav.remote()
                } else {
                    youtube()
                }
            }
        } else {
            youtube()
        }
    }

    tvHintFor?.let { action ->
        TvHintDialog(
            onDismiss = { tvHintFor = null },
            onConfirm = { dontShow ->
                if (dontShow) container.settings.showTvHint = false
                tvHintFor = null
                action()
            },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            // The series' colour at the very top, gone before the picture ends (no edge under it).
            .drawBehind {
                val end = size.height * 0.22f
                drawRect(background)
                drawRect(Brush.verticalGradient(0f to tint.copy(alpha = 0.55f), 1f to background, endY = end), size = Size(size.width, end))
            },
    ) {
        val topItems: LazyListScope.() -> Unit = {
            item(key = "header") {
                // The picture is the page's opening: it runs up under the clock, and a poster that was
                // tapped grows into it. Series without a wide picture keep their poster beside the title.
                val wideArt = series.backdrop != null
                val ground = rememberGround(series)
                Box(Modifier.fillMaxWidth().then(if (wideArt) Modifier.sharedPoster(sharedKey) else Modifier)) {
                    // TMDB's backdrop or the first episode's HD thumbnail; else the clearest frame,
                    // softened so its low resolution doesn't show (Android 12+).
                    AsyncImage(
                        model = series.backdrop ?: series.art ?: series.thumb,
                        contentDescription = null,
                        placeholder = ground, error = ground,
                        contentScale = CropBars,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 11f)
                            .then(if (ground == null) Modifier.shimmer() else Modifier)
                            .then(if (wideArt) Modifier else Modifier.blur(3.dp)),
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            // The page's colour behind the clock (readable on any picture) and at the
                            // bottom, where the title sits.
                            .background(
                                Brush.verticalGradient(
                                    0f to background.copy(alpha = 0.6f), 0.22f to Color.Transparent, 0.45f to Color.Transparent,
                                    0.78f to background.copy(alpha = 0.8f), 1f to background,
                                ),
                            ),
                    )
                }
                Row(
                    Modifier.padding(horizontal = 16.dp).pullUp(if (wideArt) 64.dp else 56.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (!wideArt) {
                        PosterImage(series, Modifier.width(112.dp), showBadges = false, sharedKey = sharedKey)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        val size = if (wideArt) (if (series.title.length > 18) 30f else 38f) else (if (series.title.length > 18) 22f else 28f)
                        WrittenTitle(series.title, titleLettering(size, shadow = !lightPage), color = onPage)
                        series.titleEn?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = onPage.copy(alpha = 0.8f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(seriesMeta(series), style = MaterialTheme.typography.bodySmall, color = onPage.copy(alpha = 0.8f))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            series.rating?.takeIf { it > 0 }?.let {
                                Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text(localDecimal(it), style = MaterialTheme.typography.labelMedium)
                            }
                            AppBadge(statusLabel(series), if (series.isAiring) BadgeStyle.ONGOING else BadgeStyle.COMPLETE)
                            series.ramadan?.let { AppBadge("☾ " + stringResource(R.string.ramadan_badge, it), BadgeStyle.RAMADAN) }
                        }
                    }
                }
            }

            item(key = "actions") {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    resume?.let { r -> ContinueButton(r, Modifier.fillMaxWidth()) { nav.play(series.id, r.ref.episode.v) } }
                    // The other actions as one row of small labelled icons.
                    Row(Modifier.fillMaxWidth()) {
                        SeriesAction(
                            if (inMyList) Icons.Filled.Check else Icons.Filled.Add,
                            stringResource(if (inMyList) R.string.in_mylist else R.string.add_mylist),
                            highlighted = inMyList,
                            modifier = Modifier.weight(1f),
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val adding = !inMyList
                            container.userData.toggleMyList(series)
                            if (adding && Build.VERSION.SDK_INT >= 33 && !Notifications.canNotify(context) &&
                                !container.settings.askedNotificationPermission
                            ) {
                                container.settings.askedNotificationPermission = true
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        SeriesAction(Icons.Filled.Tv, stringResource(R.string.watch_on_tv), modifier = Modifier.weight(1f)) {
                            resume?.let { r -> watchOnTv(r.ref.indexInSeason, r.ref.episode) }
                        }
                        // Programmes and cartoons: random episodes one after another.
                        if ((series.isShow || series.kind == Series.KIND_CARTOON) && series.hasEpisodes && series.episodeCount > 2) {
                            SeriesAction(Icons.Filled.Shuffle, stringResource(R.string.shuffle_play), modifier = Modifier.weight(1f)) {
                                app.mosalsalat.data.PlayQueue.shuffle(series, user)?.let { (sid, vid) -> nav.play(sid, vid) }
                            }
                        }
                    }
                }
            }
            series.story?.let { text ->
                item(key = "overview") {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .animateContentSize()
                            .clickable { overviewExpanded = !overviewExpanded },
                    )
                }
            }
            // Its other parts and remakes, one tap away.
            if (related.isNotEmpty()) {
                item(key = "related") { RelatedSeries(related, onOpen = { nav.openSeries(it.id) }) }
            }
        }
        val detailItems: LazyListScope.() -> Unit = {
            item(key = "feedback") {
                SeriesFeedback(series, user, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), onToggleReminder = {
                    val adding = series.id !in user.reminders
                    container.userData.toggleReminder(series)
                    CatalogRefreshWorker.scheduleReminder(context, index, container.userData.data.value)
                    if (adding && Build.VERSION.SDK_INT >= 33 && !Notifications.canNotify(context)) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                })
            }
            // Which episodes aren't on YouTube (the episode list has a small mark that leads here).
            item(key = "completeness") {
                completenessLine(series)?.let {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (series.aka.isNotEmpty()) {
                item(key = "aka") {
                    Text(alsoKnownAs(series), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
            item(key = "chips") {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (series.isEnglish) {
                        SuggestionChip(onClick = { nav.browse(Filter(kind = series.kind, lang = Series.LANG_EN)) },
                            label = { Text(stringResource(R.string.lang_english)) })
                    }
                    audioLabel(series.audio)?.let { label ->
                        SuggestionChip(onClick = { nav.browse(Filter(kind = series.kind, audio = series.audio)) }, label = { Text(label) })
                    }
                    series.countries.forEach { c ->
                        SuggestionChip(onClick = { nav.browse(Filter(countries = setOf(c))) },
                            label = { Text("${flagOf(c)} ${countryLabel(c)}") })
                    }
                    series.genres.forEach { g ->
                        SuggestionChip(onClick = { nav.browse(Filter(genres = setOf(g))) }, label = { Text(genreLabel(g)) })
                    }
                    index.channels[series.channelId]?.title?.let {
                        SuggestionChip(onClick = { nav.browse(Filter(channelId = series.channelId)) }, label = { Text(it) })
                    }
                }
            }

            // Programmes with many episodes: where to start (the most watched ones).
            val best = series.best.mapNotNull { series.find(it) }
            if (best.isNotEmpty()) {
                item(key = "best") {
                    SectionLabel(stringResource(R.string.most_watched_episodes))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(best, key = { it.episode.v }, contentType = { "episode" }) { ref ->
                            Column(
                                Modifier.width(168.dp).clip(Corners.card)
                                    .clickable { nav.play(series.id, ref.episode.v) },
                            ) {
                                AsyncImage(
                                    model = YouTubeLinks.thumbnail(ref.episode.v),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Corners.card).shimmer(),
                                )
                                Text(ref.episode.title ?: stringResource(R.string.episode_n, ref.episode.n),
                                    style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp))
                            }
                        }
                    }
                }
            }
            if (series.cast.isNotEmpty()) {
                item(key = "cast") {
                    SectionLabel(stringResource(R.string.cast))
                    PeopleRow(series.cast, index.catalog.people) { nav.openPerson(it) }
                }
            }
            if (series.directors.isNotEmpty()) {
                item(key = "directors") {
                    SectionLabel(stringResource(R.string.directors))
                    PeopleRow(series.directors, index.catalog.people) { nav.openPerson(it) }
                }
            }
            item(key = "report") {
                var reporting by remember { mutableStateOf(false) }
                TextButton(onClick = { reporting = true }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Icon(Icons.Outlined.Flag, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.problem_title))
                }
                if (reporting) ProblemReportDialog(series, onDismiss = { reporting = false })
            }

        }
        // Down the list to the episode to go on with (its rows come right after the tools, in the order shown).
        val jumpTo = { cur: app.mosalsalat.core.EpisodeRef ->
            val tools = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "episode-tools" }?.index
            val order = cur.season.episodes.map { it.v }.let { if (descending) it.reversed() else it }
            val pos = order.indexOf(cur.episode.v)
            if (tools != null && pos >= 0) scope.launch { listState.animateScrollToItem(tools + 1 + pos, -headerPx) }
            Unit
        }
        val episodeItems: LazyListScope.() -> Unit = {
            item(key = "episode-tools") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                plural(R.plurals.episodes_count, season?.size ?: 0, season?.size ?: 0),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val missing = remember(series) { series.seasons.sumOf { missingCount(it.missing) } }
                            if (missing > 0 && !wide) {
                                Text(
                                    stringResource(R.string.episodes_missing_short, missing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clip(Corners.tag)
                                        .clickable(onClickLabel = stringResource(R.string.show_details)) { page = 1 }
                                        .padding(vertical = 4.dp),
                                )
                            }
                        }
                        // The seasons are in the bar that stays at the top (phones), or a menu (wide screens).
                        if (wide && series.seasons.size > 1) SeasonPicker(series, seasonIdx) { seasonIdx = it }
                        IconButton(onClick = { descending = !descending }) {
                            Icon(Icons.Filled.SwapVert, stringResource(R.string.episodes_order))
                        }
                    }
                    // The season as stars, one lit for each episode watched (not for programmes).
                    season?.takeIf { !series.isShow }?.let { s ->
                        val stars = remember(s, user.watched, user.progress) { starsOf(s, user) }
                        val cur = resume?.ref?.takeIf { it.season == s }
                        StarPanel(
                            stars, cur?.indexInSeason,
                            rememberImageColor(series.poster ?: series.thumb, MaterialTheme.colorScheme.primary, vivid = true, known = series.color),
                            Modifier.padding(vertical = 4.dp),
                            onClickLabel = cur?.let { stringResource(R.string.jump_to_episode, it.episode.n) },
                            onClick = cur?.let { { jumpTo(it) } },
                        )
                    }
                    nextUnwatched?.takeIf { it.episode.v != resume?.ref?.episode?.v }?.let { next ->
                        TextButton(onClick = { nav.play(series.id, next.episode.v) }) {
                            Icon(Icons.Filled.FastForward, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.next_unwatched, next.episode.n))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Jump down the list to where you are.
                        resume?.ref?.takeIf { it.season == season }?.let { cur ->
                            TextButton(onClick = { jumpTo(cur) }) {
                                Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.jump_to_episode, cur.episode.n))
                            }
                        }
                        season?.let { s ->
                            val allWatched = s.episodes.all { it.v in user.watched }
                            TextButton(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                container.userData.setSeasonWatched(series.id, s.episodes.map { it.v }, !allWatched)
                            }) {
                                Icon(if (allWatched) Icons.Filled.RadioButtonUnchecked else Icons.Filled.DoneAll, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(if (allWatched) R.string.season_mark_unwatched else R.string.season_mark_watched))
                            }
                        }
                    }
                }
            }

            if (season != null) {
                val eps = season.episodes.withIndex().toList().let { if (descending) it.reversed() else it }
                eps.forEach { (i, ep) ->
                    item(key = "ep-${ep.v}", contentType = "episode") {
                        val toggleWatched = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            container.userData.setWatched(series.id, ep.v, ep.v !in user.watched)
                        }
                        SwipeAction(
                            if (ep.v in user.watched) Icons.Filled.RadioButtonUnchecked else Icons.Filled.CheckCircle,
                            onSwiped = toggleWatched,
                        ) {
                        EpisodeRow(
                            episode = ep,
                            dated = series.isShow,
                            watched = ep.v in user.watched,
                            fraction = user.progress[ep.v]?.fraction ?: 0f,
                            isCurrent = resume?.ref?.episode?.v == ep.v,
                            onPlay = { nav.play(series.id, ep.v) },
                            onToggleWatched = toggleWatched,
                            onMarkUpTo = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val n = container.userData.markWatchedUpTo(series, ep.v)
                                android.widget.Toast.makeText(context, markedText(n), android.widget.Toast.LENGTH_SHORT).show()
                            },
                            onTv = { watchOnTv(i, ep) },
                        )
                        }
                    }
                }
            }

        }
        val similarItems: LazyListScope.() -> Unit = {
            if (wide) {
                if (similar.isNotEmpty()) item(key = "similar") {
                    SeriesRow(stringResource(R.string.row_similar), similar, "similar-${series.id}",
                        onOpen = { s, k -> nav.openSeries(s.id, k) })
                }
            } else {
                // Three across, as in Browse.
                val rows = similar.chunked(3)
                items(rows.size, key = { "similar-$it" }, contentType = { "similar-row" }) { r ->
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows[r].forEach { s ->
                            val key = "similar-${series.id}/${s.id}"
                            PosterCard(s, onClick = { nav.openSeries(s.id, key) }, width = null, sharedKey = key,
                                modifier = Modifier.weight(1f))
                        }
                        repeat(3 - rows[r].size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        // Tablets and unfolded phones: the series on one side, its episodes on the other.
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(0.45f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 32.dp + LocalBarSpace.current)) {
                    topItems()
                    if (settled) {
                        detailItems()
                        similarItems()
                    }
                }
                LazyColumn(Modifier.weight(0.55f).fillMaxHeight(), state = listState,
                    contentPadding = PaddingValues(top = statusTop + 60.dp, bottom = 32.dp + LocalBarSpace.current)) {   // below the add button
                    if (settled) episodeItems()
                }
            }
        } else {
            // Phones: the series, then Episodes / Details / More like this in a bar that stays at the
            // top (with the seasons under it). Once the Continue button has scrolled away, it
            // floats at the bottom, by the thumb.
            val barHeight = with(androidx.compose.ui.platform.LocalDensity.current) { (statusTop + SERIES_BAR).roundToPx() }
            val buttonHeight = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.roundToPx() }
            val continueGone by remember(listState) {
                derivedStateOf {
                    val i = listState.firstVisibleItemIndex   // 0: the picture, 1: the buttons
                    i > 1 || (i == 1 && listState.firstVisibleItemScrollOffset > buttonHeight)
                }
            }
            val tabs = listOf(R.string.series_tab_episodes, R.string.series_tab_details, R.string.series_tab_similar)
            LazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(bottom = 96.dp + LocalBarSpace.current)) {
                topItems()
                stickyHeader(key = "tabs", contentType = "tabs") {
                    // The list keeps it at the very top; drawn lower, it stops under the bar with the
                    // title (moved while drawing only: nothing is laid out again while scrolling).
                    // Above the rows also in the moment before the list pins it: they pass behind it then.
                    Column(
                        Modifier.zIndex(1f).fillMaxWidth()
                            .graphicsLayer {
                                val top = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "tabs" }?.offset ?: Int.MAX_VALUE
                                translationY = (barHeight - top).coerceAtLeast(0).coerceAtMost(barHeight).toFloat()
                            }
                            .drawBehind {
                                drawRect(background, topLeft = Offset(0f, 0f))
                                if (listState.layoutInfo.visibleItemsInfo.any { it.key == "tabs" && it.offset < barHeight }) {
                                    drawRect(background, topLeft = Offset(0f, -barHeight.toFloat()), size = Size(size.width, barHeight.toFloat()))
                                }
                            }
                            .padding(top = 6.dp),
                    ) {
                        SeriesTabs(tabs.map { stringResource(it) }, page) { page = it }
                        if (page == 0 && series.seasons.size > 1) {
                            // A plain scrolling row: a series has few seasons, so no lazy list is needed.
                            Row(
                                Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                series.seasons.forEachIndexed { i, s ->
                                    FilterChip(selected = i == seasonIdx, onClick = { seasonIdx = i },
                                        label = { Text(stringResource(R.string.season_n, s.n)) })
                                }
                            }
                        }
                    }
                }
                if (settled) when (page) {
                    0 -> episodeItems()
                    1 -> detailItems()
                    else -> similarItems()
                }
            }
            resume?.let { r ->
                val hidden = LocalBarHidden.current
                val barSpace = LocalBarSpace.current
                val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                AnimatedVisibility(
                    continueGone,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = barSpace)
                        // Follows the bottom bar down when it slides away (drawn only).
                        .graphicsLayer { translationY = hidden.value * (barSpace - navBar).coerceAtLeast(0.dp).toPx() }
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    ContinueButton(r, Modifier.fillMaxWidth(), floating = true) { nav.play(series.id, r.ref.episode.v) }
                }
            }
        }
    }
}

/** "Continue episode 12" / "Play episode 1". */
@Composable
private fun ContinueButton(resume: app.mosalsalat.data.ResumePoint, modifier: Modifier, floating: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = Corners.panel,
        elevation = if (floating) ButtonDefaults.buttonElevation(defaultElevation = 3.dp) else null,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = modifier,
    ) {
        Icon(Icons.Filled.PlayArrow, null)
        Spacer(Modifier.width(6.dp))
        Text(
            if (resume.isContinue) stringResource(R.string.continue_episode, resume.ref.episode.n)
            else stringResource(R.string.play_episode, resume.ref.episode.n),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Height of the bar at the top of the page (under the clock). */
private val SERIES_BAR = 64.dp

/** Raises this content by [by] into the item above it (the poster over the backdrop), taking that space back. */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val shift = by.roundToPx()
    layout(p.width, (p.height - shift).coerceAtLeast(0)) { p.place(0, -shift) }
}

/** One of the series' actions: an icon with its name under it. */
@Composable
private fun SeriesAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clip(Corners.panel).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (highlighted) colors.primary else colors.onSurface, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (highlighted) colors.primary else colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Episodes / Details / More like this: the chosen one underlined in the accent colour. */
@Composable
private fun SeriesTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Column(
                Modifier.weight(1f).clip(Corners.card)
                    .selectable(selected = on, onClick = { onSelect(i) }, role = Role.Tab)
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) colors.onSurface else colors.onSurfaceVariant)
                Box(
                    Modifier.padding(top = 6.dp).width(28.dp).height(3.dp)
                        .background(if (on) colors.primary else Color.Transparent, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
}

/** "١٢ مايو ٢٠٢٤" in the app language. */
@Composable
private fun airDate(epochSeconds: Long): String {
    val locale = currentLocale()
    return remember(epochSeconds, locale) {
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(java.util.Date(epochSeconds * 1000))
    }
}

@Composable
private fun SeasonPicker(series: Series, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(stringResource(R.string.season_n, series.seasons[selected].n))
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            series.seasons.forEachIndexed { i, s ->
                DropdownMenuItem(text = { Text(stringResource(R.string.season_n, s.n)) },
                    onClick = { onSelect(i); open = false })
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

@Composable
private fun Badge(text: String, highlight: Boolean) {
    Surface(
        shape = Corners.tag,
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    dated: Boolean,
    watched: Boolean,
    fraction: Float,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    onTv: () -> Unit,
    /** This episode and all before it are marked watched. */
    onMarkUpTo: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    // Long press: the actions used less often.
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(Corners.panel)
            .then(
                if (isCurrent) Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.5.dp, primary, Corners.panel)
                else Modifier,
            )
            .combinedClickable(onClick = onPlay, onLongClick = { menu = true }, onLongClickLabel = stringResource(R.string.more_actions))
            .padding(6.dp)
            .alpha(if (watched && !isCurrent) 0.6f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(152.dp)
                .aspectRatio(16f / 9f)
                .clip(Corners.card)
                // A still placeholder: the episodes show as soon as the page opens, and a shimmer
                // behind each one kept the whole page redrawing for its first seconds.
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = YouTubeLinks.thumbnail(episode.v),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (episode.d > 0) {
                AppBadge(stringResource(R.string.minutes, (episode.d + 30) / 60), BadgeStyle.NEUTRAL,
                    Modifier.align(Alignment.BottomEnd).padding(5.dp))
            }
            if (watched) {
                Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color(0x99000000), CircleShape))
            } else if (isCurrent || fraction == 0f) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(34.dp)
                        .background(if (isCurrent) primary.copy(alpha = 0.9f) else Color(0x66000000), CircleShape).padding(5.dp))
            }
            if (!watched && fraction > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction).height(4.dp).background(primary))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (isCurrent) {
                AppBadge(stringResource(R.string.ep_up_next), BadgeStyle.COUNT, Modifier.padding(bottom = 4.dp))
            }
            val date = if (dated && episode.p > 0) airDate(episode.p) else null
            Text(
                date ?: stringResource(R.string.episode_n, episode.n),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isCurrent) primary else MaterialTheme.colorScheme.onSurface,
            )
            if (date != null) {
                Text(stringResource(R.string.episode_n, episode.n), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            episode.title?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            episode.summary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!watched && fraction > 0f && episode.d > 0) {
                val left = ((1f - fraction) * episode.d / 60).toInt().coerceAtLeast(1)
                Text(stringResource(R.string.ep_minutes_left, left), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (menu) {
            DropdownMenu(expanded = true, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.watch_on_tv)) },
                    leadingIcon = { Icon(Icons.Filled.Tv, null) },
                    onClick = { menu = false; onTv() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.mark_watched_up_to)) },
                    leadingIcon = { Icon(Icons.Filled.DoneAll, null) },
                    onClick = { menu = false; onMarkUpTo() },
                )
            }
        }
        IconButton(onClick = onToggleWatched) {
            Icon(
                if (watched) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                stringResource(if (watched) R.string.mark_unwatched else R.string.mark_watched),
                tint = if (watched) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** "Episodes 12-15 aren't on YouTube", or "All 30 episodes are here" when the count is known. */
@Composable
internal fun completenessLine(series: Series): String? {
    val gaps = series.seasons.filter { !it.missing.isNullOrBlank() }
    // The list is stored with Latin digits: shown with the digits the rest of the line has.
    val zero = zeroDigit(currentLocale())
    fun digits(list: String) = if (zero == '0') list else withDigits(list, zero).replace(", ", "، ")
    val starts = startsLine(series)
    val line = when {
        gaps.size == 1 && series.seasons.size == 1 -> stringResource(R.string.missing_episodes, digits(gaps[0].missing!!))
        gaps.isNotEmpty() -> gaps.map { stringResource(R.string.missing_episodes_season, it.n, digits(it.missing!!)) }.joinToString("\n")
        series.seasons.size == 1 && series.seasons[0].total > 0 && !series.isOngoing &&
            series.seasons[0].size >= series.seasons[0].total -> stringResource(R.string.all_episodes_here, series.seasons[0].total)
        else -> null
    }
    return listOfNotNull(starts, line).joinToString("\n").ifEmpty { null }
}

/** What isn't there at the beginning: "Starts at episode 167", "The first seasons aren't on YouTube". */
@Composable
private fun startsLine(series: Series): String? {
    if (series.isShow) return null
    val lines = mutableListOf<String>()
    (series.seasons.minOfOrNull { it.n } ?: 1).let { if (it in 2..40) lines += stringResource(R.string.first_seasons_missing, it) }
    // (A season whose gap list already names the first episodes says it there.)
    series.seasons.filter { it.first > 1 && it.missing.isNullOrBlank() }.take(3).forEach {
        lines += if (series.seasons.size == 1) stringResource(R.string.starts_at_episode, it.first)
        else stringResource(R.string.season_starts_at_episode, it.n, it.first)
    }
    return lines.joinToString("\n").ifEmpty { null }
}

/** The other parts of a work and its remakes, by name and year. */
@Composable
internal fun RelatedSeries(related: List<Series>, onOpen: (Series) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(stringResource(R.string.row_related), style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(related.size, key = { related[it].id }) { i ->
                val s = related[i]
                SuggestionChip(onClick = { onOpen(s) }, label = { Text(listOfNotNull(s.title, s.year?.toString()).joinToString(" · ")) })
            }
        }
    }
}

/** "Also known as: …" */
@Composable
internal fun alsoKnownAs(series: Series): String = stringResource(R.string.also_known_as, series.aka.joinToString(" · "))
