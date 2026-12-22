package app.mosalsalat.data

import app.mosalsalat.MainActivity
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.content.Intent
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.coroutines.resume
import kotlin.random.Random

/*
 * Automatic phone <-> TV sync of My List, progress, ratings and reminders over the
 * home Wi-Fi. Nothing leaves the home network.
 *
 * The TV app announces itself on the network (DNS-SD "_mosalsalat._tcp") and shows a
 * 6-digit code in Settings. The phone finds it, asks for the code once, and from then
 * on syncs by itself whenever the app is opened: it sends its data, the TV merges it
 * with its own (main profile) and sends the result back, which the phone merges too.
 */

private const val SERVICE_TYPE = "_mosalsalat._tcp."
private const val TAG = "Sync"
private val syncJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

/**
 * Combines two copies of the user data. Later times win (progress, last watched,
 * My List vs. removals); sets are joined. For ratings and recent searches, [this] wins
 * on conflicts.
 */
fun UserData.mergedWith(other: UserData): UserData {
    fun <V> newer(a: Map<String, V>, b: Map<String, V>, time: (V) -> Long): Map<String, V> =
        (a.keys + b.keys).associateWith { k ->
            val x = a[k]
            val y = b[k]
            when {
                x == null -> y!!
                y == null -> x
                time(y) > time(x) -> y
                else -> x
            }
        }

    val removed = newer(removedFromList, other.removedFromList) { it }
    val added = newer(myList, other.myList) { it }
    return copy(
        myList = added.filter { (id, at) -> at > (removed[id] ?: 0L) },
        removedFromList = removed.filter { (id, at) -> at >= (added[id] ?: 0L) },
        lastWatched = newer(lastWatched, other.lastWatched) { it.at },
        progress = newer(progress, other.progress) { it.at },
        watched = watched + other.watched,
        seenCounts = (seenCounts.keys + other.seenCounts.keys).associateWith {
            maxOf(seenCounts[it] ?: 0, other.seenCounts[it] ?: 0)
        },
        notifiedCounts = (notifiedCounts.keys + other.notifiedCounts.keys).associateWith {
            maxOf(notifiedCounts[it] ?: 0, other.notifiedCounts[it] ?: 0)
        },
        ratings = other.ratings + ratings,
        reminders = reminders + other.reminders,
        comingReminders = comingReminders + other.comingReminders,
        lists = (lists.keys + other.lists.keys).associateWith { k ->
            val x = lists[k]
            val y = other.lists[k]
            if (x == null || (y != null && y.at > x.at)) y!! else x
        },
        recentSearches = (recentSearches + other.recentSearches).distinct().take(10),
        moments = newer(moments, other.moments) { it.at },
        speeds = newer(speeds, other.speeds) { it.at },
    )
}

