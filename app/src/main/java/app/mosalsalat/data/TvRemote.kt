package app.mosalsalat.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** What the TV is playing, shown on the phone's remote. */
@Serializable
data class RemoteStatus(
    val title: String = "",
    val episode: String = "",
    val second: Int = 0,
    val duration: Int = 0,
    val playing: Boolean = false,
    val subtitles: String = Settings.SUBS_OFF,
    /** Ids of the series and episode; empty from older TV versions, which also can't seek or search. */
    val series: String = "",
    val video: String = "",
)

/** A request from the phone to play an episode on the TV. */
@Serializable
data class PlayRequest(val series: String, val video: String, val start: Int = 0, val duration: Int = 0)

/**
 * The TV app's side of "Play on TV" and the phone remote: the sync server receives the
 * phone's requests and passes them on here; the TV screens act on them and report what
 * is playing.
 */
object TvRemote {
    const val TOGGLE = "toggle"
    const val BACK = "back10"
    const val FORWARD = "fwd10"
    const val NEXT = "next"
    const val PREVIOUS = "prev"
    const val SUBTITLES = "subs"
    const val STOP = "stop"
    val COMMANDS = setOf(TOGGLE, BACK, FORWARD, NEXT, PREVIOUS, SUBTITLES, STOP)

    private const val SEEK = "seek:"
    private const val MAX_SECOND = 24 * 3600

    /** The command to go to this second of the episode. */
    fun seekTo(second: Int) = "$SEEK$second"

    /** The second a [seekTo] command asks for; null for any other command. */
    fun seekSecond(command: String): Int? =
        if (command.startsWith(SEEK)) command.removePrefix(SEEK).toIntOrNull()?.takeIf { it in 0..MAX_SECOND } else null

    fun isCommand(command: String) = command in COMMANDS || seekSecond(command) != null

    /** Longest search text the phone may send. */
    const val MAX_SEARCH = 100

    private val _searches = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 4)

    /** Searches typed on the phone (the last one is kept until the TV screens take it). */
    val searches: SharedFlow<String> = _searches.asSharedFlow()

    fun requestSearch(text: String) = _searches.tryEmit(text)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun searchHandled() = _searches.resetReplayCache()

    private val _commands = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val commands: SharedFlow<String> = _commands.asSharedFlow()

    private val _play = MutableSharedFlow<PlayRequest>(replay = 1, extraBufferCapacity = 4)

    /** Episodes the phone asked for (the last one is kept until the TV screens take it). */
    val play: SharedFlow<PlayRequest> = _play.asSharedFlow()

    private val _status = MutableStateFlow<RemoteStatus?>(null)

    /** What is playing now; null when no episode is open. */
    val status: StateFlow<RemoteStatus?> = _status.asStateFlow()

    fun send(command: String) = _commands.tryEmit(command)

    fun requestPlay(request: PlayRequest) = _play.tryEmit(request)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun playHandled() = _play.resetReplayCache()

    fun report(status: RemoteStatus?) {
        _status.value = status
    }
}
