package app.mosalsalat.ui.player

import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Loads Android's web engine (which runs YouTube's player) on a background thread.
 *
 * The first web view in an app reads the whole engine from storage, 100 MB or more. Made
 * directly on the main thread, that froze a TV for over 5 seconds at start (issue #56). So
 * [load] comes before the first player is made; the player itself must still be made on the
 * main thread, but then finds the engine in memory.
 */
class WebEngine(private val loader: () -> Unit) {
    private val lock = Mutex()
    @Volatile private var startedAt = 0L
    @Volatile private var result: String? = null

    /** Returns once the engine is loaded (or can't be: then making the player says why). */
    suspend fun load() {
        if (result != null) return
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (result != null) return@withLock
                startedAt = System.nanoTime()
                val error = runCatching(loader).exceptionOrNull()
                result = if (error == null) "ready in ${elapsed()} ms" else "failed: ${error.javaClass.simpleName}"
            }
        }
    }

    /** For freeze reports: "not loaded", "loading for 1200 ms", "ready in 900 ms". */
    fun state(): String = result ?: if (startedAt == 0L) "not loaded" else "loading for ${elapsed()} ms"

    private fun elapsed() = (System.nanoTime() - startedAt) / 1_000_000

    companion object {
        // Asking for any optional feature loads the engine without starting it; allowed on any thread.
        val shared = WebEngine { WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) }
    }
}

/** Suspends until the main thread has nothing else to do (no input, drawing or messages pending). */
internal suspend fun awaitMainThreadIdle() = suspendCancellableCoroutine { cont ->
    android.os.Looper.getMainLooper().queue.addIdleHandler {
        if (cont.isActive) cont.resume(Unit)
        false
    }
}
