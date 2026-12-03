package app.mosalsalat.data

import androidx.core.content.edit
import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.Log
import androidx.core.content.FileProvider
import app.mosalsalat.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** A newer version published on the project's GitHub Releases page. */
data class AppUpdate(val version: String, val code: Int, val notes: String, val apkUrl: String, val size: Long)

/**
 * Updates without visiting GitHub: checks the latest release (about twice a day, or on
 * request), downloads its APK and hands it to Android's installer. Only full releases
 * of the main branch count, not test builds.
 */
class Updater(context: Context, private val http: OkHttpClient) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val api = BuildConfig.REPO_URL.replace("https://github.com/", "https://api.github.com/repos/") + "/releases/latest"

    private val _available = MutableStateFlow<AppUpdate?>(null)
    val available: StateFlow<AppUpdate?> = _available.asStateFlow()

    /** Download progress 0..1 while downloading, else null. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    /** Whether the "update available" message should be on screen. */
    private val _dialog = MutableStateFlow(false)
    val dialog: StateFlow<Boolean> = _dialog.asStateFlow()

    fun closeDialog() {
        _available.value?.let { dismissedCode = it.code }
        _dialog.value = false
    }

    /** The version whose "update available" message was closed (it isn't shown again by itself). */
    var dismissedCode: Int
        get() = prefs.getInt("dismissed", 0)
        set(v) = prefs.edit { putInt("dismissed", v) }

    /** Returns the newer release, or null when this is the latest (or GitHub can't be reached). */
    suspend fun check(force: Boolean = false): AppUpdate? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("checked", 0) < CHECK_EVERY_MS) return@withContext _available.value
        runCatching {
            http.newCall(Request.Builder().url(api).header("Accept", "application/vnd.github+json").build())
                .execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    parseRelease(resp.body?.string().orEmpty())
                }
        }.onFailure { Log.w(TAG, "update check failed", it) }.getOrNull().also { update ->
            prefs.edit { putLong("checked", now) }
            _available.value = update?.takeIf { it.code > BuildConfig.VERSION_CODE }
            // Shown by itself once per version; always after "Check for updates".
            _dialog.value = _available.value?.let { force || it.code != dismissedCode } ?: false
        }
        _available.value
    }

    /** Downloads the APK (with progress) and opens Android's installer for it. */
    suspend fun downloadAndInstall(update: AppUpdate): Boolean = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Mosalsalat-${update.version}.apk")
        // Only this app's own GitHub releases, and nothing bigger than an APK could be.
        if (!update.apkUrl.startsWith(BuildConfig.REPO_URL + "/releases/download/")) {
            Log.w(TAG, "update link is not one of this app's releases: ${update.apkUrl}")
            return@withContext false
        }
        val ok = runCatching {
            http.newCall(Request.Builder().url(update.apkUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val body = resp.body ?: return@runCatching false
                val total = body.contentLength().takeIf { it > 0 } ?: update.size
                file.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (done > MAX_APK_BYTES) return@runCatching false
                            if (total > 0) _progress.value = (done.toFloat() / total).coerceIn(0f, 1f)
                        }
                    }
                }
                true
            }
        }.onFailure { Log.w(TAG, "update download failed", it) }.getOrDefault(false)
        _progress.value = null
        if (ok) withContext(Dispatchers.Main) { install(file) }
        ok
    }

    private fun install(file: File) {
        // Android 8+: the app must be allowed to install apps; open that setting first if not.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            runCatching {
                app.startActivity(
                    Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, ("package:${app.packageName}").toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        runCatching {
            app.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { Log.w(TAG, "could not open the installer", it) }
    }

    companion object {
        /** False in F-Droid builds: F-Droid delivers the updates there. */
        val enabled: Boolean get() = BuildConfig.SELF_UPDATE
        private const val TAG = "Updater"
        private const val CHECK_EVERY_MS = 12L * 60 * 60 * 1000
        private const val MAX_APK_BYTES = 200L * 1024 * 1024

        /** Reads GitHub's "latest release" answer; the version code is the last number of the tag (v1.0.45 -> 45). */
        fun parseRelease(json: String): AppUpdate? {
            val obj = Json.parseToJsonElement(json).jsonObject
            val tag = obj["tag_name"]?.jsonPrimitive?.content ?: return null
            val code = tag.substringAfterLast('.').toIntOrNull() ?: return null
            val apk = obj["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true } ?: return null
            return AppUpdate(
                version = tag.removePrefix("v"),
                code = code,
                notes = releaseNotes(obj),
                apkUrl = apk["browser_download_url"]?.jsonPrimitive?.content ?: return null,
                size = apk["size"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }

        /** The "what's new" part of the release text, without the install instructions and build line. */
        private fun releaseNotes(obj: JsonObject): String =
            (obj["body"]?.jsonPrimitive?.content ?: "").lines()
                .filterNot { it.startsWith("Install on") || it.startsWith("\"Install unknown") || it.startsWith("Built from") }
                .joinToString("\n")
                .replace(Regex("\\*\\*Full Changelog\\*\\*.*"), "")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
    }
}
