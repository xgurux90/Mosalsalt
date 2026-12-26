package app.mosalsalat.ui.tv

import app.mosalsalat.ui.components.Curtain
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.data.isLookBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.draw.drawWithContent

import app.mosalsalat.core.Skip

import androidx.compose.ui.focus.onFocusChanged

import app.mosalsalat.ui.player.PreloadNext

import app.mosalsalat.ui.plural
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import app.mosalsalat.ui.components.LoadEpisodes
import app.mosalsalat.data.RemoteStatus
import app.mosalsalat.data.TvRemote
import app.mosalsalat.data.Settings
import androidx.compose.material.icons.filled.ClosedCaption
import app.mosalsalat.data.KidsMeter
import app.mosalsalat.data.WatchNext
import app.mosalsalat.data.PlayQueue
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.startSecondsFor
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.util.YouTubeLinks
import coil3.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.loadOrCueVideo
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.math.abs

private const val SEEK_STEP = 10
private const val AUTOPLAY_SECONDS = 10
/** Progress is saved this often while playing (and on pause / exit). */
private const val SAVE_EVERY_SECONDS = 15f
private const val STILL_WATCHING_AFTER = 3
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
/** Sleep options in minutes; 0 = after this episode. */
private val SLEEPS = listOf<Int?>(null, 0, 30, 60, 90)

@Composable
fun TvPlayerScreen(nav: TvNav, seriesId: String, videoId: String, startAt: Int? = null) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val series = state.index?.byId?.get(seriesId)
    val context = LocalContext.current
    LoadEpisodes(listOf(seriesId))
    if (series == null || !series.hasEpisodes || series.allEpisodes.isEmpty()) {
        app.mosalsalat.ui.components.WaitingOrUnavailable(
            missing = state.index != null && series == null, onBack = { nav.back() }, modifier = Modifier.background(Color.Black),
        )
    } else if (container.settings.tvUseYouTubeApp) {
        // Hand the episode to the YouTube app (native playback) and come back here afterwards.
        LaunchedEffect(seriesId, videoId) {
            val ref = series.find(videoId) ?: series.allEpisodes.first()
            val start = startAt ?: container.userData.data.value.startSecondsFor(ref.episode.v)
            if (startAt == null || !container.userData.data.value.isLookBack(series.id, ref.episode.v, startAt)) {
                container.userData.saveProgress(series.id, ref.episode.v, start.coerceAtLeast(1), ref.episode.d)
            }
            YouTubeLinks.open(context, ref.episode.v, ref.season.playlistId, ref.indexInSeason, start)
            nav.back()
        }
    } else if (LocalTvPlayerHost.current == null) {
        // Opened right after the app started: the player is still being made.
        app.mosalsalat.ui.components.WaitingOrUnavailable(missing = false, onBack = { nav.back() }, modifier = Modifier.background(Color.Black))
    } else {
        TvPlayer(nav, series, videoId, startAt)
    }
}

