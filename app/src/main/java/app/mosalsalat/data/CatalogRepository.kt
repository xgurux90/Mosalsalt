package app.mosalsalat.data

import java.util.Collections
import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.mosalsalat.core.Catalog
import app.mosalsalat.core.CatalogDelta
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.EpisodeShard
import app.mosalsalat.core.Season
import app.mosalsalat.core.Series
import app.mosalsalat.core.withDelta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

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
 * The catalog, kept small in memory and quick to start:
 *
 * - the **series list** (catalog-index.cbor.gz, binary, no episodes; changes once a day),
 * - each series' **episodes**, from one of 256 small episode files, fetched when the
 *   series is opened (and for continue watching / My List at start) and kept on disk,
 * - the **changes since** the series list (catalog-delta.cbor.gz, a few KB, several
 *   times a day), with those series in full.
 *
 * Older ways still work: the whole catalog in one JSON file (other catalog URLs, or
 * before the new files exist) and the snapshot bundled in the APK for offline use.
 */
class CatalogRepository(
    private val context: Context,
    private val settings: Settings,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val indexFile = File(context.filesDir, "catalog-index.cbor")
    private val deltaFile = File(context.filesDir, "catalog-delta.cbor")
    private val shardDir = File(context.filesDir, "episodes")
    /** Older app versions: the whole catalog and its changes as JSON. */
    private val legacyFile = File(context.filesDir, "catalog.json")
    private val legacyDeltaFile = File(context.filesDir, "catalog-delta.json")

    @Volatile private var base: Catalog? = null
    @Volatile private var delta: CatalogDelta? = null
    private val loaded = ConcurrentHashMap<String, List<Season>>()
    // (ConcurrentHashMap.newKeySet needs Android 7; this works on 5 and 6 too.)
    private val shardsLoaded: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val mutex = Mutex()
    private val shardMutex = Mutex()
    private val _state = MutableStateFlow(CatalogState())

    /** Series whose episodes are loaded at start (continue watching, My List). Set by the app. */
    var wanted: () -> Collection<String> = { emptyList() }

    /** How long loading the catalog took at start (ms), for performance checks; -1 before. */
    @Volatile var startLoadMillis: Long = -1
        private set

    /** The whole catalog, whatever profile is open (background checks use it). */
    val fullState: StateFlow<CatalogState> = _state.asStateFlow()

    /** The open profile when it is a kids profile (what it may see), else null. */
    private val kidsProfile = MutableStateFlow<Profile?>(null)
    private var kidsCache: Triple<CatalogIndex, Profile, CatalogIndex>? = null

    /** A kids profile sees cartoons and children's programmes only (or the series a parent
     *  chose for it), on every screen. */
    fun setProfile(profile: Profile) { kidsProfile.value = profile.takeIf { it.kids } }

    private fun kidsIndex(full: CatalogIndex, profile: Profile): CatalogIndex {
        kidsCache?.takeIf { it.first === full && it.second == profile }?.let { return it.third }
        val kids = CatalogIndex(full.catalog.copy(series = full.catalog.series.filter { profile.sees(it) }),
            listKey = full.listKey to profile, previous = kidsCache?.third)
        kidsCache = Triple(full, profile, kids)
        return kids
    }

    /** What the screens show: the catalog, or its kids part for a kids profile. */
    val state: StateFlow<CatalogState> = combine(_state, kidsProfile) { s, kids ->
        if (kids != null && s.index != null) s.copy(index = kidsIndex(s.index, kids)) else s
    }.stateIn(scope, SharingStarted.Eagerly, CatalogState())

    fun start() {
        scope.launch(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            loadLocal()
            startLoadMillis = SystemClock.elapsedRealtime() - t0
            Log.i(TAG, "catalog loaded in $startLoadMillis ms")
            runCatching { ensureEpisodes(wanted()) }
            if (System.currentTimeMillis() - settings.catalogFetchedAt > STALE_AFTER_MS) refresh()
        }
    }

    // ---------------------------------------------------------------- local files

    private fun loadLocal() {
        val catalog = runCatching { if (indexFile.exists()) Catalog.parseCbor(indexFile.readBytes()) else null }.getOrNull()
            ?: runCatching { if (legacyFile.exists()) legacyFile.inputStream().buffered().use { Catalog.parse(it) } else null }.getOrNull()
            ?: runCatching { Catalog.parseCbor(asset("catalog-index.cbor.gz")) }.getOrNull()
            ?: runCatching { bundledCatalog() }.onFailure { Log.w(TAG, "no readable local catalog", it) }.getOrNull()
        if (catalog != null && _state.value.index == null) {
            base = catalog
            delta = readDelta()?.takeIf { it.base == catalog.generatedAt }
            publish(settings.catalogFetchedAt)
        }
    }

    private fun readDelta(): CatalogDelta? =
        runCatching { if (deltaFile.exists()) CatalogDelta.parseCbor(deltaFile.readBytes()) else null }.getOrNull()
            ?: runCatching {
                if (legacyDeltaFile.exists()) legacyDeltaFile.inputStream().buffered().use { CatalogDelta.parse(it) } else null
            }.getOrNull()

    /** The snapshot built into the APK (the whole catalog): compressed in newer builds, plain in older ones. */
    private fun bundledCatalog(): Catalog =
        runCatching { context.assets.open("catalog.json.gz") }.getOrNull()
            ?.let { GZIPInputStream(it.buffered()).buffered().use { s -> Catalog.parse(s) } }
            ?: context.assets.open("catalog.json").buffered().use { Catalog.parse(it) }

    /** Rebuilds what the screens show: series list + loaded episodes + today's changes. */
    /** Called (off the main thread) with each new series list, before the screens get it. */
    var onNewList: ((CatalogIndex) -> Unit)? = null

    private var keyBase: Catalog? = null
    private var keyDelta: CatalogDelta? = null
    private var listKey: Any = Any()

    private fun publish(updated: Long = _state.value.lastUpdated) {
        val b = base ?: return
        val merged = if (loaded.isEmpty()) b
        else b.copy(series = b.series.map { s -> loaded[s.id]?.let { s.copy(seasons = it) } ?: s })
        val current = delta?.let { merged.withDelta(it) } ?: merged
        // Loading episodes keeps the series list (and so its key): pages keep what they worked out.
        val newList = b !== keyBase || delta !== keyDelta
        if (newList) { keyBase = b; keyDelta = delta; listKey = Any() }
        val index = CatalogIndex(current, listKey, _state.value.index)
        if (newList) runCatching { onNewList?.invoke(index) }.onFailure { Log.w(TAG, "warm-up", it) }
        _state.update { it.copy(index = index, refreshing = false, error = null, lastUpdated = updated, progress = null) }
        // The search words, ready before the first search (in the background).
        if (newList) scope.launch(Dispatchers.Default) { runCatching { index.search } }
    }

    // ---------------------------------------------------------------- episodes on demand

    /** Loads the episodes of these series (their episode files, from disk or the network). */
    suspend fun ensureEpisodes(ids: Collection<String>) = withContext(Dispatchers.IO) {
        val b = base ?: return@withContext
        val byId = _state.value.index?.byId ?: return@withContext
        val shards = ids.mapNotNull { id -> byId[id]?.takeIf { !it.hasEpisodes }?.let { EpisodeShard.of(id) } }
            .toSet() - shardsLoaded
        if (shards.isEmpty()) return@withContext
        shardMutex.withLock {
            var changed = false
            for (shard in shards) {
                if (shard in shardsLoaded || base !== b) continue
                val data = runCatching { readShard(shard, b) }.onFailure { Log.w(TAG, "episodes $shard", it) }.getOrNull()
                    ?: continue
                loaded.putAll(data.series)
                shardsLoaded += shard
                changed = true
            }
            if (changed && base === b) publish()
        }
    }

    /** The series with its episodes loaded, or null if they can't be loaded now (offline). */
    suspend fun withEpisodes(id: String): Series? {
        ensureEpisodes(listOf(id))
        return _state.value.index?.byId?.get(id)?.takeIf { it.hasEpisodes }
    }

    private fun readShard(shard: String, b: Catalog): EpisodeShard? {
        val file = File(shardDir, "$shard.cbor")
        runCatching { if (file.exists()) EpisodeShard.parseCbor(file.readBytes()) else null }.getOrNull()
            ?.takeIf { it.base == b.generatedAt }?.let { return it }
        // The copy in the APK, when it belongs to the same series list (first start, offline).
        runCatching { EpisodeShard.parseCbor(asset("episodes/$shard.cbor.gz")) }.getOrNull()
            ?.takeIf { it.base == b.generatedAt }?.let { return it }
        val url = baseUrl()?.plus("episodes/$shard.cbor.gz") ?: return null
        val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            gunzipIfNeeded(resp.body?.bytes() ?: return null)
        }
        val data = EpisodeShard.parseCbor(bytes)
        if (data.base != b.generatedAt) {
            // A newer day's catalog is out: get its series list first; the screen asks again after.
            scope.launch { refresh(force = true) }
            return null
        }
        shardDir.mkdirs()
        writeAtomically(file, bytes)
        return data
    }

    // ---------------------------------------------------------------- people

    private val peopleDir = File(context.filesDir, "people")
    private val peopleShards = ConcurrentHashMap<String, app.mosalsalat.core.PeopleShard>()

    /**
     * About an actor or director (biography, birth, ...): their people file is downloaded
     * when their page is first opened and kept for a week. Null when nothing is known or
     * offline without a saved copy.
     */
    suspend fun personInfo(name: String): app.mosalsalat.core.PersonInfo? = withContext(Dispatchers.IO) {
        val shard = app.mosalsalat.core.PeopleShard.of(name)
        peopleShards[shard]?.let { return@withContext it.people[name] }
        val file = File(peopleDir, "$shard.cbor")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < PEOPLE_KEEP_MS
        fun saved() = runCatching { app.mosalsalat.core.PeopleShard.parseCbor(file.readBytes()) }.getOrNull()
        val data = (if (fresh) saved() else null) ?: runCatching {
            val url = baseUrl()?.plus("people/$shard.cbor.gz") ?: error("no catalog branch")
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                when {
                    resp.code == 404 -> app.mosalsalat.core.PeopleShard()   // nobody in this file yet
                    !resp.isSuccessful -> error("HTTP ${resp.code}")
                    else -> {
                        val bytes = gunzipIfNeeded(resp.body?.bytes() ?: error("empty"))
                        app.mosalsalat.core.PeopleShard.parseCbor(bytes).also {
                            peopleDir.mkdirs()
                            writeAtomically(file, bytes)
                        }
                    }
                }
            }
        }.onFailure { Log.w(TAG, "people $shard", it) }.getOrNull() ?: saved() ?: return@withContext null
        peopleShards[shard] = data
        data.people[name]
    }

    // ---------------------------------------------------------------- refresh

    /** Next to the catalog URL (the catalog branch); null for other URLs (whole-catalog JSON only). */
    private fun baseUrl(): String? = settings.catalogUrl.takeIf { it.endsWith("/catalog.json") }?.removeSuffix("catalog.json")

    suspend fun refresh(force: Boolean = false): RefreshOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.update { it.copy(refreshing = true, error = null) }
            try {
                if (baseUrl() != null) {
                    // 1. Today's changes (a few KB), 2. the series list (once a day).
                    if (!force) runCatching { refreshDelta() }.onFailure { Log.w(TAG, "delta update failed", it) }
                        .getOrNull()?.let { return@withLock it }
                    runCatching { refreshIndex() }.onFailure { Log.w(TAG, "series list update failed", it) }
                        .getOrNull()?.let { return@withLock it }
                }
                refreshLegacy()
            } catch (e: Exception) {
                Log.w(TAG, "refresh failed", e)
                _state.update { it.copy(refreshing = false, progress = null, error = e.message ?: e.javaClass.simpleName) }
                RefreshOutcome.FAILED
            }
        }
    }

    fun refreshAsync() {
        scope.launch { refresh() }
    }

    /** The changes since our series list. Null when the series list itself is out of date. */
    private fun refreshDelta(): RefreshOutcome? {
        val b = base ?: return null
        val builder = Request.Builder().url(baseUrl() + "catalog-delta.cbor.gz")
        settings.deltaEtag?.takeIf { deltaFile.exists() && delta != null }?.let { builder.header("If-None-Match", it) }
        http.newCall(builder.build()).execute().use { resp ->
            val now = System.currentTimeMillis()
            if (resp.code == 304) {
                settings.catalogFetchedAt = now
                _state.update { it.copy(refreshing = false, lastUpdated = now) }
                return RefreshOutcome.UNCHANGED
            }
            if (!resp.isSuccessful) return null
            val bytes = gunzipIfNeeded(resp.body?.bytes() ?: return null)
            val d = CatalogDelta.parseCbor(bytes)
            if (d.base != b.generatedAt) return null   // a new day's series list is out
            writeAtomically(deltaFile, bytes)
            settings.deltaEtag = resp.header("ETag")
            settings.catalogFetchedAt = now
            delta = d
            publish(now)
            return RefreshOutcome.UPDATED
        }
    }

    /** The series list. Null when it isn't published (then the whole-catalog JSON is used). */
    private suspend fun refreshIndex(): RefreshOutcome? {
        val builder = Request.Builder().url(baseUrl() + "catalog-index.cbor.gz")
        settings.indexEtag?.takeIf { indexFile.exists() && base != null }?.let { builder.header("If-None-Match", it) }
        val bytes = http.newCall(builder.build()).execute().use { resp ->
            val now = System.currentTimeMillis()
            if (resp.code == 304) {
                settings.catalogFetchedAt = now
                _state.update { it.copy(refreshing = false, lastUpdated = now) }
                return RefreshOutcome.UNCHANGED
            }
            if (!resp.isSuccessful) return null
            settings.indexEtag = resp.header("ETag")
            gunzipIfNeeded(readWithProgress(resp))
        }
        val catalog = Catalog.parseCbor(bytes)
        writeAtomically(indexFile, bytes)
        val now = System.currentTimeMillis()
        settings.catalogFetchedAt = now
        // A new day's series list: yesterday's episode files and changes no longer apply.
        base = catalog
        delta = null
        loaded.clear()
        shardsLoaded.clear()
        shardDir.listFiles()?.forEach { it.delete() }
        deltaFile.delete()
        settings.deltaEtag = null
        legacyFile.delete()
        legacyDeltaFile.delete()
        publish(now)
        runCatching { refreshDelta() }
        runCatching { ensureEpisodes(wanted()) }
        return RefreshOutcome.UPDATED
    }

    /** The whole catalog as one JSON file (other catalog URLs, or before the split files exist). */
    private fun refreshLegacy(): RefreshOutcome {
        val url = settings.catalogUrl
        val urls = if (url.endsWith(".json")) listOf("$url.gz", url) else listOf(url)
        var resp = http.newCall(legacyRequest(urls[0])).execute()
        if (resp.code == 404 && urls.size > 1) {
            resp.close()
            resp = http.newCall(legacyRequest(urls[1])).execute()
        }
        return resp.use {
            val now = System.currentTimeMillis()
            when {
                resp.code == 304 -> {
                    settings.catalogFetchedAt = now
                    _state.update { it.copy(refreshing = false, lastUpdated = now) }
                    RefreshOutcome.UNCHANGED
                }
                resp.isSuccessful -> {
                    val bytes = gunzipIfNeeded(readWithProgress(resp))
                    val catalog = Catalog.parse(bytes.inputStream())
                    writeAtomically(legacyFile, bytes)
                    settings.catalogEtag = resp.header("ETag")
                    settings.catalogFetchedAt = now
                    base = catalog
                    delta = null
                    loaded.clear()
                    shardsLoaded.clear()
                    publish(now)
                    RefreshOutcome.UPDATED
                }
                resp.code == 404 -> throw IOException(
                    "HTTP 404 — the catalog was not found. It appears after the catalog job's first run.")
                else -> throw IOException("HTTP ${resp.code}")
            }
        }
    }

    private fun legacyRequest(url: String): Request {
        val builder = Request.Builder().url(url)
        if (legacyFile.exists() && _state.value.index != null) settings.catalogEtag?.let { builder.header("If-None-Match", it) }
        return builder.build()
    }

    // ---------------------------------------------------------------- helpers

    private fun readWithProgress(resp: Response): ByteArray {
        val body = resp.body ?: throw IOException("empty response")
        val out = ByteArrayOutputStream(body.contentLength().coerceIn(1024, 32L * 1024 * 1024).toInt())
        BufferedInputStream(ProgressStream(body.byteStream(), body.contentLength()) { p ->
            _state.update { it.copy(progress = p) }
        }).use { it.copyTo(out) }
        return out.toByteArray()
    }

    /** A file bundled in the APK, unzipped. */
    private fun asset(name: String): ByteArray = gunzipIfNeeded(context.assets.open(name).use { it.readBytes() })

    private fun gunzipIfNeeded(bytes: ByteArray): ByteArray =
        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(bytes.inputStream()).readBytes()
        else bytes

    private fun writeAtomically(file: File, bytes: ByteArray) {
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private companion object {
        const val TAG = "CatalogRepository"
        const val STALE_AFTER_MS = 3L * 60 * 60 * 1000
        const val PEOPLE_KEEP_MS = 7L * 24 * 60 * 60 * 1000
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
