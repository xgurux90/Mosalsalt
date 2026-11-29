package app.mosalsalat.data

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
import java.io.File
import java.io.IOException

data class CatalogState(
    val index: CatalogIndex? = null,
    val refreshing: Boolean = false,
    val error: String? = null,
    val lastUpdated: Long = 0,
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
            ?: runCatching { context.assets.open("catalog.json").buffered().use { Catalog.parse(it) } }
                .onFailure { Log.w(TAG, "no readable local catalog", it) }
                .getOrNull()
        if (catalog != null && _state.value.index == null) {
            _state.update { it.copy(index = CatalogIndex(catalog), lastUpdated = settings.catalogFetchedAt) }
        }
    }

    suspend fun refresh(): RefreshOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.update { it.copy(refreshing = true, error = null) }
            try {
                val builder = Request.Builder().url(settings.catalogUrl)
                settings.githubToken.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "token $it") }
                if (file.exists() && _state.value.index != null) {
                    settings.catalogEtag?.let { builder.header("If-None-Match", it) }
                }
                http.newCall(builder.build()).execute().use { resp ->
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
                            tmp.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
                            val catalog = tmp.inputStream().buffered().use { Catalog.parse(it) }
                            if (!tmp.renameTo(file)) {
                                tmp.copyTo(file, overwrite = true)
                                tmp.delete()
                            }
                            settings.catalogEtag = resp.header("ETag")
                            settings.catalogFetchedAt = now
                            _state.update { CatalogState(CatalogIndex(catalog), false, null, now) }
                            RefreshOutcome.UPDATED
                        }
                        resp.code == 404 -> throw IOException(
                            "HTTP 404 — the catalog was not found. If the repository is private add a GitHub token in Settings.")
                        else -> throw IOException("HTTP ${resp.code}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "refresh failed", e)
                _state.update { it.copy(refreshing = false, error = e.message ?: e.javaClass.simpleName) }
                RefreshOutcome.FAILED
            }
        }
    }

    fun refreshAsync() {
        scope.launch { refresh() }
    }

    private companion object {
        const val TAG = "CatalogRepository"
        const val STALE_AFTER_MS = 3L * 60 * 60 * 1000
    }
}
