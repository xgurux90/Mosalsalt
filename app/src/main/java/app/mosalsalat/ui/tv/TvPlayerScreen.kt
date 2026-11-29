package app.mosalsalat.ui.tv

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.util.YouTubeLinks
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.YouTubePlayerTracker
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.loadOrCueVideo
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val SEEK_STEP = 10
private const val AUTOPLAY_SECONDS = 10

@Composable
fun TvPlayerScreen(nav: TvNav, seriesId: String, videoId: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val series = state.index?.byId?.get(seriesId)
    if (series == null || series.allEpisodes.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        TvPlayer(nav, series, videoId)
    }
}

@Composable
private fun TvPlayer(nav: TvNav, series: Series, initialVideoId: String) {
    val context = LocalContext.current
    val container = LocalContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val user by container.userData.data.collectAsStateWithLifecycle()

    var currentVid by remember { mutableStateOf(initialVideoId) }
    val ref = series.find(currentVid) ?: series.allEpisodes.first()
    val all = series.allEpisodes
    val pos = all.indexOfFirst { it.episode.v == ref.episode.v }
    val next = all.getOrNull(pos + 1)
    val prev = all.getOrNull(pos - 1)

    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<PlayerConstants.PlayerError?>(null) }
    var second by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var overlay by remember { mutableStateOf(true) }
    var lastInput by remember { mutableStateOf(System.currentTimeMillis()) }
    val tracker = remember { YouTubePlayerTracker() }
    val rootFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }

    val currentRef by rememberUpdatedState(ref)
    val currentNext by rememberUpdatedState(next)
    val onEnded by rememberUpdatedState {
        container.userData.markFinished(series.id, currentRef.episode.v)
        if (container.settings.autoplayNext && currentNext != null) countdown = AUTOPLAY_SECONDS
        overlay = true
    }
    val saveProgress by rememberUpdatedState { sec: Float ->
        val vid = tracker.videoId ?: currentRef.episode.v
        val dur = tracker.videoDuration.toInt().takeIf { it > 0 } ?: currentRef.episode.d
        if (series.find(vid) != null && sec > 1f) container.userData.saveProgress(series.id, vid, sec.toInt(), dur)
    }
    val setSecond: (Int) -> Unit = { if (it != second) second = it }
    val setDuration: (Int) -> Unit = { duration = it }
    val setPlaying: (Boolean) -> Unit = { playing = it }

    val playerView = remember {
        YouTubePlayerView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            enableAutomaticInitialization = false
            keepScreenOn = true
            // The remote drives our own controls, never the web page inside the player.
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            addYouTubePlayerListener(tracker)
            initialize(object : AbstractYouTubePlayerListener() {
                private var lastSaved = 0f
                override fun onReady(youTubePlayer: YouTubePlayer) {
                    player = youTubePlayer
                }

                override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                    when (state) {
                        PlayerConstants.PlayerState.PLAYING -> { error = null; countdown = null; setPlaying(true) }
                        PlayerConstants.PlayerState.PAUSED -> { setPlaying(false); saveProgress(tracker.currentSecond) }
                        PlayerConstants.PlayerState.ENDED -> { setPlaying(false); onEnded() }
                        else -> Unit
                    }
                }

                override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                    setSecond(second.toInt())
                    if (abs(second - lastSaved) >= 5f) {
                        lastSaved = second
                        saveProgress(second)
                    }
                }

                override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) = setDuration(duration.toInt())

                override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                    error = e
                    overlay = true
                }
            }, true, IFramePlayerOptions.Builder(context).controls(0).rel(0).ivLoadPolicy(3).build())
        }
    }
    DisposableEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.addObserver(playerView)
        onDispose {
            saveProgress(tracker.currentSecond)
            lifecycleOwner.lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    LaunchedEffect(player, currentVid) {
        val p = player ?: return@LaunchedEffect
        error = null
        countdown = null
        second = 0
        duration = ref.episode.d
        if (ref.episode.embeddable) {
            p.loadOrCueVideo(lifecycleOwner.lifecycle, ref.episode.v, user.startSecondsFor(ref.episode.v).toFloat())
        } else {
            p.pause()
            overlay = true
        }
    }

    LaunchedEffect(countdown) {
        val c = countdown ?: return@LaunchedEffect
        if (c > 0) {
            delay(1000)
            countdown = c - 1
        } else {
            countdown = null
            next?.let { currentVid = it.episode.v }
        }
    }

    // Hide the controls a few seconds after the last key press while playing.
    LaunchedEffect(overlay, lastInput, playing) {
        if (overlay && playing && countdown == null) {
            delay(5000)
            overlay = false
        }
    }
    LaunchedEffect(overlay) {
        runCatching { if (overlay) controlsFocus.requestFocus() else rootFocus.requestFocus() }
    }

    val blocked = !ref.episode.embeddable ||
        error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ||
        error == PlayerConstants.PlayerError.VIDEO_NOT_FOUND ||
        error == PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER

    fun openInYouTube() {
        player?.pause()
        val start = maxOf(user.startSecondsFor(ref.episode.v), if (tracker.videoId == ref.episode.v) second else 0)
        YouTubeLinks.open(context, ref.episode.v, ref.season.playlistId, ref.indexInSeason, start)
    }
    fun togglePlay() {
        val p = player ?: return
        if (playing) p.pause() else p.play()
    }
    fun seek(delta: Int) {
        val target = (second + delta).coerceIn(0, if (duration > 0) duration - 1 else Int.MAX_VALUE)
        second = target
        player?.seekTo(target.toFloat())
    }

    BackHandler(enabled = overlay && playing) { overlay = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                lastInput = System.currentTimeMillis()
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Media keys work everywhere.
                when (e.key) {
                    Key.MediaPlayPause -> { togglePlay(); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaPlay -> { player?.play(); return@onPreviewKeyEvent true }
                    Key.MediaPause -> { player?.pause(); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaFastForward -> { seek(SEEK_STEP * 3); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { seek(-SEEK_STEP * 3); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaNext -> { next?.let { currentVid = it.episode.v }; return@onPreviewKeyEvent true }
                    Key.MediaPrevious -> { prev?.let { currentVid = it.episode.v }; return@onPreviewKeyEvent true }
                }
                if (overlay) return@onPreviewKeyEvent false
                // Controls hidden: the D-pad drives playback directly.
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); overlay = true; true }
                    Key.DirectionLeft -> { seek(-SEEK_STEP); true }
                    Key.DirectionRight -> { seek(SEEK_STEP); true }
                    Key.DirectionUp, Key.DirectionDown, Key.Menu -> { overlay = true; true }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        AndroidView(
            factory = {
                (playerView.parent as? ViewGroup)?.removeView(playerView)
                playerView
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (blocked) {
            Column(
                Modifier.fillMaxSize().background(Color(0xE6000000)).padding(64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(stringResource(if (!ref.episode.embeddable) R.string.not_embeddable else R.string.player_error),
                    style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
        }

        AnimatedVisibility(overlay || blocked, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent, Color.Transparent, Color(0xE6000000))),
                ))
                Column(Modifier.align(Alignment.TopStart).padding(horizontal = 56.dp, vertical = 36.dp)) {
                    Text(series.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(episodeLabel(series, ref.season.n, ref.episode.n), style = MaterialTheme.typography.titleMedium,
                        color = Color(0xCCFFFFFF))
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 28.dp)) {
                    if (duration > 0) {
                        Row(Modifier.padding(horizontal = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(clock(second), color = Color.White, style = MaterialTheme.typography.labelLarge)
                            LinearProgressIndicator(
                                progress = { (second.toFloat() / duration).coerceIn(0f, 1f) },
                                modifier = Modifier.weight(1f).padding(horizontal = 14.dp).height(5.dp),
                                trackColor = Color(0x55FFFFFF),
                            )
                            Text(clock(duration), color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Row(
                        Modifier.padding(horizontal = 56.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (blocked) {
                            TvButton(stringResource(R.string.open_youtube), Icons.Filled.OpenInNew, onClick = ::openInYouTube,
                                primary = true, modifier = Modifier.focusRequester(controlsFocus))
                        } else {
                            TvButton(
                                stringResource(if (playing) R.string.tv_pause else R.string.tv_play),
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                onClick = ::togglePlay, primary = true, modifier = Modifier.focusRequester(controlsFocus),
                            )
                        }
                        if (prev != null) {
                            TvButton(stringResource(R.string.previous_episode), Icons.Filled.SkipPrevious,
                                onClick = { currentVid = prev.episode.v })
                        }
                        if (next != null) {
                            TvButton(stringResource(R.string.next_episode), Icons.Filled.SkipNext,
                                onClick = { currentVid = next.episode.v })
                        }
                        if (!blocked) {
                            TvButton(stringResource(R.string.open_youtube), Icons.Filled.OpenInNew, onClick = ::openInYouTube)
                        }
                        Spacer(Modifier.weight(1f))
                        countdown?.let { c ->
                            next?.let { n ->
                                Text(stringResource(R.string.up_next_in, n.episode.n, c), color = Color.White,
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    // Episodes of this season.
                    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = ref.indexInSeason.coerceAtLeast(0))
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(ref.season.episodes, key = { it.v }) { ep ->
                            val watched = ep.v in user.watched
                            TvWideCard(
                                image = YouTubeLinks.thumbnail(ep.v),
                                title = stringResource(R.string.episode_n, ep.n),
                                subtitle = null,
                                progress = if (watched) 0f else user.progress[ep.v]?.fraction ?: 0f,
                                onClick = { currentVid = ep.v },
                                width = 200.dp,
                                badge = when {
                                    ep.v == ref.episode.v -> Icons.Filled.PlayArrow
                                    watched -> Icons.Filled.CheckCircle
                                    else -> null
                                },
                            )
                        }
                    }
                }
                if (!playing && !blocked && player != null && duration == 0) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(56.dp))
                }
            }
        }
        if (!overlay && !blocked && !playing && player != null && second > 0) {
            Icon(Icons.Filled.Pause, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(96.dp)
                    .background(Color(0x66000000), RoundedCornerShape(48.dp)).padding(16.dp))
        }
    }
}

private fun clock(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
