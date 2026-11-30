package app.mosalsalat.data

import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.net.ConnectivityManager
import android.content.Context
import android.util.Log
import app.mosalsalat.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.random.Random

/**
 * A tiny web page the TV serves on the home network while "Link with phone" is open.
 * From the phone's browser you can paste the GitHub token, send your phone's watch
 * progress to the TV, or download the TV's progress. Every request needs the 6-digit
 * code shown on the TV (it is part of the QR code).
 */
class PairingServer(
    private val context: Context,
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    val pin: String = (100000 + Random.nextInt(900000)).toString()

    /** What the phone just sent ("token" / "backup"), so the TV can say so on screen. */
    private val _received = MutableStateFlow<String?>(null)
    val received: StateFlow<String?> = _received.asStateFlow()
    private var server: ServerSocket? = null
    private var job: Job? = null

    /** Starts listening; returns the address to open on the phone, or null without a network. */
    fun start(port: Int = 8765): String? {
        val ip = localIpv4() ?: return null
        stop()
        val socket = runCatching { ServerSocket(port) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return null
        server = socket
        job = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { runCatching { handle(client) }.onFailure { Log.w(TAG, "request failed", it) } }
            }
        }
        return "http://$ip:${socket.localPort}/?pin=$pin"
    }

    fun stop() {
        job?.cancel()
        runCatching { server?.close() }
        server = null
    }

    private fun handle(client: Socket) = client.use { s ->
        s.soTimeout = 15_000
        // Read bytes, not characters: Content-Length counts bytes, and Arabic text
        // (e.g. recent searches in a backup) takes more bytes than characters.
        val input = BufferedInputStream(s.getInputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val target = parts[1]
        var length = 0
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            if (line.lowercase().startsWith("content-length:")) length = line.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        val body = if (length in 1..5_000_000) {
            val buf = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(buf, read, length - read)
                if (n < 0) break
                read += n
            }
            String(buf, 0, read, Charsets.UTF_8)
        } else ""
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').mapNotNull {
            val k = it.substringBefore('=', "")
            if (k.isEmpty()) null else k to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }.toMap()
        val out = s.getOutputStream()
        fun reply(code: Int, type: String, text: String, extra: String = "") {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val status = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; else -> "Not Found" }
            out.write(("HTTP/1.1 $code $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n${extra}Connection: close\r\n\r\n").toByteArray())
            out.write(bytes)
            out.flush()
        }
        if (query["pin"] != pin) {
            reply(403, "text/plain", "Wrong or missing code. Scan the QR code on the TV again.")
            return
        }
        when {
            method == "GET" && path == "/" -> reply(200, "text/html", page())
            method == "GET" && path == "/backup" -> reply(200, "application/json", container.userData.exportJson(),
                "Content-Disposition: attachment; filename=\"mosalsalat-tv-backup.json\"\r\n")
            method == "POST" && path == "/token" -> {
                val token = body.trim()
                if (token.length < 20 || token.any { it.isWhitespace() }) {
                    reply(400, "text/plain", "This doesn't look like a GitHub token. Copy it again from the phone's Settings.")
                } else {
                    container.settings.githubToken = token
                    container.settings.catalogEtag = null
                    container.catalog.refreshAsync()
                    _received.value = "token"
                    reply(200, "text/plain", "OK")
                }
            }
            method == "POST" && path == "/backup" -> {
                val ok = container.userData.importJson(body)
                if (ok) _received.value = "backup"
                reply(if (ok) 200 else 400, "text/plain", if (ok) "OK" else "Not a Mosalsalat backup file")
            }
            else -> reply(404, "text/plain", "Not found")
        }
    }

    /** One header line (ASCII), without the line break; null at end of stream. */
    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8_000) return sb.toString()
            sb.append(b.toChar())
        }
    }

    private fun page(): String {
        val count = container.catalog.state.value.index?.catalog?.series?.size ?: 0
        return """
<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>مسلسلات — ربط التلفاز</title>
<style>
body{font-family:system-ui,sans-serif;background:#0d0e12;color:#e8e6e3;margin:0;padding:20px;max-width:560px}
h1{color:#e2a63b;font-size:22px} h2{font-size:17px;margin-top:28px}
textarea,input[type=file]{width:100%;box-sizing:border-box;background:#20232b;color:#e8e6e3;border:1px solid #4a4d57;border-radius:10px;padding:10px;font-size:15px}
button,a.btn{display:inline-block;margin-top:10px;background:#e2a63b;color:#1e1300;border:0;border-radius:22px;padding:11px 20px;font-size:15px;text-decoration:none}
p{color:#b9b5ae;font-size:14px;line-height:1.5} .ok{color:#3bb3a9}
</style></head><body>
<h1>📺 مسلسلات — ربط الهاتف بالتلفاز</h1>
<p>الكتالوج على التلفاز: $count عنوان.</p>
<h2>1. رمز GitHub</h2>
<p>الصق نفس الرمز الموجود في إعدادات التطبيق على هاتفك (يبدأ بـ github_pat_).</p>
<textarea id="t" rows="3" placeholder="github_pat_..."></textarea>
<button onclick="send('/token', document.getElementById('t').value, 's1')">إرسال إلى التلفاز</button> <span id="s1"></span>
<h2>2. نقل تقدّم المشاهدة من الهاتف</h2>
<p>في تطبيق الهاتف: الإعدادات ← النسخ الاحتياطي ← تصدير نسخة. ثم اختر الملف هنا.</p>
<input type="file" id="f" accept=".json,application/json">
<button onclick="upload()">إرسال إلى التلفاز</button> <span id="s2"></span>
<h2>3. نقل تقدّم المشاهدة من التلفاز إلى الهاتف</h2>
<p>نزّل الملف ثم في تطبيق الهاتف: الإعدادات ← النسخ الاحتياطي ← استعادة نسخة.</p>
<a class="btn" href="/backup?pin=$pin">تنزيل نسخة التلفاز</a>
<script>
function send(path, body, id){fetch(path+'?pin=$pin',{method:'POST',body:body}).then(r=>r.text().then(t=>{
 document.getElementById(id).innerHTML = r.ok ? '<span class=ok>✓ تم</span>' : t;}))}
function upload(){const f=document.getElementById('f').files[0]; if(!f) return; f.text().then(t=>send('/backup', t, 's2'))}
</script></body></html>"""
    }

    /**
     * The TV's address on the home network. Prefer the active Wi-Fi / Ethernet
     * connection: TVs also have hidden interfaces (e.g. Wi-Fi Direct "p2p0" with
     * 192.168.49.x for screen mirroring) that the phone can't reach.
     */
    private fun localIpv4(): String? {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.getLinkProperties(cm.activeNetwork)?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()?.let { return it }
        return runCatching {
            val skip = listOf("p2p", "dummy", "tun", "rmnet", "docker", "veth", "ap")
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual && skip.none { s -> it.name.startsWith(s) } }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }

    private companion object {
        const val TAG = "PairingServer"
    }
}
