package app.mosalsalat.data

import java.io.InputStream
import java.io.FilterInputStream
import android.content.Context
import android.util.Log
import app.mosalsalat.core.Catalog
import app.mosalsalat.core.CatalogIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.io.IOException

data class CatalogState(
    val index: CatalogIndex? = null,
    val refreshing: Boolean = false,
    val error: String? = null,
    val lastUpdated: Long = 0,
    /** Download progress 0..1 while fetching (null when unknown / not downloading). */
    val progress: Float? = null,
)

enum class RefreshOutcome { UPDATED, UNCHANGED, FAILED }

/**
 * Loads the catalog from (in order) the last downloaded copy, the snapshot bundled
 * in the APK, and refreshes it from the network.
 */
class CatalogRepository(
    private val context: Context,
    private val settings: Settings,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val file = File(context.filesDir, "catalog.json")
    private val mutex = Mutex()
    private val _state = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = _state.asStateFlow()

    fun start() {
        scope.launch(Dispatchers.IO) {
            loadLocal()
            if (System.currentTimeMillis() - settings.catalogFetchedAt > STALE_AFTER_MS) refresh()
        }
    }

    private fun loadLocal() {
        // Stream-parse: the catalog is large (15+ MB), so never hold it as one string.
        val catalog = (if (file.exists()) runCatching { file.inputStream().buffered().use { Catalog.parse(it) } }.getOrNull() else null)
            ?: runCatching { bundledCatalog() }
                .onFailure { Log.w(TAG, "no readable local catalog", it) }
                .getOrNull()
        if (catalog != null && _state.value.index == null) {
            _state.update { it.copy(index = CatalogIndex(catalog), lastUpdated = settings.catalogFetchedAt) }
        }
    }

    /** The snapshot built into the APK: compressed in newer builds, plain in older ones. */
    private fun bundledCatalog(): Catalog =
        runCatching { context.assets.open("catalog.json.gz") }.getOrNull()
            ?.let { GZIPInputStream(it.buffered()).buffered().use { s -> Catalog.parse(s) } }
            ?: context.assets.open("catalog.json").buffered().use { Catalog.parse(it) }

    suspend fun refresh(): RefreshOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.update { it.copy(refreshing = true, error = null) }
            try {
                // The compressed copy is ~5x smaller; fall back to the plain file if it isn't there.
                val url = settings.catalogUrl
                val urls = if (url.endsWith(".json")) listOf("$url.gz", url) else listOf(url)
                var call = request(urls[0])
                var resp = http.newCall(call).execute()
                if (resp.code == 404 && urls.size > 1) {
                    resp.close()
                    call = request(urls[1])
                    resp = http.newCall(call).execute()
                }
                resp.use {
                    val now = System.currentTimeMillis()
                    when {
                        resp.code == 304 -> {
                            settings.catalogFetchedAt = now
                            _state.update { it.copy(refreshing = false, lastUpdated = now) }
                            RefreshOutcome.UNCHANGED
                        }
                        resp.isSuccessful -> {
                            val body = resp.body ?: throw IOException("empty response")
                            // Download to a temporary file, check it parses, then replace the old copy.
                            val tmp = File(file.path + ".tmp")
                            val total = body.contentLength()
                            tmp.outputStream().use { out ->
                                val input = BufferedInputStream(ProgressStream(body.byteStream(), total) { p ->
                                    _state.update { it.copy(progress = p) }
                                })
                                input.mark(2)
                                val gzip = input.read() == 0x1f && input.read() == 0x8b
                                input.reset()
                                (if (gzip) GZIPInputStream(input) else input).use { it.copyTo(out) }
                            }
                            val catalog = tmp.inputStream().buffered().use { Catalog.parse(it) }
                            if (!tmp.renameTo(file)) {
                                tmp.copyTo(file, overwrite = true)
                                tmp.delete()
                            }
                            settings.catalogEtag = resp.header("ETag")
                            settings.catalogFetchedAt = now
                            _state.update { CatalogState(CatalogIndex(catalog), false, null, now, null) }
                            RefreshOutcome.UPDATED
                        }
                        resp.code == 404 -> throw IOException(
                            "HTTP 404 — the catalog was not found. It appears after the catalog job's first run.")
                        else -> throw IOException("HTTP ${resp.code}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "refresh failed", e)
                _state.update { it.copy(refreshing = false, progress = null, error = e.message ?: e.javaClass.simpleName) }
                RefreshOutcome.FAILED
            }
        }
    }

    private fun request(url: String): Request {
        val builder = Request.Builder().url(url)
        if (file.exists() && _state.value.index != null) {
            settings.catalogEtag?.let { builder.header("If-None-Match", it) }
        }
        return builder.build()
    }

        fun refreshAsync() {
        scope.launch { refresh() }
    }

    private companion object {
        const val TAG = "CatalogRepository"
        const val STALE_AFTER_MS = 3L * 60 * 60 * 1000
    }
}

/** Counts bytes as they are read and reports the share done (about every 1%). */
private class ProgressStream(
    input: InputStream,
    private val total: Long,
    private val onProgress: (Float) -> Unit,
) : FilterInputStream(input) {
    private var read = 0L
    private var lastReported = -1

    private fun count(n: Int) {
        if (n <= 0 || total <= 0) return
        read += n
        val pct = (read * 100 / total).toInt().coerceIn(0, 100)
        if (pct != lastReported) {
            lastReported = pct
            onProgress(pct / 100f)
        }
    }

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { count(it) }
}
