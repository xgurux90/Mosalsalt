package app.mosalsalat.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Search
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.core.Episode
import app.mosalsalat.core.Series
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.components.LoadEpisodes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.RemoteStatus
import app.mosalsalat.data.TvRemote
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The phone as a remote for the TV app (over the home Wi-Fi, like sync). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val sync = container.syncClient
    val context = LocalContext.current
    val catalog by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<RemoteStatus?>(null) }
    var tick by remember { mutableStateOf(0) }
    // What the TV is playing, every 1.5 seconds while this screen is open.
    LaunchedEffect(tick) {
        while (true) {
            val s = sync.status()
            status = s
            delay(1_500)
        }
    }
    fun send(cmd: String) = scope.launch { sync.remote(cmd); tick++ }
    val noAnswer = stringResource(R.string.remote_no_answer)
    val searchSent = stringResource(R.string.remote_search_sent)
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    // The series on the TV, for its list of episodes (older TV apps don't say which it is).
    val playingId = status?.series.orEmpty()
    LoadEpisodes(remember(playingId) { listOfNotNull(playingId.takeIf { it.isNotEmpty() }) })
    val series = catalog.index?.byId?.get(playingId)?.takeIf { it.hasEpisodes }
    var picking by remember { mutableStateOf(false) }
    if (picking && series != null) {
        EpisodePicker(series, status?.video.orEmpty(), onDismiss = { picking = false }) { episode ->
            picking = false
            scope.launch {
                if (!sync.playOnTv(series.id, episode.v, user.startSecondsFor(episode.v), episode.d)) say(noAnswer)
                tick++
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.remote_title, sync.pairedTvName ?: "TV")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            val s = status
            if (s == null) {
                Text(stringResource(R.string.remote_nothing),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(s.episode, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.duration > 0 && s.video.isNotEmpty()) {
                    SeekBar(s, onSeek = { send(TvRemote.seekTo(it)) })
                } else if (s.duration > 0) {
                    LinearProgressIndicator(progress = { (s.second.toFloat() / s.duration).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                    Text("${clock(s.second)} / ${clock(s.duration)}", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { send(TvRemote.PREVIOUS) }) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous_episode)) }
                FilledTonalIconButton(onClick = { send(TvRemote.BACK) }) { Icon(Icons.Filled.Replay10, stringResource(R.string.remote_back10)) }
                FilledIconButton(onClick = { send(TvRemote.TOGGLE) }, modifier = Modifier.size(72.dp)) {
                    Icon(if (s?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(R.string.remote_play_pause), Modifier.size(40.dp))
                }
                FilledTonalIconButton(onClick = { send(TvRemote.FORWARD) }) { Icon(Icons.Filled.Forward10, stringResource(R.string.remote_fwd10)) }
                FilledTonalIconButton(onClick = { send(TvRemote.NEXT) }) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next_episode)) }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (series != null) {
                    FilledTonalButton(onClick = { picking = true }) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null)
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.remote_episodes))
                    }
                }
                FilledTonalButton(onClick = { send(TvRemote.SUBTITLES) }) {
                    Icon(Icons.Filled.ClosedCaption, null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.settings_subtitles) + ": " + stringResource(
                        when (s?.subtitles) { "ar" -> R.string.lang_ar; "en" -> R.string.lang_en; else -> R.string.subs_off },
                    ))
                }
                FilledTonalButton(onClick = { send(TvRemote.STOP) }) {
                    Icon(Icons.Filled.Stop, null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.remote_stop))
                }
            }
            // Typing with the phone's keyboard is much quicker than with the TV's.
            SearchOnTv { text, done ->
                scope.launch {
                    val shown = sync.search(text)
                    say(if (shown) searchSent else noAnswer)
                    if (shown) done()
                }
            }
        }
    }
}

/** Where the TV is in the episode; drag to go elsewhere. */
@Suppress("DEPRECATION")   // the simple Slider: its replacement keeps the place in a state of its own
@Composable
private fun SeekBar(s: RemoteStatus, onSeek: (Int) -> Unit) {
    // While dragging, and until the TV has answered with its new place, the bar stays where it was put.
    var dragged by remember(s.video) { mutableStateOf<Float?>(null) }
    var released by remember(s.video) { mutableStateOf(false) }
    LaunchedEffect(released) {
        if (released) {
            delay(2_500)
            dragged = null
            released = false
        }
    }
    val second = dragged?.toInt() ?: s.second
    val name = stringResource(R.string.remote_position)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Slider(
            value = second.toFloat().coerceIn(0f, s.duration.toFloat()),
            onValueChange = { dragged = it; released = false },
            onValueChangeFinished = { dragged?.let { onSeek(it.toInt()) }; released = true },
            valueRange = 0f..s.duration.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = name
                stateDescription = clock(second)
            },
        )
        Text("${clock(second)} / ${clock(s.duration)}", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SearchOnTv(onSearch: (text: String, done: () -> Unit) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    fun go() {
        if (text.isBlank()) return
        keyboard?.hide()
        onSearch(text) { text = "" }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(TvRemote.MAX_SEARCH) },
        placeholder = { Text(stringResource(R.string.remote_search_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            IconButton(onClick = ::go, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.remote_search_send))
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { go() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The episodes of what is on the TV, starting at the one playing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodePicker(series: Series, playing: String, onDismiss: () -> Unit, onPick: (Episode) -> Unit) {
    var season by remember {
        mutableStateOf(series.find(playing)?.season ?: series.seasons.first())
    }
    // Programmes: newest first, as on their page.
    val episodes = remember(season) { if (series.isShow) season.episodes.reversed() else season.episodes }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (series.seasons.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                series.seasons.forEach { s ->
                    FilterChip(selected = s == season, onClick = { season = s }, label = { Text(stringResource(R.string.season_n, s.n)) })
                }
            }
        }
        val at = episodes.indexOfFirst { it.v == playing }.coerceAtLeast(0)
        LazyColumn(state = remember(season) { LazyListState((at - 2).coerceAtLeast(0)) }, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(episodes, key = { it.v }) { ep ->
                val current = ep.v == playing
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(ep) }.padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val name = stringResource(R.string.episode_n, ep.n)
                    Text(
                        listOfNotNull(name, ep.title).joinToString(" • "),
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (current) FontWeight.Bold else null,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (current) Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private fun clock(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
