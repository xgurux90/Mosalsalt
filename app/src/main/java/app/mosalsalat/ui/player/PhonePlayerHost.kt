package app.mosalsalat.ui.player

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.mosalsalat.data.Settings
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.YouTubePlayerTracker
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * One YouTube player for the phone app, kept between episodes and screens.
 *
 * Starting a new player means starting a WebView and loading YouTube's player page
 * (a few seconds on older phones); with one player kept ready, opening an episode
 * only loads the video. The player screen borrows it and hands it back when closed.
 */
class PhonePlayerHost(context: Context, settings: Settings, saveData: Boolean = false) {
    val tracker = YouTubePlayerTracker()

    /** Set once YouTube's player has loaded. */
    var player by mutableStateOf<YouTubePlayer?>(null)
        private set

    /** This episode's subtitles choice from the player (null: as in Settings). */
    var captionsOn: Boolean? = null

    /** The screen currently using the player; it receives the player's events. */
    var listener: AbstractYouTubePlayerListener? = null

    /** The screen currently using the player; it handles YouTube's fullscreen button. */
    var fullscreen: FullscreenListener? = null

    val view: YouTubePlayerView = YouTubePlayerView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        enableAutomaticInitialization = false
        keepScreenOn = true
        addFullscreenListener(object : FullscreenListener {
            override fun onEnterFullscreen(fullscreenView: View, exitFullscreen: () -> Unit) {
                fullscreen?.onEnterFullscreen(fullscreenView, exitFullscreen)
            }

            override fun onExitFullscreen() {
                fullscreen?.onExitFullscreen()
            }
        })
        addYouTubePlayerListener(tracker)
        // Data saver: YouTube may only pick video up to 480p (the TV's quality script, reused).
        if (saveData) app.mosalsalat.ui.tv.TvCodecs.install(this, app.mosalsalat.data.DataSaver.VIDEO_HEIGHT)
        initialize(
            object : AbstractYouTubePlayerListener() {
                override fun onReady(youTubePlayer: YouTubePlayer) {
                    player = youTubePlayer
                    listener?.onReady(youTubePlayer)
                }

                override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                    if (state == PlayerConstants.PlayerState.PLAYING) {
                        app.mosalsalat.ui.player.Captions.onPlaying(this@apply, settings, captionsOn)
                    }
                    listener?.onStateChange(youTubePlayer, state)
                }

                override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                    listener?.onCurrentSecond(youTubePlayer, second)
                }

                override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
                    listener?.onVideoDuration(youTubePlayer, duration)
                }

                override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                    listener?.onError(youTubePlayer, error)
                }
            },
            true,
            IFramePlayerOptions.Builder(context).controls(1).fullscreen(1).rel(0).captions(settings).build(),
        )
    }
}

val LocalPhonePlayerHost = staticCompositionLocalOf<PhonePlayerHost?> { null }