/** TV side: answers sync requests from paired phones while the app runs. */
class SyncServer(context: Context, private val userData: UserDataRepository, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("sync_server", Context.MODE_PRIVATE)

    /** The code a phone enters once to pair. */
    val code: String = prefs.getString("code", null) ?: (100000 + Random.nextInt(900000)).toString().also {
        prefs.edit { putString("code", it) }
    }

    /** Identifies this TV on the network (stays the same between runs). */
    private val tvId: String = prefs.getString("id", null) ?: Random.nextLong().toULong().toString(36).also {
        prefs.edit { putString("id", it) }
    }

    private val _lastSync = MutableStateFlow(prefs.getLong("last", 0L))
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    private var socket: ServerSocket? = null
    private var job: Job? = null
    private var registration: NsdManager.RegistrationListener? = null
    private val busy = java.util.concurrent.Semaphore(MAX_CLIENTS)
    private val guard = Any()
    private var wrongCodes = 0
    private var lockedUntil = 0L
    private var lockMs = 60_000L

    fun start() {
        if (job != null) return
        val server = runCatching { ServerSocket(0) }.getOrNull() ?: return
        socket = server
        job = scope.launch(Dispatchers.IO) {
            while (isActive && !server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                // A few at a time: a phone makes one request at once; more is someone trying codes.
                if (!busy.tryAcquire()) { runCatching { client.close() }; continue }
                launch {
                    try { runCatching { handle(client) }.onFailure { Log.w(TAG, "sync request failed", it) } }
                    finally { busy.release() }
                }
            }
        }
        register(server.localPort)
    }

    fun stop() {
        registration?.let { l -> runCatching { (app.getSystemService(Context.NSD_SERVICE) as NsdManager).unregisterService(l) } }
        registration = null
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
    }

    private fun register(port: Int) {
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "Mosalsalat-$tvId-${Build.MODEL.take(20)}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "could not announce the TV on the network ($errorCode)")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { registration = listener }
    }

    private fun handle(client: Socket): Unit = client.use { s ->
        s.soTimeout = 15_000
        val req = readRequest(BufferedInputStream(s.getInputStream())) ?: return
        val out = s.getOutputStream()
        fun reply(code: Int, text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            out.write(("HTTP/1.1 $code X\r\nContent-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(bytes)
            out.flush()
        }
        val now = System.currentTimeMillis()
        // 5 wrong codes lock pairing for a minute, then twice as long each time (up to a day):
        // guessing the 6-digit code would take years. One lock for all connections together.
        val verdict = synchronized(guard) {
            when {
                now < lockedUntil -> 429
                !sameCode(req.headers["x-sync-code"], code) -> {
                    if (++wrongCodes >= 5) {
                        wrongCodes = 0
                        lockedUntil = now + lockMs
                        lockMs = (lockMs * 2).coerceAtMost(24 * 60 * 60_000L)
                    }
                    403
                }
                else -> { wrongCodes = 0; lockMs = 60_000L; 200 }
            }
        }
        if (verdict == 429) return reply(429, "\"too many wrong codes, wait a while\"")
        if (verdict == 403) return reply(403, "\"wrong code\"")
        when {
            req.method == "GET" && req.path == "/hello" -> reply(200, "\"ok\"")
            // "Play on TV": open this episode in the TV app, at the phone's position.
            req.method == "POST" && req.path == "/play" -> {
                val play = runCatching { syncJson.decodeFromString(PlayRequest.serializer(), req.body) }.getOrNull()
                    ?: return reply(400, "\"not a play request\"")
                if (play.start > 1) userData.saveProgress(play.series, play.video, play.start, play.duration)
                TvRemote.requestPlay(play)
                bringToFront {
                    putExtra(MainActivity.EXTRA_PLAY_SERIES, play.series)
                    putExtra(MainActivity.EXTRA_PLAY_VIDEO, play.video)
                }
                reply(200, "\"ok\"")
            }
            // A search typed on the phone: shown in the TV's search page.
            req.method == "POST" && req.path == "/search" -> {
                val text = runCatching { syncJson.decodeFromString(String.serializer(), req.body) }.getOrNull()?.trim()
                if (text.isNullOrEmpty() || text.length > TvRemote.MAX_SEARCH) return reply(400, "\"not a search\"")
                TvRemote.requestSearch(text)
                bringToFront {
                    action = Intent.ACTION_SEARCH
                    putExtra(android.app.SearchManager.QUERY, text)
                }
                reply(200, "\"ok\"")
            }
            // The phone remote.
            req.method == "POST" && req.path == "/remote" -> {
                val cmd = req.body.trim().trim('"')
                if (!TvRemote.isCommand(cmd)) return reply(400, "\"unknown command\"")
                TvRemote.send(cmd)
                reply(200, "\"ok\"")
            }
            req.method == "GET" && req.path == "/status" ->
                reply(200, TvRemote.status.value?.let { syncJson.encodeToString(RemoteStatus.serializer(), it) } ?: "null")
            req.method == "POST" && req.path == "/sync" -> {
                val phone = runCatching { syncJson.decodeFromString(UserData.serializer(), req.body) }.getOrNull()
                    ?: return reply(400, "\"not user data\"")
                val before = userData.data.value
                val merged = userData.mergeIntoMain(phone)
                Handoff.afterSync(before, merged)   // "continue from the phone" on the TV
                prefs.edit { putLong("last", now) }
                _lastSync.value = now
                reply(200, syncJson.encodeToString(UserData.serializer(), merged))
            }
            else -> reply(404, "\"not found\"")
        }
    }

    /** In the background, start the app (allowed for TV apps the user opened recently). */
    private fun bringToFront(extras: Intent.() -> Unit) {
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        runCatching {
            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(extras))
        }
    }
}

private const val MAX_CLIENTS = 4

/** Largest request accepted: a big watch history is a few hundred KB. */
private const val MAX_BODY = 4_000_000

/** Compares codes in constant time (how long it takes says nothing about how many digits matched). */
private fun sameCode(given: String?, expected: String): Boolean =
    given != null && java.security.MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())

