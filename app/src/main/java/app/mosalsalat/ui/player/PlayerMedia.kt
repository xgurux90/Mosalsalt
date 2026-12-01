package app.mosalsalat.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** What the media controls can ask the player to do. */
interface MediaActions {
    fun play()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(seconds: Int)
}

/**
 * Media controls for the phone player while its screen is open:
 * - headphone, Bluetooth and car buttons (play / pause / next / previous), and the same
 *   buttons in the picture-in-picture window (Android draws them from this session);
 * - pauses when a call comes in or another app starts playing sound, and when
 *   headphones are unplugged.
 * Playback itself stops when the screen turns off: YouTube's player doesn't allow
 * playing in the background.
 */
@Composable
fun PlayerMediaSession(
    title: String,
    subtitle: String,
    playing: Boolean,
    positionSec: () -> Int,
    durationSec: Int,
    hasNext: Boolean,
    hasPrevious: Boolean,
    actions: MediaActions,
) {
    val context = LocalContext.current.applicationContext
    val current by rememberUpdatedState(actions)
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val session = remember {
        MediaSession(context, "Mosalsalat").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = current.play()
                override fun onPause() = current.pause()
                override fun onSkipToNext() = current.next()
                override fun onSkipToPrevious() = current.previous()
                override fun onSeekTo(pos: Long) = current.seekTo((pos / 1000).toInt())
                override fun onStop() = current.pause()
            })
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) legacyFlags(this)
        }
    }
    // Another app's sound or a phone call: pause (and carry on after a short interruption).
    val focus = remember {
        object : AudioManager.OnAudioFocusChangeListener {
            var pausedByLoss = false
            override fun onAudioFocusChange(change: Int) {
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> { pausedByLoss = false; current.pause() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { pausedByLoss = true; current.pause() }
                    AudioManager.AUDIOFOCUS_GAIN -> if (pausedByLoss) { pausedByLoss = false; current.play() }
                }
            }
        }
    }
    val focusRequest = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build(),
                )
                .setOnAudioFocusChangeListener(focus)
                .build()
        } else null
    }

    DisposableEffect(session) {
        session.isActive = true
        // Headphones unplugged: pause instead of playing out loud.
        val noisy = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) current.pause()
            }
        }
        ContextCompat.registerReceiver(
            context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(noisy) }
            abandonFocus(audio, focusRequest, focus)
            session.isActive = false
            session.release()
        }
    }

    LaunchedEffect(title, subtitle, durationSec) {
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, subtitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, title)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, title)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationSec * 1000L)
                .build(),
        )
    }
    LaunchedEffect(playing, hasNext, hasPrevious) {
        var available = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
        if (hasNext) available = available or PlaybackState.ACTION_SKIP_TO_NEXT
        if (hasPrevious) available = available or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(available)
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    positionSec() * 1000L,
                    if (playing) 1f else 0f,
                )
                .build(),
        )
        if (playing) requestFocus(audio, focusRequest, focus)
    }
}

@Suppress("DEPRECATION")   // Android 5-7 need these flags; later versions ignore them
private fun legacyFlags(session: MediaSession) {
    session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
}

@Suppress("DEPRECATION")   // the older call, for Android 5-7
private fun requestFocus(audio: AudioManager, request: AudioFocusRequest?, listener: AudioManager.OnAudioFocusChangeListener) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request != null) audio.requestAudioFocus(request)
    else audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
}

@Suppress("DEPRECATION")
private fun abandonFocus(audio: AudioManager, request: AudioFocusRequest?, listener: AudioManager.OnAudioFocusChangeListener) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request != null) audio.abandonAudioFocusRequest(request)
    else audio.abandonAudioFocus(listener)
}