@Composable
private fun TvPlayer(nav: TvNav, series: Series, initialVideoId: String, startAt: Int?) {
    val context = LocalContext.current
    val container = LocalContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Watch data is read when needed, not observed here: saving progress must not
    // redraw the whole player (only the episode strip, while it is shown, follows it).

    var currentVid by remember { mutableStateOf(initialVideoId) }
    val ref = series.find(currentVid) ?: series.allEpisodes.first()
    val all = series.allEpisodes
    val pos = series.indexOf(ref.episode.v)
    // A play queue (shuffle, today's episodes) decides what comes next while this episode is in it.
    val inQueue = PlayQueue.contains(series.id, ref.episode.v)
    val queued = if (inQueue) PlayQueue.nextAfter(series.id, ref.episode.v) else null
    val next = if (inQueue) queued?.takeIf { it.first == series.id }?.let { series.find(it.second) } else all.getOrNull(pos + 1)
    val nextElsewhere = queued?.takeIf { it.first != series.id }
    val nextElsewhereSeries = nextElsewhere?.let { container.catalog.state.value.index?.byId?.get(it.first) }
    val prev = all.getOrNull(pos - 1)

    // Backup copies (other channels) of an episode that is removed, blocked or not embeddable:
    // 0 = the episode itself, 1.. = its alternates in turn.
    var altIndex by remember(currentVid) { mutableIntStateOf(if (!ref.episode.embeddable && ref.episode.alternates.isNotEmpty()) 1 else 0) }
    val playingVid = if (altIndex == 0) ref.episode.v else ref.episode.alternates.getOrElse(altIndex - 1) { ref.episode.v }
    val tryNextCopy by rememberUpdatedState {
        if (altIndex < ref.episode.alternates.size) { altIndex++; true } else false
    }

    val host = LocalTvPlayerHost.current ?: return
    val player = host.player
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<PlayerConstants.PlayerError?>(null) }
    var second by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var overlay by remember { mutableStateOf(true) }
    var controlsRowFocused by remember { mutableStateOf(false) }
    var lastInput by remember { mutableStateOf(System.currentTimeMillis()) }
    var speed by remember { mutableFloatStateOf(container.userData.data.value.speedOf(series.id)) }
    var sleep by remember { mutableStateOf<Int?>(null) }
    var reportOpen by remember { mutableStateOf(false) }
    if (reportOpen) {
        val (t, b) = app.mosalsalat.util.episodeProblemReport(series, ref, stringResource(R.string.episode_wrong))
        TvQrReportDialog(stringResource(R.string.report_episode), stringResource(R.string.problem_tv_scan), t, b,
            onDismiss = { reportOpen = false })
    }
    var sleepAtMs by remember { mutableStateOf<Long?>(null) }
    var autoplayStreak by remember { mutableIntStateOf(0) }
    var stillWatching by remember { mutableStateOf(false) }
    // The last episode has just ended (until another one is chosen, or it is played again).
    var finished by remember(currentVid) { mutableStateOf(false) }
    val finishedFocus = remember { FocusRequester() }
    // Kids profile: daily viewing limit (pauses and asks for the parent PIN when used up).
    val kids = LocalKids.current
    val kidsMeter = remember(kids) { if (kids) KidsMeter(container.kidsTime) else null }
    var timeUp by remember { mutableStateOf(kids && container.kidsTime.isUsedUp()) }
    var introEnd by remember(series.id) { mutableIntStateOf(container.settings.introSeconds(series.id)) }
    val tracker = host.tracker
    val rootFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }
    val stillFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    // ▼ while watching: the controls open on the episode strip, at the episode playing.
    var focusEpisodes by remember { mutableStateOf(false) }
    // Holding ◀ / ▶: the jump grows the longer the button is held (10 s, 30 s, 1 min);
    // the target time shows, and the player jumps once the button is let go.
    var seekTarget by remember { mutableStateOf<Int?>(null) }
    var seekAt by remember { mutableLongStateOf(0L) }

    val currentRef by rememberUpdatedState(ref)
    val currentNext by rememberUpdatedState(next)
    val currentNextElsewhere by rememberUpdatedState(nextElsewhere)
    val currentSpeed by rememberUpdatedState(speed)
    // Opened at a saved scene: looking back leaves "Continue watching" where it was.
    val lookingBack = { vid: String, at: Int ->
        startAt != null && vid == initialVideoId && container.userData.data.value.isLookBack(series.id, vid, at)
    }
    val onEnded by rememberUpdatedState {
        if (!lookingBack(currentRef.episode.v, Int.MAX_VALUE)) container.userData.markFinished(series.id, currentRef.episode.v)
        when {
            sleep == 0 -> { sleep = null; overlay = true }
            countdown != null -> {}   // already counting down (from the end credits)
            container.settings.autoplayNext && (currentNext != null || currentNextElsewhere != null) -> {
                if (autoplayStreak >= STILL_WATCHING_AFTER) stillWatching = true else countdown = AUTOPLAY_SECONDS
            }
            // The last episode there is: the end card.
            currentNext == null && currentNextElsewhere == null -> { overlay = false; finished = true }
            else -> overlay = true
        }
    }
    val saveProgress by rememberUpdatedState { sec: Float ->
        // A backup copy counts as the episode itself.
        val vid = (tracker.videoId ?: currentRef.episode.v).let { if (it in currentRef.episode.alternates) currentRef.episode.v else it }
        val dur = tracker.videoDuration.toInt().takeIf { it > 0 } ?: currentRef.episode.d
        if (series.find(vid) != null && sec > 1f && !lookingBack(vid, sec.toInt())) container.userData.saveProgress(series.id, vid, sec.toInt(), dur)
    }
    val setSecond: (Int) -> Unit = { if (it != second) second = it }
    val setDuration: (Int) -> Unit = { duration = it }
    val setPlaying: (Boolean) -> Unit = { playing = it }

    // Receive the shared player's events while this screen is open.
    DisposableEffect(host) {
        host.listener = object : AbstractYouTubePlayerListener() {
            private var lastSaved = 0f

            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                when (state) {
                    PlayerConstants.PlayerState.BUFFERING -> Curtain.hurry()
                    PlayerConstants.PlayerState.PLAYING -> {
                        Curtain.clear()
                        error = null; countdown = null; setPlaying(true)
                        youTubePlayer.setPlaybackRate(rateFor(currentSpeed))
                        if (kidsMeter != null && container.kidsTime.isUsedUp()) { youTubePlayer.pause(); timeUp = true }
                    }
                    PlayerConstants.PlayerState.PAUSED -> { setPlaying(false); saveProgress(tracker.currentSecond) }
                    PlayerConstants.PlayerState.ENDED -> { setPlaying(false); onEnded() }
                    else -> Unit
                }
            }

            override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                setSecond(second.toInt())
                if (kidsMeter?.tick(second.toInt()) == true) {
                    kidsMeter.flush()
                    youTubePlayer.pause()
                    timeUp = true
                }
                if (abs(second - lastSaved) >= SAVE_EVERY_SECONDS) {
                    lastSaved = second
                    saveProgress(second)
                }
            }

            override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) = setDuration(duration.toInt())

            // "e": "error" is this screen\'s own state

            @Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")

            override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                // Removed or blocked: try the next backup copy before showing the error.
                if (e in UNPLAYABLE && tryNextCopy()) return
                error = e
                overlay = true
            }
        }
        onDispose {
            kidsMeter?.flush()
            saveProgress(tracker.currentSecond)
            host.listener = null
            host.player?.pause()
            Curtain.clear()
            // Google TV home: "Continue watching" this series (or its next episode).
            val vid = (tracker.videoId ?: currentRef.episode.v).let { if (it in currentRef.episode.alternates) currentRef.episode.v else it }
            series.find(vid)?.let { ref ->
                val sec = tracker.currentSecond.toInt()
                val dur = tracker.videoDuration.toInt().takeIf { it > 0 } ?: ref.episode.d
                val app = context.applicationContext
                Thread { WatchNext.update(app, series, ref, sec, dur) }.start()
            }
        }
    }

    LaunchedEffect(player, currentVid, altIndex) {
        val p = player ?: return@LaunchedEffect
        error = null
        countdown = null
        second = 0
        duration = ref.episode.d
        p.unMute()   // after a muted preview on Home
        if (ref.episode.embeddable || altIndex > 0) {
            val from = startAt?.takeIf { ref.episode.v == initialVideoId } ?: container.userData.data.value.startSecondsFor(ref.episode.v)
            p.loadOrCueVideo(lifecycleOwner.lifecycle, playingVid, from.toFloat())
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
            autoplayStreak++
            next?.let { currentVid = it.episode.v } ?: nextElsewhere?.let { nav.replaceTop(TvDest.Play(it.first, it.second)) }
        }
    }

    // Sleep timer.
    LaunchedEffect(sleepAtMs) {
        val at = sleepAtMs ?: return@LaunchedEffect
        delay((at - System.currentTimeMillis()).coerceAtLeast(0))
        player?.pause()
        sleepAtMs = null
        sleep = null
        overlay = true
    }

    // Hide the controls a few seconds after the last key press while playing.
    LaunchedEffect(overlay, lastInput, playing) {
        if (overlay && playing && countdown == null) {
            delay(5000)
            overlay = false
        }
    }
    LaunchedEffect(playing) { if (playing) finished = false }
    LaunchedEffect(overlay, stillWatching, finished) {
        runCatching {
            when {
                stillWatching -> stillFocus.requestFocus()
                finished -> { delay(80); finishedFocus.requestFocus() }
                overlay && focusEpisodes -> {
                    focusEpisodes = false
                    delay(80)   // the strip appears with the controls
                    if (!episodeFocus.requestFocus()) controlsFocus.requestFocus()
                }
                overlay -> controlsFocus.requestFocus()
                else -> rootFocus.requestFocus()
            }
        }
    }

    val blocked = (!ref.episode.embeddable && altIndex == 0) ||
        error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ||
        error == PlayerConstants.PlayerError.VIDEO_NOT_FOUND ||
        error == PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER
    // The position changes every second; these only redraw the screen when their answer changes.
    // Recap / opening titles: from the video's own chapter times, else the intro length set for the series.
    val skip by remember(series.id, ref.episode.v, blocked) {
        derivedStateOf {
            if (blocked) null
            else ref.episode.skipAt(second)
                ?: if (introEnd > 5 && second in 2 until introEnd - 2) Skip(introEnd, Skip.Kind.INTRO) else null
        }
    }
    val showSkipIntro by remember { derivedStateOf { skip != null } }
    // The end credits have started (when the video's chapters say where).
    val inCredits by remember(ref.episode.v) {
        derivedStateOf { ref.episode.creditsAt > 0 && second >= ref.episode.creditsAt }
    }
    LaunchedEffect(inCredits) {
        if (inCredits && countdown == null && sleep != 0 && container.settings.autoplayNext &&
            (next != null || nextElsewhere != null) && autoplayStreak < STILL_WATCHING_AFTER) {
            if (!lookingBack(ref.episode.v, Int.MAX_VALUE)) container.userData.markFinished(series.id, ref.episode.v)
            countdown = AUTOPLAY_SECONDS
        }
    }
    val showNextCard by remember(series.id, blocked, next) {
        derivedStateOf {
            !blocked && (next != null && (countdown != null || inCredits || (duration > 60 && duration - second in 1..40)) ||
                nextElsewhere != null && countdown != null)
        }
    }
    val started by remember { derivedStateOf { second > 0 } }
    PreloadNext({ second }, { duration }, next?.episode?.v ?: nextElsewhere?.second,
        nextElsewhere?.first)

    fun openInYouTube() {
        player?.pause()
        val start = maxOf(container.userData.data.value.startSecondsFor(ref.episode.v),
            if (tracker.videoId == ref.episode.v) second else 0)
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
    fun playNext() {
        countdown = null
        next?.let { currentVid = it.episode.v } ?: nextElsewhere?.let { nav.replaceTop(TvDest.Play(it.first, it.second)) }
    }
    fun seekHeld(forward: Boolean, repeat: Int) {
        val step = when {
            repeat < 6 -> SEEK_STEP
            repeat < 20 -> SEEK_STEP * 3
            else -> SEEK_STEP * 6
        }
        val base = seekTarget ?: second
        seekTarget = (base + if (forward) step else -step).coerceIn(0, if (duration > 0) duration - 1 else Int.MAX_VALUE)
        seekAt = System.currentTimeMillis()
    }
    LaunchedEffect(seekAt) {
        val target = seekTarget ?: return@LaunchedEffect
        delay(650)
        second = target
        player?.seekTo(target.toFloat())
        seekTarget = null
    }

    // The phone remote: act on its buttons, and tell it what is playing.
    val episodeText = episodeLabel(series, ref.season.n, ref.episode.n)
    val handleRemote by rememberUpdatedState { cmd: String ->
            when (cmd) {
                TvRemote.TOGGLE -> togglePlay()
                TvRemote.BACK -> seek(-10)
                TvRemote.FORWARD -> seek(10)
                TvRemote.NEXT -> playNext()
                TvRemote.PREVIOUS -> prev?.let { currentVid = it.episode.v }
                TvRemote.SUBTITLES -> {
                    val order = listOf(Settings.SUBS_OFF, "ar", "en")
                    saveProgress(tracker.currentSecond)
                    container.settings.subtitles = order[(order.indexOf(container.settings.subtitles) + 1).mod(order.size)]
                }
                TvRemote.STOP -> nav.back()
                else -> TvRemote.seekSecond(cmd)?.let { seek(it - second) }
            }
    }
    LaunchedEffect(Unit) { TvRemote.commands.collect { handleRemote(it) } }
    LaunchedEffect(ref.episode.v) {
        snapshotFlow { RemoteStatus(series.title, episodeText, second, duration, playing, container.settings.subtitles,
            series.id, ref.episode.v) }
            .collect { TvRemote.report(it) }
    }
    DisposableEffect(Unit) { onDispose { TvRemote.report(null) } }

    BackHandler(enabled = overlay && playing && !stillWatching) { overlay = false }
    BackHandler(enabled = finished) { finished = false; overlay = true }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                lastInput = System.currentTimeMillis()
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                autoplayStreak = 0
                if (stillWatching || timeUp || finished) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause -> { togglePlay(); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaPlay -> { player?.play(); return@onPreviewKeyEvent true }
                    Key.MediaPause -> { player?.pause(); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaFastForward -> { seek(SEEK_STEP * 3); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { seek(-SEEK_STEP * 3); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaNext -> { playNext(); return@onPreviewKeyEvent true }
                    Key.MediaPrevious -> { prev?.let { currentVid = it.episode.v }; return@onPreviewKeyEvent true }
                }
                // Up from the buttons (nothing above them): hide the controls, as on YouTube.
                if (overlay && !blocked && controlsRowFocused && e.key == Key.DirectionUp) {
                    overlay = false
                    return@onPreviewKeyEvent true
                }
                if (overlay) return@onPreviewKeyEvent false
                // Controls hidden: the D-pad drives playback directly.
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        when {
                            showSkipIntro -> skip?.let { player?.seekTo(it.end.toFloat()) }
                            showNextCard -> playNext()
                            else -> { togglePlay(); overlay = true }
                        }
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        // The remote's ▶ always means ahead in time, in Arabic too.
                        seekHeld(forward = e.key == Key.DirectionRight, repeat = e.nativeKeyEvent.repeatCount)
                        true
                    }
                    Key.DirectionDown -> { focusEpisodes = true; overlay = true; true }
                    Key.DirectionUp, Key.Menu -> { overlay = true; true }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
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

        // Skip intro (OK presses it while the controls are hidden).
        AnimatedVisibility(showSkipIntro && !overlay, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = TvPadH, bottom = 48.dp)) {
            Text(
                stringResource(if (skip?.kind == Skip.Kind.RECAP) R.string.skip_recap else R.string.skip_intro) + "  ⏎",
                color = Color.Black, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color.White, Corners.pill).padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        // Next episode card.
        AnimatedVisibility(showNextCard && !overlay && !stillWatching, enter = slideInHorizontally { it / 2 } + fadeIn(),
            exit = fadeOut(), modifier = Modifier.align(Alignment.BottomEnd).padding(end = TvPadH, bottom = 40.dp)) {
            next?.let { n -> NextCard(n.episode.v, stringResource(R.string.episode_n, n.episode.n), countdown, n.episode.about()) }
                ?: nextElsewhere?.let { (sid, vid) ->
                    val n = nextElsewhereSeries?.find(vid)?.episode?.n
                    NextCard(vid, listOfNotNull(nextElsewhereSeries?.title, n?.let { stringResource(R.string.episode_n, it) })
                        .joinToString(" · ").ifEmpty { sid }, countdown)
                }
        }

        AnimatedVisibility(overlay || blocked, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent, Color.Transparent, Color(0xE6000000))),
                ))
                Row(Modifier.fillMaxWidth().padding(horizontal = TvPadH, vertical = 32.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(series.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(episodeLabel(series, ref.season.n, ref.episode.n), style = MaterialTheme.typography.titleMedium,
                            color = Color(0xCCFFFFFF))
                    }
                    Clock()
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 24.dp)) {
                    if (duration > 0) TimeBar({ second }, duration, ref.episode.chapters)
                    LazyRow(
                        modifier = Modifier.onFocusChanged { controlsRowFocused = it.hasFocus },
                        contentPadding = PaddingValues(horizontal = TvPadH, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item {
                            if (blocked) {
                                TvButton(stringResource(R.string.open_youtube), Icons.AutoMirrored.Filled.OpenInNew, onClick = ::openInYouTube,
                                    primary = true, modifier = Modifier.focusRequester(controlsFocus))
                            } else {
                                TvButton(
                                    stringResource(if (playing) R.string.tv_pause else R.string.tv_play),
                                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    onClick = ::togglePlay, primary = true, modifier = Modifier.focusRequester(controlsFocus),
                                )
                            }
                        }
                        if (prev != null) item {
                            TvButton(stringResource(R.string.previous_episode), Icons.Filled.SkipPrevious,
                                onClick = { currentVid = prev.episode.v })
                        }
                        if (next != null) item {
                            TvButton(
                                countdown?.let { stringResource(R.string.up_next_in, next.episode.n, it) }
                                    ?: stringResource(R.string.next_episode),
                                Icons.Filled.SkipNext, onClick = ::playNext, primary = countdown != null,
                            )
                        }
                        if (!blocked) {
                            item {
                                TvButton(
                                    if (speed == 1f) stringResource(R.string.speed_normal) else "${speed}x",
                                    Icons.Filled.Speed,
                                    onClick = {
                                        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1).mod(SPEEDS.size)]
                                        container.userData.setSpeed(series.id, speed)
                                        player?.setPlaybackRate(rateFor(speed))
                                    },
                                )
                            }
                            item {
                                val saved = stringResource(R.string.moment_saved)
                                val zero = app.mosalsalat.ui.zeroDigit(app.mosalsalat.ui.currentLocale())
                                TvButton(stringResource(R.string.moment_save), Icons.Filled.BookmarkAdd, onClick = {
                                    container.userData.saveMoment(series.id, ref.episode.v, second)
                                    val time = app.mosalsalat.ui.withDigits(app.mosalsalat.ui.mylist.clockText(second), zero)
                                    android.widget.Toast.makeText(context, saved.format(time), android.widget.Toast.LENGTH_SHORT).show()
                                })
                            }
                            item {
                                // Subtitles: Off -> Arabic -> English. YouTube's player takes this when it
                                // starts, so the player restarts and the episode resumes at the same second.
                                var subs by remember { mutableStateOf(container.settings.subtitles) }
                                TvButton(
                                    stringResource(R.string.settings_subtitles) + ": " + stringResource(
                                        when (subs) { "ar" -> R.string.lang_ar; "en" -> R.string.lang_en; else -> R.string.subs_off },
                                    ),
                                    Icons.Filled.ClosedCaption,
                                    primary = subs != Settings.SUBS_OFF,
                                    onClick = {
                                        val order = listOf(Settings.SUBS_OFF, "ar", "en")
                                        subs = order[(order.indexOf(subs) + 1).mod(order.size)]
                                        saveProgress(tracker.currentSecond)
                                        container.settings.subtitles = subs
                                    },
                                )
                            }
                            item {
                                TvButton(
                                    when (sleep) {
                                        null -> stringResource(R.string.sleep_timer)
                                        0 -> stringResource(R.string.sleep_end_of_episode)
                                        else -> plural(R.plurals.sleep_minutes, sleep!!, sleep!!)
                                    },
                                    Icons.Filled.Bedtime,
                                    primary = sleep != null,
                                    onClick = {
                                        sleep = SLEEPS[(SLEEPS.indexOf(sleep) + 1).mod(SLEEPS.size)]
                                        sleepAtMs = sleep?.takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 60_000L }
                                    },
                                )
                            }
                            item {
                                TvButton(
                                    if (introEnd > 5) stringResource(R.string.intro_clear, clock(introEnd))
                                    else stringResource(R.string.intro_set_here, clock(second)),
                                    Icons.Filled.Flag,
                                    onClick = {
                                        introEnd = if (introEnd > 5) 0 else second
                                        container.settings.setIntroSeconds(series.id, introEnd)
                                    },
                                )
                            }
                            item { TvButton(stringResource(R.string.open_youtube), Icons.AutoMirrored.Filled.OpenInNew, onClick = ::openInYouTube) }
                            item {
                                TvButton(stringResource(R.string.report_episode), Icons.Outlined.ReportProblem, onClick = {
                                    host.player?.pause(); reportOpen = true
                                })
                            }
                        }
                    }
                    // Episodes of this season.
                    val user by container.userData.data.collectAsStateWithLifecycle()
                    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = ref.indexInSeason.coerceAtLeast(0))
                    TvPivot(leading = TvPadH) {
                        LazyRow(
                            state = rowState,
                            contentPadding = PaddingValues(horizontal = TvPadH, vertical = 8.dp),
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
                                    modifier = if (ep.v == ref.episode.v) Modifier.focusRequester(episodeFocus) else Modifier,
                                    width = 190.dp,
                                    badge = when {
                                        ep.v == ref.episode.v -> Icons.Filled.PlayArrow
                                        watched -> Icons.Filled.CheckCircle
                                        else -> null
                                    },
                                )
                            }
                        }
                    }
                }
                if (!playing && !blocked && player != null && duration == 0) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(56.dp))
                }
            }
        }
        if (!overlay && !blocked && !playing && player != null && started && !stillWatching && !finished && countdown == null) {
            Icon(Icons.Filled.Pause, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(96.dp)
                    .background(Color(0x66000000), RoundedCornerShape(48.dp)).padding(16.dp))
        }

        // Where a held ◀ / ▶ will jump to.
        seekTarget?.let { target ->
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 40.dp)) {
                Text(
                    (if (target >= second) "⏩ " else "⏪ ") + clock(target),
                    color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .background(Color(0x99000000), Corners.pill).padding(horizontal = 24.dp, vertical = 10.dp),
                )
                if (duration > 0) TimeBar({ target }, duration)
            }
        }

        if (finished) TvSeriesFinished(series, finishedFocus, onOpen = { nav.replaceTop(TvDest.Detail(it.id)) }, onBack = { nav.back() })

        // "Are you still watching?"
        if (timeUp) {
            app.mosalsalat.ui.player.KidsTimeUp(onExtended = { timeUp = false; player?.play() }, tv = true)
        }
        if (stillWatching) {
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(stringResource(R.string.tv_still_watching), style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, color = Color.White)
                    Text(series.title, style = MaterialTheme.typography.titleMedium, color = Color(0xCCFFFFFF))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvButton(stringResource(R.string.tv_continue_watching), Icons.Filled.PlayArrow, primary = true,
                            onClick = { stillWatching = false; autoplayStreak = 0; playNext() },
                            modifier = Modifier.focusRequester(stillFocus))
                        TvButton(stringResource(R.string.tv_stop), Icons.Filled.Pause,
                            onClick = { stillWatching = false; autoplayStreak = 0; nav.back() })
                    }
                }
            }
        }
    }
}