private class HttpRequest(val method: String, val path: String, val headers: Map<String, String>, val body: String)

/** Reads one small HTTP request (bytes, so Content-Length matches Arabic text too). */
private fun readRequest(input: BufferedInputStream): HttpRequest? {
    fun line(): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8_000) return sb.toString()
            sb.append(b.toChar())
        }
    }
    val parts = (line() ?: return null).split(" ")
    if (parts.size < 2) return null
    val headers = mutableMapOf<String, String>()
    while (true) {
        val l = line() ?: break
        if (l.isEmpty()) break
        headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':', "").trim()
    }
    val length = headers["content-length"]?.toIntOrNull() ?: 0
    val body = if (length in 1..MAX_BODY) {
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buf, read, length - read)
            if (n < 0) break
            read += n
        }
        String(buf, 0, read, Charsets.UTF_8)
    } else ""
    return HttpRequest(parts[0], parts[1].substringBefore('?'), headers, body)
}

internal class LanResponse(val code: Int, val body: String) {
    val ok get() = code in 200..299
}

/**
 * One request to the TV app on the home network. A plain socket, not OkHttp: the app allows no
 * unencrypted web traffic (usesCleartextTraffic=false), and this TV-and-phone talk is the only
 * http:// it needs. It goes only to a TV found on this network, with the pairing code.
 */
internal fun lanRequest(tv: FoundTv, method: String, path: String, code: String, body: String? = null): LanResponse =
    Socket().use { s ->
        s.connect(InetSocketAddress(tv.host, tv.port), 4_000)
        s.soTimeout = 15_000
        val bytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val head = buildString {
            append("$method $path HTTP/1.1\r\n")
            append("Host: ${tv.host}:${tv.port}\r\n")
            append("X-Sync-Code: $code\r\n")
            if (body != null) append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
        }
        s.getOutputStream().apply { write(head.toByteArray(Charsets.UTF_8)); write(bytes); flush() }
        val input = BufferedInputStream(s.getInputStream())
        val all = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            all.write(buf, 0, n)
            if (all.size() > MAX_BODY + 16_384) error("answer too big")
        }
        val raw = all.toByteArray()
        // Headers end at the first blank line; the rest is the body (the TV closes after answering).
        var split = -1
        for (i in 0..raw.size - 4) {
            if (raw[i] == '\r'.code.toByte() && raw[i + 1] == '\n'.code.toByte() &&
                raw[i + 2] == '\r'.code.toByte() && raw[i + 3] == '\n'.code.toByte()) { split = i; break }
        }
        require(split > 0) { "no answer" }
        val status = String(raw, 0, split, Charsets.UTF_8).lineSequence().first().split(" ").getOrNull(1)?.toIntOrNull() ?: 0
        LanResponse(status, String(raw, split + 4, raw.size - split - 4, Charsets.UTF_8))
    }

/** A TV found on the network. */
data class FoundTv(val id: String, val name: String, val host: String, val port: Int)

