package app.mosalsalat.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.util.YouTubeLinks
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.YouTubePlayerTracker
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.loadOrCueVideo
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val AUTOPLAY_SECONDS = 10

@Composable
fun PlayerScreen(nav: Nav, seriesId: String, videoId: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val series = state.index?.byId?.get(seriesId)
    if (series == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        PlayerContent(nav, series, videoId)
    }
}

@Composable
private fun PlayerContent(nav: Nav, series: Series, initialVideoId: String) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val container = LocalContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val user by container.userData.data.collectAsStateWithLifecycle()

    var currentVid by rememberSaveable { mutableStateOf(initialVideoId) }
    val ref: EpisodeRef = series.find(currentVid) ?: series.allEpisodes.first()
    val all = series.allEpisodes
    val pos = all.indexOfFirst { it.episode.v == ref.episode.v }
    val next = all.getOrNull(pos + 1)
    val prev = all.getOrNull(pos - 1)

    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var exitFullscreen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var error by remember { mutableStateOf<PlayerConstants.PlayerError?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var tvHint by remember { mutableStateOf(false) }
    val tracker = remember { YouTubePlayerTracker() }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Always-current values for the long-lived player listener.
    val currentRef by rememberUpdatedState(ref)
    val currentNext by rememberUpdatedState(next)
    val onEnded by rememberUpdatedState {
        container.userData.markFinished(series.id, currentRef.episode.v)
        if (container.settings.autoplayNext && currentNext != null) countdown = AUTOPLAY_SECONDS
    }
    val saveProgress by rememberUpdatedState { second: Float ->
        val vid = tracker.videoId ?: currentRef.episode.v
        val duration = tracker.videoDuration.toInt().takeIf { it > 0 } ?: currentRef.episode.d
        if (series.find(vid) != null && second > 1f) {
            container.userData.saveProgress(series.id, vid, second.toInt(), duration)
        }
    }

    val playerView = remember {
        YouTubePlayerView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            enableAutomaticInitialization = false
            keepScreenOn = true
            addFullscreenListener(object : FullscreenListener {
                override fun onEnterFullscreen(view: View, exit: () -> Unit) {
                    fullscreenView = view
                    exitFullscreen = exit
                }

                override fun onExitFullscreen() {
                    fullscreenView = null
                    exitFullscreen = null
                }
            })
            addYouTubePlayerListener(tracker)
            val listener = object : AbstractYouTubePlayerListener() {
                private var lastSaved = 0f
                override fun onReady(youTubePlayer: YouTubePlayer) {
                    player = youTubePlayer
                }

                override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                    when (state) {
                        PlayerConstants.PlayerState.PLAYING -> { error = null; countdown = null }
                        PlayerConstants.PlayerState.PAUSED -> saveProgress(tracker.currentSecond)
                        PlayerConstants.PlayerState.ENDED -> onEnded()
                        else -> Unit
                    }
                }

                override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                    if (abs(second - lastSaved) >= 5f) {
                        lastSaved = second
                        saveProgress(second)
                    }
                }

                override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                    error = e
                }
            }
            initialize(
                listener,
                true,
                IFramePlayerOptions.Builder(context).controls(1).fullscreen(1).rel(0).build(),
            )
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

    // Load the current episode whenever it changes.
    LaunchedEffect(player, currentVid) {
        val p = player ?: return@LaunchedEffect
        error = null
        countdown = null
        if (ref.episode.embeddable) {
            p.loadOrCueVideo(lifecycleOwner.lifecycle, ref.episode.v, user.startSecondsFor(ref.episode.v).toFloat())
        } else {
            p.pause()
        }
    }

    // Autoplay countdown.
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

    // Immersive mode in landscape / fullscreen.
    val immersive = landscape || fullscreenView != null
    DisposableEffect(immersive) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (immersive) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    DisposableEffect(fullscreenView != null) {
        if (fullscreenView != null) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    BackHandler(enabled = fullscreenView != null) { exitFullscreen?.invoke() }

    fun openOnTv() {
        player?.pause()
        val s = user.startSecondsFor(ref.episode.v).coerceAtLeast(tracker.currentSecond.toInt().takeIf {
            tracker.videoId == ref.episode.v
        } ?: 0)
        YouTubeLinks.open(context, ref.episode.v, ref.season.playlistId, ref.indexInSeason, s)
    }

    if (tvHint) {
        TvHintDialog(onDismiss = { tvHint = false }, onConfirm = { dontShow ->
            if (dontShow) container.settings.showTvHint = false
            tvHint = false
            openOnTv()
        })
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            if (!landscape) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = nav::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(series.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(episodeLabel(series, ref.season.n, ref.episode.n), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(
                if (landscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            ) {
                AndroidView(
                    factory = {
                        (playerView.parent as? ViewGroup)?.removeView(playerView)
                        playerView
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                val blocked = !ref.episode.embeddable ||
                    error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ||
                    error == PlayerConstants.PlayerError.VIDEO_NOT_FOUND ||
                    error == PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER
                if (blocked) {
                    BlockedOverlay(
                        message = stringResource(if (!ref.episode.embeddable) R.string.not_embeddable else R.string.player_error),
                        onOpen = { openOnTv() },
                    )
                }
            }
            if (!landscape) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { prev?.let { currentVid = it.episode.v } }, enabled = prev != null,
                            modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.SkipPrevious, null)
                            Text(stringResource(R.string.previous_episode), maxLines = 1)
                        }
                        OutlinedButton(onClick = { next?.let { currentVid = it.episode.v } }, enabled = next != null,
                            modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.next_episode), maxLines = 1)
                            Icon(Icons.Filled.SkipNext, null)
                        }
                        FilledTonalButton(
                            onClick = { if (container.settings.showTvHint) tvHint = true else openOnTv() },
                            modifier = Modifier.weight(1.2f),
                        ) {
                            Icon(Icons.Filled.Tv, null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.watch_on_tv), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (next == null && ref.episode.v in user.watched) {
                        Text(stringResource(R.string.series_finished), modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.primary)
                    }
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = ref.indexInSeason.coerceAtLeast(0))
                    LaunchedEffect(currentVid) { listState.animateScrollToItem(ref.indexInSeason.coerceAtLeast(0)) }
                    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                        itemsIndexed(ref.season.episodes, key = { _, e -> e.v }) { _, ep ->
                            val isCurrent = ep.v == ref.episode.v
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { currentVid = ep.v }
                                    .background(if (isCurrent) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (isCurrent) Icons.Filled.PlayArrow
                                    else if (ep.v in user.watched) Icons.Filled.CheckCircle else Icons.Filled.PlayArrow,
                                    null,
                                    tint = when {
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        ep.v in user.watched -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.outline
                                    },
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.episode_n, ep.n),
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal)
                                    val f = user.progress[ep.v]?.fraction ?: 0f
                                    if (f > 0f && ep.v !in user.watched) {
                                        LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp))
                                    }
                                }
                                if (ep.d > 0) {
                                    Text(stringResource(R.string.minutes, (ep.d + 30) / 60),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        // The YouTube player's own fullscreen view.
        fullscreenView?.let { v ->
            key(v) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            (v.parent as? ViewGroup)?.removeView(v)
                            addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        countdown?.let { c ->
            next?.let { n ->
                UpNext(
                    episodeNumber = n.episode.n,
                    seconds = c,
                    onPlayNow = { countdown = null; currentVid = n.episode.v },
                    onCancel = { countdown = null },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun BlockedOverlay(message: String, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xE6000000)).padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onOpen) { Text(stringResource(R.string.open_youtube)) }
    }
}

@Composable
private fun UpNext(episodeNumber: Int, seconds: Int, onPlayNow: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.up_next_in, episodeNumber, seconds), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                Button(onClick = onPlayNow) { Text(stringResource(R.string.play_now)) }
            }
        }
    }
}

@Composable
fun TvHintDialog(onDismiss: () -> Unit, onConfirm: (dontShowAgain: Boolean) -> Unit) {
    var dontShow by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Tv, null) },
        title = { Text(stringResource(R.string.tv_hint_title)) },
        text = {
            Column {
                Text(stringResource(R.string.tv_hint_body))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { dontShow = !dontShow }) {
                    Checkbox(checked = dontShow, onCheckedChange = { dontShow = it })
                    Text(stringResource(R.string.dont_show_again))
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(dontShow) }) { Text(stringResource(R.string.open_youtube)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