/** After the last episode: well done, did you like it, and what to watch next. */
@Composable
internal fun TvSeriesFinished(series: Series, focus: FocusRequester, onOpen: (Series) -> Unit, onBack: () -> Unit) {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val next = app.mosalsalat.ui.player.rememberWatchNext(series, user)
    val rating = user.ratings[series.id] ?: 0
    app.mosalsalat.ui.components.ClosingCurtain(series, Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(app.mosalsalat.ui.player.finishedTitle(series), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = TvPadH))
            // The stars beside the question, not above it: the posters below need the height.
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
                series.seasons.lastOrNull()?.takeIf { !series.isShow }?.let { season ->
                    val stars = remember(season, user.watched) { app.mosalsalat.ui.components.starsOf(season, user) }
                    val rows = app.mosalsalat.core.StarGrid.of(stars.size)?.rows ?: 1
                    app.mosalsalat.ui.components.StarPanel(
                        stars, null,
                        app.mosalsalat.ui.components.rememberImageColor(series.poster ?: series.thumb, MaterialTheme.colorScheme.primary, vivid = true),
                        maxStar = minOf(28.dp, 84.dp / rows),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.finished_rate), style = MaterialTheme.typography.titleMedium, color = Color(0xCCFFFFFF))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvButton(stringResource(R.string.rate_love), Icons.Filled.ThumbUp, primary = rating > 0,
                            onClick = { container.userData.rate(series.id, 1) }, modifier = Modifier.focusRequester(focus))
                        TvButton(stringResource(R.string.rate_dislike), Icons.Filled.ThumbDown, primary = rating < 0,
                            onClick = { container.userData.rate(series.id, -1) })
                        TvButton(stringResource(R.string.back), null, onClick = onBack)
                    }
                }
            }
            if (next.isNotEmpty()) {
                Text(stringResource(R.string.finished_next), style = MaterialTheme.typography.titleMedium, color = Color.White,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = TvPadH))
                TvPivot(leading = TvPadH) {
                    LazyRow(contentPadding = PaddingValues(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(next, key = { it.id }) { s -> TvPosterCard(s, onFocus = {}, onClick = { onOpen(s) }, width = 116.dp) }
                    }
                }
            }
        }
        app.mosalsalat.ui.player.Confetti(Modifier.fillMaxSize())
    }
}