/** Phone side: finds the TV, pairs once, and syncs. */
class SyncClient(context: Context, private val userData: UserDataRepository) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("sync_client", Context.MODE_PRIVATE)

    val pairedTvName: String? get() = prefs.getString("tv_name", null)
    private val pairedTvId: String? get() = prefs.getString("tv_id", null)
    private val pairedCode: String? get() = prefs.getString("code", null)

    private val _lastSync = MutableStateFlow(prefs.getLong("last", 0L))
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    /** Looks for TVs running the app on this network for up to [timeoutMs]. */
    suspend fun discover(timeoutMs: Long = 6_000): List<FoundTv> = withContext(Dispatchers.IO) {
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return@withContext emptyList()
        val services = mutableListOf<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceName.startsWith("Mosalsalat-")) synchronized(services) { services += serviceInfo }
            }
        }
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { return@withContext emptyList() }
        kotlinx.coroutines.delay(timeoutMs)
        runCatching { nsd.stopServiceDiscovery(listener) }
        val found = synchronized(services) { services.distinctBy { it.serviceName } }
        // Resolve one at a time (older Android allows only one resolve at once).
        found.mapNotNull { resolve(nsd, it) }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): FoundTv? = withTimeoutOrNull(4_000) {
        suspendCancellableCoroutine { cont ->
            runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val host = serviceInfo.host?.hostAddress
                        val parts = serviceInfo.serviceName.removePrefix("Mosalsalat-").split('-', limit = 2)
                        if (cont.isActive) {
                            cont.resume(host?.let { FoundTv(parts[0], parts.getOrElse(1) { "TV" }, it, serviceInfo.port) })
                        }
                    }
                })
            }.onFailure { if (cont.isActive) cont.resume(null) }
        }
    }

    /** Checks [code] with [tv] and remembers the pairing if it is right. */
    suspend fun pair(tv: FoundTv, code: String): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            lanRequest(tv, "GET", "/hello", code).ok
        }.getOrDefault(false)
        if (ok) prefs.edit { putString("tv_id", tv.id); putString("tv_name", tv.name); putString("code", code) }
        ok
    }

    fun unpair() = prefs.edit { clear() }

    /** Whether to offer pairing by itself (not declined in the last 30 days). */
    fun shouldOfferPairing(): Boolean = System.currentTimeMillis() - prefs.getLong("offer_declined", 0) > 30L * 86_400_000

    fun declinePairingOffer() = prefs.edit { putLong("offer_declined", System.currentTimeMillis()) }

    /** The paired TV's address on the network, found again when it stops answering. */
    @Volatile private var lastTv: FoundTv? = null

    private suspend fun pairedTv(fresh: Boolean = false): FoundTv? {
        val id = pairedTvId ?: return null
        if (!fresh) lastTv?.let { return it }
        return discover(3_000).firstOrNull { it.id == id }.also { lastTv = it }
    }

    /** One request to the paired TV (looked up again once if the old address fails). */
    private suspend fun <T> call(method: String, path: String, body: String? = null, read: (LanResponse) -> T?): T? = withContext(Dispatchers.IO) {
        val code = pairedCode ?: return@withContext null
        for (fresh in listOf(false, true)) {
            val tv = pairedTv(fresh) ?: continue
            val result = runCatching {
                lanRequest(tv, method, path, code, body).takeIf { it.ok }?.let(read)
            }.getOrNull()
            if (result != null) return@withContext result
        }
        null
    }

    /** Opens this episode in the TV app at [startSeconds]. Returns whether the TV took it. */
    suspend fun playOnTv(seriesId: String, videoId: String, startSeconds: Int, durationSeconds: Int): Boolean =
        call("POST", "/play",
            syncJson.encodeToString(PlayRequest.serializer(), PlayRequest(seriesId, videoId, startSeconds, durationSeconds)),
        ) { true } ?: false

    /** A remote button (TvRemote.TOGGLE, ...). */
    suspend fun remote(command: String): Boolean =
        call("POST", "/remote", "\"$command\"") { true } ?: false

    /** Shows a search on the TV; false when it can't be reached or its app is too old for this. */
    suspend fun search(text: String): Boolean =
        call("POST", "/search", syncJson.encodeToString(String.serializer(), text.trim().take(TvRemote.MAX_SEARCH))) { true } ?: false

    /** What the TV is playing (null: nothing, or the TV can't be reached). */
    suspend fun status(): RemoteStatus? =
        call("GET", "/status") { resp ->
            resp.body.takeIf { it.isNotEmpty() && it != "null" }?.let {
                runCatching { syncJson.decodeFromString(RemoteStatus.serializer(), it) }.getOrNull()
            }
        }

    /** Syncs with the paired TV if it can be found; returns whether it worked. */
    suspend fun sync(): Boolean = withContext(Dispatchers.IO) {
        pairedTvId ?: return@withContext false
        val code = pairedCode ?: return@withContext false
        val tv = pairedTv(fresh = true) ?: return@withContext false
        runCatching {
            val body = syncJson.encodeToString(UserData.serializer(), userData.data.value)
            lanRequest(tv, "POST", "/sync", code, body).let { resp ->
                if (!resp.ok) return@runCatching false
                val merged = syncJson.decodeFromString(UserData.serializer(), resp.body)
                val before = userData.data.value
                userData.update { it.mergedWith(merged) }
                Handoff.afterSync(before, userData.data.value)   // "continue from the TV" on the phone
                val now = System.currentTimeMillis()
                prefs.edit { putLong("last", now) }
                _lastSync.value = now
                true
            }
        }.onFailure { Log.w(TAG, "sync failed", it) }.getOrDefault(false)
    }
}
