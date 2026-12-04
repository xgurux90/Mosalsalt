package app.mosalsalat.ui.tv

import android.content.Context
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.player.captions
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.YouTubePlayerTracker
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * One YouTube player for the whole TV app, created and warmed up at start.
 *
 * Making a new player for every episode meant starting a WebView and downloading
 * YouTube's player each time (several seconds on a TV). Now the player is ready
 * before the first episode is chosen, and switching episodes only loads the video.
 */
class TvPlayerHost(context: Context, settings: Settings) {
    val tracker = YouTubePlayerTracker()

    /** Set once YouTube's player has loaded. */
    var player by mutableStateOf<YouTubePlayer?>(null)
        private set

    /** Whether YouTube is steered to H.264 (false on WebViews too old for it). */
    var codecScript = false
        private set

    /** This episode's subtitles choice from the player (null: as in Settings). */
    var captionsOn: Boolean? = null

    /** The screen currently using the player; it receives the player's events. */
    var listener: AbstractYouTubePlayerListener? = null

    val view: YouTubePlayerView = YouTubePlayerView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        enableAutomaticInitialization = false
        keepScreenOn = true
        // The remote drives our own controls, never the web page inside the player.
        isFocusable = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        addYouTubePlayerListener(tracker)
        // Before YouTube's player loads: ask it for H.264, which TVs decode in hardware.
        codecScript = TvCodecs.install(this, settings.tvMaxHeight)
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
            IFramePlayerOptions.Builder(context).controls(0).rel(0).ivLoadPolicy(3).captions(settings).build(),
        )
    }
}

val LocalTvPlayerHost = staticCompositionLocalOf<TvPlayerHost?> { null }