@Composable
private fun NextCard(videoId: String, label: String, countdown: Int?, about: String? = null) {
    Row(
        Modifier.width(if (about != null) 560.dp else 420.dp)
            .background(Color(0xE6141414), Corners.panel)
            .border(2.dp, MaterialTheme.colorScheme.primary, Corners.panel)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(YouTubeLinks.thumbnail(videoId), null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(160.dp).aspectRatio(16f / 9f).background(Color.DarkGray, Corners.card))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(R.string.next_episode), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, maxLines = 2)
            // The episode's title and story (elCinema), when known.
            about?.let {
                Text(it, color = Color(0xE6FFFFFF), style = MaterialTheme.typography.bodySmall, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 4.dp))
            }
            Text(
                if (countdown != null) stringResource(R.string.tv_starts_in, countdown) else stringResource(R.string.tv_press_ok),
                color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Clock() {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000)
        }
    }
    Text(DateFormat.getTimeFormat(context).format(now), color = Color.White, style = MaterialTheme.typography.titleLarge)
}

/** Errors meaning this upload can't be played here (another copy may work). */
private val UNPLAYABLE = setOf(
    PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER,
    PlayerConstants.PlayerError.VIDEO_NOT_FOUND,
    PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER,
)

private fun rateFor(speed: Float): PlayerConstants.PlaybackRate = when {
    speed <= 0.75f -> PlayerConstants.PlaybackRate.RATE_0_75
    speed <= 1f -> PlayerConstants.PlaybackRate.RATE_1
    speed <= 1.25f -> PlayerConstants.PlaybackRate.RATE_1_25
    speed <= 1.5f -> PlayerConstants.PlaybackRate.RATE_1_5
    else -> PlayerConstants.PlaybackRate.RATE_2
}

private fun clock(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Position and progress bar: the only part redrawn every second while the controls show. */
@Composable
private fun TimeBar(second: () -> Int, duration: Int, chapters: List<Int> = emptyList()) {
    val now = second()
    Row(Modifier.padding(horizontal = TvPadH), verticalAlignment = Alignment.CenterVertically) {
        Text(clock(now), color = Color.White, style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(
            progress = { (second().toFloat() / duration).coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp).height(5.dp)
                // Chapter starts (from the video's description): small gaps in the bar, as on YouTube.
                .drawWithContent {
                    drawContent()
                    for (c in chapters) {
                        if (c <= 0 || c >= duration) continue
                        val x = size.width * c / duration
                        val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - x else x
                        drawRect(Color.Black, topLeft = androidx.compose.ui.geometry.Offset(left - 1.5f, 0f),
                            size = androidx.compose.ui.geometry.Size(3f, size.height))
                    }
                },
            trackColor = Color(0x55FFFFFF),
        )
        Text("-" + clock((duration - now).coerceAtLeast(0)), color = Color.White,
            style = MaterialTheme.typography.labelLarge)
    }
}
