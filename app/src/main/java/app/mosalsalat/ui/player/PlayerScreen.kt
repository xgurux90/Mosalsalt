package app.mosalsalat.ui.player

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ModalBottomSheet
import app.mosalsalat.ui.components.FilterChip
import app.mosalsalat.ui.components.Curtain
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.data.isLookBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.foundation.layout.widthIn

import app.mosalsalat.core.Skip

import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import app.mosalsalat.ui.plural
import androidx.compose.runtime.derivedStateOf
import app.mosalsalat.ui.components.LoadEpisodes
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import app.mosalsalat.data.KidsMeter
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import app.mosalsalat.LocalPipMode
import app.mosalsalat.MainActivity
import app.mosalsalat.R
import app.mosalsalat.core.EpisodeRef
import app.mosalsalat.core.Series
import app.mosalsalat.data.PlayQueue
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.util.YouTubeLinks
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.loadOrCueVideo
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val AUTOPLAY_SECONDS = 10

/** [startAt]: the second to start at (a saved scene) instead of where the viewer left off. */
@Composable
fun PlayerScreen(nav: Nav, seriesId: String, videoId: String, startAt: Int? = null) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val series = state.index?.byId?.get(seriesId)
    val host = LocalPhonePlayerHost.current
    LoadEpisodes(listOf(seriesId))
    if (series == null || host == null || !series.hasEpisodes || series.allEpisodes.isEmpty()) {
        app.mosalsalat.ui.components.WaitingOrUnavailable(missing = state.index != null && series == null, onBack = nav::back)
    } else {
        PlayerContent(nav, series, videoId, host, startAt)
    }
}

