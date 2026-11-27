@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.detail

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Episode
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.data.Notifications
import app.mosalsalat.data.UserData
import app.mosalsalat.data.resumePoint
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.player.TvHintDialog
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.ui.statusLabel
import app.mosalsalat.util.YouTubeLinks
import coil.compose.AsyncImage

@Composable
fun SeriesScreen(nav: Nav, seriesId: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val series = state.index?.byId?.get(seriesId)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = nav::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        if (series == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LaunchedEffect(series.id, series.episodeCount) { container.userData.markSeen(series) }
            SeriesContent(nav, series, user, state.index?.channels?.get(series.channelId)?.title)
        }
    }
}

@Composable
private fun SeriesContent(nav: Nav, series: Series, user: UserData, channelTitle: String?) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val resume = remember(series, user.lastWatched, user.watched) { user.resumePoint(series) }
    var seasonIdx by rememberSaveable(series.id) {
        mutableIntStateOf(resume?.let { r -> series.seasons.indexOf(r.ref.season).coerceAtLeast(0) } ?: 0)
    }
    val season = series.seasons.getOrNull(seasonIdx) ?: series.seasons.firstOrNull()
    var overviewExpanded by remember { mutableStateOf(false) }
    var tvHintFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    val inMyList = series.id in user.myList
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun watchOnTv(episodeIndex: Int, episode: Episode) {
        val open = {
            YouTubeLinks.open(context, episode.v, season?.playlistId, episodeIndex, user.startSecondsFor(episode.v))
        }
        if (container.settings.showTvHint) tvHintFor = open else open()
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "header") {
            Box(Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = series.backdrop ?: series.thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Brush.verticalGradient(listOf(Color(0x33000000), MaterialTheme.colorScheme.background))),
                )
            }
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .offset(y = (-48).dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                PosterImage(series, Modifier.width(104.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(series.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    series.titleEn?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(seriesMeta(series), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)) {
                        series.rating?.takeIf { it > 0 }?.let {
                            Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(String.format("%.1f", it), style = MaterialTheme.typography.labelMedium)
                        }
                        Badge(statusLabel(series.status), series.isOngoing)
                        series.ramadan?.let { Badge(stringResource(R.string.ramadan_badge, it), false) }
                    }
                }
            }
        }

        item(key = "actions") {
            Column(Modifier.padding(horizontal = 16.dp).offset(y = (-32).dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                resume?.let { r ->
                    Button(
                        onClick = { nav.play(series.id, r.ref.episode.v) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (r.isContinue) stringResource(R.string.continue_episode, r.ref.episode.n)
                            else stringResource(R.string.play_episode, r.ref.episode.n),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val adding = !inMyList
                            container.userData.toggleMyList(series)
                            if (adding && Build.VERSION.SDK_INT >= 33 && !Notifications.canNotify(context) &&
                                !container.settings.askedNotificationPermission
                            ) {
                                container.settings.askedNotificationPermission = true
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(if (inMyList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (inMyList) R.string.in_mylist else R.string.add_mylist), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            resume?.let { r -> watchOnTv(r.ref.indexInSeason, r.ref.episode) }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Tv, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.watch_on_tv), maxLines = 1)
                    }
                }
            }
        }

        series.overview?.takeIf { it.isNotBlank() }?.let { text ->
            item(key = "overview") {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (overviewExpanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .offset(y = (-20).dp)
                        .animateContentSize()
                        .clickable { overviewExpanded = !overviewExpanded },
                )
            }
        }

        item(key = "chips") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    series.countries.forEach { c ->
                        SuggestionChip(onClick = { nav.browse(Filter(countries = setOf(c))) }, label = { Text(countryLabel(c)) })
                    }
                    series.genres.forEach { g ->
                        SuggestionChip(onClick = { nav.browse(Filter(genres = setOf(g))) }, label = { Text(genreLabel(g)) })
                    }
                    channelTitle?.let {
                        SuggestionChip(onClick = { nav.browse(Filter(channelId = series.channelId)) }, label = { Text(it) })
                    }
                }
                if (series.cast.isNotEmpty()) {
                    Label(stringResource(R.string.cast))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        series.cast.forEach { p ->
                            AssistChip(onClick = { nav.browse(Filter(person = p)) }, label = { Text(p) })
                        }
                    }
                }
                if (series.directors.isNotEmpty()) {
                    Label(stringResource(R.string.directors))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        series.directors.forEach { p ->
                            AssistChip(onClick = { nav.browse(Filter(person = p)) }, label = { Text(p) })
                        }
                    }
                }
            }
        }

        if (series.seasons.size > 1) {
            item(key = "seasons") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(series.seasons) { i, s ->
                        FilterChip(
                            selected = i == seasonIdx,
                            onClick = { seasonIdx = i },
                            label = { Text(stringResource(R.string.season_n, s.n)) },
                        )
                    }
                }
            }
        }

        if (season != null) {
            item(key = "episodes-header") {
                Label(
                    stringResource(R.string.episodes_count, season.episodes.size),
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            itemsIndexed(season.episodes, key = { _, e -> e.v }) { i, ep ->
                EpisodeRow(
                    episode = ep,
                    watched = ep.v in user.watched,
                    fraction = user.progress[ep.v]?.fraction ?: 0f,
                    isCurrent = resume?.ref?.episode?.v == ep.v,
                    onPlay = { nav.play(series.id, ep.v) },
                    onToggleWatched = { container.userData.setWatched(series.id, ep.v, ep.v !in user.watched) },
                    onTv = { watchOnTv(i, ep) },
                )
            }
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier.padding(top = 8.dp)) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
private fun Badge(text: String, highlight: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    watched: Boolean,
    fraction: Float,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    onTv: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .background(if (isCurrent) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(128.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = YouTubeLinks.thumbnail(episode.v),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (fraction > 0f && !watched) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                    trackColor = Color(0x66FFFFFF),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.episode_n, episode.n),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (watched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (episode.d > 0) {
                Text(
                    stringResource(R.string.minutes, (episode.d + 30) / 60),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onTv) {
            Icon(Icons.Filled.Tv, stringResource(R.string.watch_on_tv), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
