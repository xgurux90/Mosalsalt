package app.mosalsalat.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

/** Why the player paused by itself (shown under the video). */
enum class PauseReason { HEADPHONES, BUTTON, SLEEP }

/** What the media controls can ask the player to do. */
interface MediaActions {
    fun play()
    fun pause()
    /** A pause that didn't come from the screen: says why. */
    fun pauseFor(reason: PauseReason) = pause()
    fun next()
    fun previous()
    fun seekTo(seconds: Int)
}

/**
 * Media controls for the phone player while its screen is open:
 * - headphone, Bluetooth and car buttons (play / pause / next / previous), and the same
 *   buttons in the picture-in-picture window (Android draws them from this session);
 * - pauses when headphones are unplugged.
 * Audio focus (calls, other apps playing sound) is left to YouTube's player in the WebView:
 * it takes focus itself when it plays. Asking for focus here as well made the two take it
 * from each other, and each time the video paused.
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
    val session = remember {
        MediaSession(context, "Mosalsalat").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = current.play()
                override fun onPause() = current.pauseFor(PauseReason.BUTTON)
                override fun onSkipToNext() = current.next()
                override fun onSkipToPrevious() = current.previous()
                override fun onSeekTo(pos: Long) = current.seekTo((pos / 1000).toInt())
                override fun onStop() = current.pauseFor(PauseReason.BUTTON)
            })
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) legacyFlags(this)
        }
    }
    DisposableEffect(session) {
        session.isActive = true
        // Headphones unplugged: pause instead of playing out loud.
        val noisy = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) current.pauseFor(PauseReason.HEADPHONES)
            }
        }
        ContextCompat.registerReceiver(
            context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(noisy) }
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
    }
}

@Suppress("DEPRECATION")   // Android 5-7 need these flags; later versions ignore them
private fun legacyFlags(session: MediaSession) {
    session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
}