@Composable
private fun PlayerContent(nav: Nav, series: Series, initialVideoId: String, host: PhonePlayerHost, startAt: Int?) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val container = LocalContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val user by container.userData.data.collectAsStateWithLifecycle()

    // Leaving the player: hand where you stopped to the paired TV right away, so it can offer
    // "continue from the phone" (otherwise this happens only when the app is closed).
    DisposableEffect(Unit) {
        onDispose {
            if (container.syncClient.pairedTvName != null) {
                container.scope.launch { delay(1_500); runCatching { container.syncClient.sync() } }
            }
        }
    }

    var currentVid by rememberSaveable { mutableStateOf(initialVideoId) }
    val ref: EpisodeRef = series.find(currentVid) ?: series.allEpisodes.first()
    val all = series.allEpisodes
    val pos = series.indexOf(ref.episode.v)
    // A play queue (shuffle, today's episodes) decides what comes next while this episode is in it.
    val inQueue = PlayQueue.contains(series.id, ref.episode.v)
    val queued = if (inQueue) PlayQueue.nextAfter(series.id, ref.episode.v) else null
    val next = if (inQueue) queued?.takeIf { it.first == series.id }?.let { series.find(it.second) } else all.getOrNull(pos + 1)
    val nextElsewhere = queued?.takeIf { it.first != series.id }
    val nextElsewhereTitle = nextElsewhere?.let { container.catalog.state.value.index?.byId?.get(it.first)?.title }
    val prev = all.getOrNull(pos - 1)

    val player = host.player
    // Backup copies (other channels) of an episode that is removed, blocked or not embeddable:
    // 0 = the episode itself, 1.. = its alternates in turn.
    var altIndex by remember(currentVid) { mutableIntStateOf(if (!ref.episode.embeddable && ref.episode.alternates.isNotEmpty()) 1 else 0) }
    val playingVid = if (altIndex == 0) ref.episode.v else ref.episode.alternates.getOrElse(altIndex - 1) { ref.episode.v }
    // For the long-lived player listener: moves to the next backup copy, if there is one.
    val tryNextCopy by rememberUpdatedState {
        if (altIndex < ref.episode.alternates.size) { altIndex++; true } else false
    }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var exitFullscreen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var error by remember { mutableStateOf<PlayerConstants.PlayerError?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var tvHint by remember { mutableStateOf(false) }
    val tracker = host.tracker
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val inPip = LocalPipMode.current
    var speed by remember(series.id) { mutableFloatStateOf(user.speedOf(series.id)) }
    var sleepAtMs by remember { mutableStateOf<Long?>(null) }
    var sleepAfterEpisode by remember { mutableStateOf(false) }
    var second by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var introEnd by remember(series.id) { mutableIntStateOf(container.settings.introSeconds(series.id)) }
    val currentSpeed by rememberUpdatedState(speed)
    var playing by remember { mutableStateOf(false) }
    // Lock: touches do nothing (a child watching); hold the lock to open it again.
    var locked by rememberSaveable { mutableStateOf(false) }
    var episodesSheet by remember { mutableStateOf(false) }
    // The app's own buttons over the video, for a few seconds after a tap.
    var overlayAt by remember { mutableLongStateOf(0L) }

    // The last episode has just ended.
    var finished by remember(currentVid) { mutableStateOf(false) }
    // Always-current values for the long-lived player listener.
    val currentRef by rememberUpdatedState(ref)
    val currentNext by rememberUpdatedState(next)
    val currentNextElsewhere by rememberUpdatedState(nextElsewhere)
    // Opened at a saved scene: looking back leaves "Continue watching" where it was.
    val lookingBack = { vid: String, at: Int ->
        startAt != null && vid == initialVideoId && container.userData.data.value.isLookBack(series.id, vid, at)
    }
    val onEnded by rememberUpdatedState {
        if (!lookingBack(currentRef.episode.v, Int.MAX_VALUE)) container.userData.markFinished(series.id, currentRef.episode.v)
        if (sleepAfterEpisode) {
            sleepAfterEpisode = false
        } else if (currentNext == null && currentNextElsewhere == null) {
            // The last episode there is: the end card (out of YouTube's own full screen, which would hide it).
            finished = true
            exitFullscreen?.invoke()
        } else if (container.settings.autoplayNext && countdown == null && (currentNext != null || currentNextElsewhere != null)) {
            countdown = AUTOPLAY_SECONDS
        }
    }
    val saveProgress by rememberUpdatedState { second: Float ->
        // A backup copy counts as the episode itself.
        val vid = (tracker.videoId ?: currentRef.episode.v).let { if (it in currentRef.episode.alternates) currentRef.episode.v else it }
        val duration = tracker.videoDuration.toInt().takeIf { it > 0 } ?: currentRef.episode.d
        if (series.find(vid) != null && second > 1f && !lookingBack(vid, second.toInt())) {
            container.userData.saveProgress(series.id, vid, second.toInt(), duration)
        }
    }

    val setSecond: (Int) -> Unit = { if (it != second) second = it }
    // The position changes every second; these only redraw the screen when their answer changes.
    // Recap / opening titles: from the video's own chapter times, else the intro length set for the series.
    val skip by remember(series.id, ref.episode.v) {
        derivedStateOf {
            ref.episode.skipAt(second)
                ?: if (introEnd > 5 && second in 2 until introEnd - 2) Skip(introEnd, Skip.Kind.INTRO) else null
        }
    }
    val showSkipIntro by remember { derivedStateOf { skip != null } }
    // The end credits have started (when the video's chapters say where).
    val inCredits by remember(ref.episode.v) {
        derivedStateOf { ref.episode.creditsAt > 0 && second >= ref.episode.creditsAt }
    }
    val showNextButton by remember(series.id, next) {
        derivedStateOf { next != null && countdown == null && (inCredits || duration > 60 && duration - second in 1..40) }
    }
    // Credits: count down to the next episode now instead of after them.
    LaunchedEffect(inCredits) {
        if (inCredits && countdown == null && !sleepAfterEpisode && container.settings.autoplayNext &&
            (next != null || nextElsewhere != null)) {
            if (!lookingBack(ref.episode.v, Int.MAX_VALUE)) container.userData.markFinished(series.id, ref.episode.v)
            countdown = AUTOPLAY_SECONDS
        }
    }
    val setDuration: (Int) -> Unit = { duration = it }
    val setFinished by rememberUpdatedState { on: Boolean -> finished = on }
    PreloadNext({ second }, { duration }, next?.episode?.v ?: nextElsewhere?.second,
        nextElsewhere?.first)

    // Kids profile: daily viewing limit (pauses and asks for the parent PIN when used up).
    val kids = container.profiles.current.collectAsStateWithLifecycle().value.kids
    val kidsMeter = remember(kids) { if (kids) KidsMeter(container.kidsTime) else null }
    var timeUp by remember { mutableStateOf(kids && container.kidsTime.isUsedUp()) }
    // Why the video paused by itself (headphones, a button, the sleep timer), shown on the video.
    var pauseReason by remember { mutableStateOf<PauseReason?>(null) }
    // Subtitles for this episode only (the CC button); starts as chosen in Settings.
    var captionsOn by remember(currentVid) {
        mutableStateOf(container.settings.subtitles != app.mosalsalat.data.Settings.SUBS_OFF)
    }
    LaunchedEffect(currentVid) { host.captionsOn = null }
    val setTimeUp: (Boolean) -> Unit = { timeUp = it }

    // Borrow the shared player while this screen is open.
    DisposableEffect(host) {
        host.fullscreen = object : FullscreenListener {
            // "view" / "exit": the library\'s names are this screen\'s own state
            @Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")
            override fun onEnterFullscreen(view: View, exit: () -> Unit) {
                fullscreenView = view
                exitFullscreen = exit
            }

            override fun onExitFullscreen() {
                fullscreenView = null
                exitFullscreen = null
            }
        }
        host.listener = object : AbstractYouTubePlayerListener() {
            private var lastSaved = 0f

            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                when (state) {
                    PlayerConstants.PlayerState.BUFFERING -> Curtain.hurry()
                    PlayerConstants.PlayerState.PLAYING -> {
                        Curtain.clear()
                        playing = true
                        pauseReason = null
                        error = null
                        countdown = null
                        setFinished(false)
                        youTubePlayer.setPlaybackRate(rateFor(currentSpeed))
                        if (kidsMeter != null && container.kidsTime.isUsedUp()) { youTubePlayer.pause(); setTimeUp(true) }
                    }
                    PlayerConstants.PlayerState.PAUSED -> { playing = false; saveProgress(tracker.currentSecond) }
                    PlayerConstants.PlayerState.ENDED -> { playing = false; onEnded() }
                    else -> Unit
                }
            }

            override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                setSecond(second.toInt())
                if (kidsMeter?.tick(second.toInt()) == true) {
                    kidsMeter.flush()
                    youTubePlayer.pause()
                    setTimeUp(true)
                }
                if (abs(second - lastSaved) >= 15f) {   // and on pause / exit
                    lastSaved = second
                    saveProgress(second)
                }
            }

            override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
                setDuration(duration.toInt())
            }

            // "e": "error" is this screen\'s own state

            @Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")

            override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                // Removed or blocked: try the next backup copy before showing the error.
                if (e !in UNPLAYABLE || !tryNextCopy()) error = e
            }
        }
        onDispose {
            kidsMeter?.flush()
            saveProgress(tracker.currentSecond)
            exitFullscreen?.invoke()
            host.listener = null
            host.fullscreen = null
            host.captionsOn = null
            host.player?.pause()
            Curtain.clear()
        }
    }

    // Load the current episode whenever it changes.
    LaunchedEffect(player, currentVid, altIndex) {
        val p = player ?: return@LaunchedEffect
        error = null
        countdown = null
        if (ref.episode.embeddable || altIndex > 0) {
            val from = startAt?.takeIf { ref.episode.v == initialVideoId } ?: user.startSecondsFor(ref.episode.v)
            p.loadOrCueVideo(lifecycleOwner.lifecycle, playingVid, from.toFloat())
        } else {
            p.pause()
        }
    }

    // Sleep timer.
    LaunchedEffect(sleepAtMs) {
        val at = sleepAtMs ?: return@LaunchedEffect
        delay((at - System.currentTimeMillis()).coerceAtLeast(0))
        player?.pause()
        pauseReason = PauseReason.SLEEP
        sleepAtMs = null
    }

    // Picture-in-picture: going home while this screen is open keeps the video in a small window.
    DisposableEffect(activity) {
        val main = activity as? MainActivity
        main?.setPipAllowed(true)
        onDispose { main?.setPipAllowed(false) }
    }

    // Autoplay countdown.
    LaunchedEffect(countdown) {
        val c = countdown ?: return@LaunchedEffect
        if (c > 0) {
            delay(1000)
            countdown = c - 1
        } else {
            countdown = null
            next?.let { currentVid = it.episode.v } ?: nextElsewhere?.let { nav.replacePlay(it.first, it.second) }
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
    BackHandler(enabled = fullscreenView != null && !locked) { exitFullscreen?.invoke() }
    BackHandler(enabled = locked) { overlayAt = System.currentTimeMillis() }   // locked: Back does nothing

    PlayerMediaSession(
        title = series.title,
        subtitle = episodeLabel(series, ref.season.n, ref.episode.n),
        playing = playing,
        positionSec = { second },
        durationSec = duration.takeIf { it > 0 } ?: ref.episode.d,
        hasNext = next != null,
        hasPrevious = prev != null,
        actions = object : MediaActions {
            override fun play() { player?.play() }
            override fun pause() { player?.pause() }
            override fun pauseFor(reason: PauseReason) { player?.pause(); pauseReason = reason }
            override fun next() { next?.let { currentVid = it.episode.v } }
            override fun previous() { prev?.let { currentVid = it.episode.v } }
            override fun seekTo(seconds: Int) { player?.seekTo(seconds.toFloat()) }
        },
    )
    val seekBy: (Int) -> Unit = { delta -> player?.seekTo((second + delta).coerceAtLeast(0).toFloat()) }
    val momentSaved = stringResource(R.string.moment_saved)
    val zero = app.mosalsalat.ui.zeroDigit(app.mosalsalat.ui.currentLocale())
    val saveMoment: () -> Unit = {
        container.userData.saveMoment(series.id, ref.episode.v, second)
        val time = app.mosalsalat.ui.withDigits(app.mosalsalat.ui.mylist.clockText(second), zero)
        android.widget.Toast.makeText(context, momentSaved.format(time), android.widget.Toast.LENGTH_SHORT).show()
    }
    // Over the video (and over YouTube's full-screen view): gestures, the lock and, in
    // landscape, Episodes and Lock buttons after a tap.
    val videoOverlays: @Composable () -> Unit = {
        if (!inPip) {
            PlayerGestureLayer(onSeek = seekBy, onTap = { overlayAt = System.currentTimeMillis() }, enabled = !locked)
            if (landscape || fullscreenView != null) {
                LandscapeButtons(
                    shownAt = overlayAt,
                    locked = locked,
                    onMoment = saveMoment,
                    onEpisodes = { episodesSheet = true },
                    onLock = { locked = true },
                )
            }
        }
    }

    val tvScope = rememberCoroutineScope()
    val sentToTv = stringResource(R.string.play_on_tv_sent)
    fun openOnTv() {
        player?.pause()
        val s = user.startSecondsFor(ref.episode.v).coerceAtLeast(tracker.currentSecond.toInt().takeIf {
            tracker.videoId == ref.episode.v
        } ?: 0)
        val youtube = { YouTubeLinks.open(context, ref.episode.v, ref.season.playlistId, ref.indexInSeason, s) }
        // Paired with the TV app: continue there at the same second, with the phone as remote.
        if (container.syncClient.pairedTvName != null) {
            val ep = ref.episode
            tvScope.launch {
                if (container.syncClient.playOnTv(series.id, ep.v, s, ep.d)) {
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

    if (tvHint) {
        TvHintDialog(onDismiss = { tvHint = false }, onConfirm = { dontShow ->
            if (dontShow) container.settings.showTvHint = false
            tvHint = false
            openOnTv()
        })
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            val pageColour = MaterialTheme.colorScheme.background
            val around = app.mosalsalat.ui.components.rememberImageColor(series.poster ?: series.thumb, pageColour, known = series.color)
            if (!landscape && !inPip) {
                Row(
                    Modifier.fillMaxWidth().background(around.copy(alpha = 0.55f).compositeOver(pageColour)).padding(end = 12.dp),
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
                if (landscape || inPip) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            ) {
                AndroidView(
                    factory = {
                        (host.view.parent as? ViewGroup)?.removeView(host.view)
                        host.view
                    },
                    // Hand the view back when the screen closes, so the next one can show it.
                    onRelease = { (host.view.parent as? ViewGroup)?.removeView(host.view) },
                    modifier = Modifier.fillMaxSize().onGloballyPositioned { c ->
                        (activity as? MainActivity)?.setPipSource(c.boundsInWindow().toAndroidRectF().let { r ->
                            android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                        })
                    },
                )
                if (fullscreenView == null) videoOverlays()
                pauseReason?.takeIf { !playing && !inPip }?.let { reason ->
                    Text(
                        stringResource(when (reason) {
                            PauseReason.HEADPHONES -> R.string.pause_headphones
                            PauseReason.BUTTON -> R.string.pause_button
                            PauseReason.SLEEP -> R.string.pause_sleep
                        }),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.7f), Corners.pill)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                if (finished && landscape && !inPip && !locked) {
                    app.mosalsalat.ui.components.ClosingCurtain(series, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            // (The panel, the question and the row are taller than a phone lying down.)
                            Box(Modifier.verticalScroll(rememberScrollState())) {
                                SeriesFinished(series, onOpen = { nav.replaceWithSeries(it.id) }, onClose = { finished = false })
                            }
                        }
                    }
                }
                if (timeUp) {
                    KidsTimeUp(onExtended = { timeUp = false; player?.play() })
                }
                val blocked = (!ref.episode.embeddable && altIndex == 0) ||
                    error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ||
                    error == PlayerConstants.PlayerError.VIDEO_NOT_FOUND ||
                    error == PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER
                if (blocked) {
                    BlockedOverlay(
                        message = stringResource(if (!ref.episode.embeddable) R.string.not_embeddable else R.string.player_error),
                        onOpen = { openOnTv() },
                    )
                }
                if (!inPip && !blocked) {
                    // Skip intro (first minutes, when an intro length is set for this series).
                    if (showSkipIntro) {
                        FilledTonalButton(
                            onClick = { skip?.let { player?.seekTo(it.end.toFloat()) } },
                            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                        ) { Text(stringResource(if (skip?.kind == Skip.Kind.RECAP) R.string.skip_recap else R.string.skip_intro)) }
                    }
                    // Next episode near the end.
                    if (showNextButton) {
                        FilledTonalButton(
                            onClick = { next?.let { currentVid = it.episode.v } },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                        ) {
                            Text(stringResource(R.string.next_episode))
                            Icon(Icons.Filled.SkipNext, null)
                        }
                    }
                }
            }
            if (!landscape && !inPip) {
                Column(
                    // The series' colour falls from under the video onto the page (never on the video).
                    Modifier.fillMaxSize().background(Brush.verticalGradient(0f to around.copy(alpha = 0.55f).compositeOver(pageColour), 0.34f to pageColour)),
                ) {
                    PlayerTools(
                        onPrevious = prev?.let { { currentVid = it.episode.v } },
                        onNext = next?.let { { currentVid = it.episode.v } },
                        onTv = { if (container.settings.showTvHint) tvHint = true else openOnTv() },
                        speed = speed,
                        onSpeed = {
                            speed = it
                            container.userData.setSpeed(series.id, it)
                            player?.setPlaybackRate(rateFor(it))
                        },
                        onSeek = seekBy,
                        onLock = { locked = true },
                        onMoment = saveMoment,
                        sleepAtMs = sleepAtMs,
                        sleepAfterEpisode = sleepAfterEpisode,
                        onSleep = { minutes ->
                            when (minutes) {
                                null -> { sleepAtMs = null; sleepAfterEpisode = false }
                                0 -> { sleepAtMs = null; sleepAfterEpisode = true }
                                else -> { sleepAfterEpisode = false; sleepAtMs = System.currentTimeMillis() + minutes * 60_000L }
                            }
                        },
                        introEnd = introEnd,
                        currentSecond = { second },
                        onSetIntro = { sec ->
                            introEnd = sec
                            container.settings.setIntroSeconds(series.id, sec)
                        },
                        captionsOn = captionsOn,
                        onCaptions = {
                            captionsOn = !captionsOn
                            host.captionsOn = captionsOn
                            Captions.set(host.view, captionsOn, container.settings)
                        },
                        onReport = {
                            player?.pause()
                            val (t, b) = app.mosalsalat.util.episodeProblemReport(series, ref, context.getString(R.string.episode_wrong))
                            app.mosalsalat.util.Reports.openIssue(context, t, b)
                        },
                    )
                    if (!finished && next == null && ref.episode.v in user.watched) {
                        Text(stringResource(R.string.series_finished), modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.primary)
                    }
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = ref.indexInSeason.coerceAtLeast(0))
                    LaunchedEffect(currentVid, finished) {
                        if (finished) listState.scrollToItem(0) else listState.animateScrollToItem(ref.indexInSeason.coerceAtLeast(0))
                    }
                    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (finished) item(key = "finished") {
                            SeriesFinished(series, onOpen = { nav.replaceWithSeries(it.id) }, onClose = { finished = false })
                        }
                        itemsIndexed(ref.season.episodes, key = { _, e -> e.v }, contentType = { _, _ -> "episode" }) { _, ep ->
                            val isCurrent = ep.v == ref.episode.v
                            PlayerEpisodeRow(ep, isCurrent, ep.v in user.watched, user.progress[ep.v]?.fraction ?: 0f, series.isShow) { currentVid = ep.v }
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
                Box(Modifier.fillMaxSize()) { videoOverlays() }
            }
        }

        if (!inPip) countdown?.let { c ->
            nextElsewhere?.takeIf { next == null }?.let { (sid, vid) ->
                UpNext(
                    text = stringResource(R.string.up_next_series_in, nextElsewhereTitle ?: "", c),
                    onPlayNow = { countdown = null; nav.replacePlay(sid, vid) },
                    onCancel = { countdown = null },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
            }
            next?.let { n ->
                UpNext(
                    text = stringResource(R.string.up_next_in, n.episode.n, c),
                    onPlayNow = { countdown = null; currentVid = n.episode.v },
                    onCancel = { countdown = null },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    about = n.episode.about(),
                )
            }
        }
        if (locked && !inPip) LockedOverlay(shownAt = overlayAt, onTouch = { overlayAt = System.currentTimeMillis() }, onUnlock = { locked = false })
    }
    if (episodesSheet) {
        EpisodesSheet(
            series = series,
            current = ref,
            watched = user.watched,
            onPick = { v -> currentVid = v; episodesSheet = false },
            onDismiss = { episodesSheet = false },
        )
    }
}

/** Errors meaning this upload can't be played here (another copy may work). */
private val UNPLAYABLE = setOf(
    PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER,
    PlayerConstants.PlayerError.VIDEO_NOT_FOUND,
    PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER,
)

private fun rateFor(speed: Float): PlayerConstants.PlaybackRate = when {
    speed <= 0.5f -> PlayerConstants.PlaybackRate.RATE_0_5
    speed <= 0.75f -> PlayerConstants.PlaybackRate.RATE_0_75
    speed <= 1f -> PlayerConstants.PlaybackRate.RATE_1
    speed <= 1.25f -> PlayerConstants.PlaybackRate.RATE_1_25
    speed <= 1.5f -> PlayerConstants.PlaybackRate.RATE_1_5
    speed <= 1.75f -> PlayerConstants.PlaybackRate.RATE_1_75
    else -> PlayerConstants.PlaybackRate.RATE_2
}

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

/** An episode under the video: its picture, number, what it is about and how long. */
@Composable
private fun PlayerEpisodeRow(ep: app.mosalsalat.core.Episode, current: Boolean, watched: Boolean, fraction: Float, dated: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(Corners.card)
            .background(if (current) colors.surfaceContainerHigh else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(Corners.card).background(colors.surfaceContainerHighest)) {
            coil3.compose.AsyncImage(YouTubeLinks.thumbnail(ep.v), null, contentScale = app.mosalsalat.ui.components.CropBars,
                alpha = if (watched && !current) 0.45f else 1f, modifier = Modifier.fillMaxSize())
            if (current || watched) {
                Icon(if (current) Icons.Filled.PlayArrow else Icons.Filled.CheckCircle, null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).background(Color(0x80000000), Corners.pill).padding(4.dp).size(20.dp))
            }
            if (fraction > 0f && !watched) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (dated && ep.title != null) ep.title!! else stringResource(R.string.episode_n, ep.n),
                style = MaterialTheme.typography.titleSmall, color = if (current) colors.primary else colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            (if (dated) ep.summary else ep.about())?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ep.d > 0) {
                Text(stringResource(R.string.minutes, (ep.d + 30) / 60), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/**
 * Under the video: back and forward in the middle with the episodes before and after at the
 * sides, then the TV, the lock and "More", which holds everything that is not needed every time.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)   // ModalBottomSheet
@Composable
private fun PlayerTools(
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onTv: () -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
    onSeek: (Int) -> Unit,
    onLock: () -> Unit,
    onMoment: () -> Unit,
    sleepAtMs: Long?,
    sleepAfterEpisode: Boolean,
    onSleep: (Int?) -> Unit,
    introEnd: Int,
    currentSecond: () -> Int,
    onSetIntro: (Int) -> Unit,
    captionsOn: Boolean,
    onCaptions: () -> Unit,
    onReport: () -> Unit,
) {
    var more by remember { mutableStateOf(false) }
    val sleeping = sleepAtMs != null || sleepAfterEpisode
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // (In the reading direction, as the episodes are listed; the arrows that seek are not mirrored.)
        FilledTonalIconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous_episode))
        }
        IconButton(onClick = { onSeek(-10) }) { Icon(Icons.Filled.Replay10, stringResource(R.string.back_10), Modifier.size(30.dp)) }
        IconButton(onClick = { onSeek(10) }) { Icon(Icons.Filled.Forward10, stringResource(R.string.forward_10), Modifier.size(30.dp)) }
        FilledTonalIconButton(onClick = { onNext?.invoke() }, enabled = onNext != null, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.SkipNext, stringResource(R.string.next_episode))
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(onClick = onTv, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Tv, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.watch_on_tv), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onLock) { Icon(Icons.Filled.Lock, stringResource(R.string.lock_screen)) }
        // Lit while something in it is changed (a timer, another speed).
        IconButton(onClick = { more = true }) {
            Icon(Icons.Filled.Tune, stringResource(R.string.more_actions),
                tint = if (sleeping || speed != 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
    if (more) ModalBottomSheet(onDismissRequest = { more = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            MoreRow(if (captionsOn) Icons.Filled.ClosedCaption else Icons.Filled.ClosedCaptionDisabled,
                stringResource(if (captionsOn) R.string.captions_hide else R.string.captions_show)) { onCaptions(); more = false }
            MoreRow(Icons.Filled.BookmarkAdd, stringResource(R.string.moment_save)) { onMoment(); more = false }
            MoreChoice(Icons.Filled.Speed, stringResource(R.string.speed_this_series)) {
                SPEEDS.forEach { sp ->
                    FilterChip(selected = sp == speed, onClick = { onSpeed(sp) },
                        label = { Text(if (sp == 1f) stringResource(R.string.speed_normal) else "${sp}x") })
                }
            }
            MoreChoice(Icons.Filled.Bedtime, stringResource(R.string.sleep_timer)) {
                FilterChip(selected = sleepAfterEpisode, onClick = { onSleep(0) }, label = { Text(stringResource(R.string.sleep_end_of_episode)) })
                listOf(15, 30, 45, 60).forEach { m ->
                    FilterChip(selected = false, onClick = { onSleep(m); more = false }, label = { Text(plural(R.plurals.sleep_minutes, m, m)) })
                }
                if (sleeping) FilterChip(selected = false, onClick = { onSleep(null) }, label = { Text(stringResource(R.string.sleep_off)) })
            }
            // Where the opening titles end in this series: "Skip intro" from the next episode on.
            if (currentSecond() in 10..600) {
                val at = currentSecond()
                MoreRow(Icons.Filled.Flag, stringResource(R.string.intro_set_here, clock(at))) { onSetIntro(at); more = false }
            }
            if (introEnd > 0) MoreRow(Icons.Filled.Flag, stringResource(R.string.intro_clear, clock(introEnd))) { onSetIntro(0); more = false }
            MoreRow(Icons.Outlined.ReportProblem, stringResource(R.string.report_episode)) { more = false; onReport() }
        }
    }
}

@Composable
private fun MoreRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun MoreChoice(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, chips: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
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
private fun UpNext(text: String, onPlayNow: () -> Unit, onCancel: () -> Unit, modifier: Modifier, about: String? = null) {
    Surface(modifier = modifier.widthIn(max = 360.dp), shape = Corners.card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp) {
        Column(Modifier.padding(12.dp)) {
            Text(text, style = MaterialTheme.typography.titleSmall)
            // The episode's title and story (elCinema), when known.
            about?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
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
