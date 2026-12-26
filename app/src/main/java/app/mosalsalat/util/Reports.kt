package app.mosalsalat.util

import androidx.core.net.toUri
import app.mosalsalat.ui.player.WebEngine
import android.content.Context
import android.content.Intent
import android.os.Build
import app.mosalsalat.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash reports that stay on the device: when the app crashes, the error is saved to a
 * file, and on the next start the app offers to send it (through the share sheet or as a
 * GitHub issue). Nothing is sent by itself; there is no tracking.
 */
object CrashLog {
    private const val FILE = "last-crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                File(app.filesDir, FILE).writeText(
                    deviceInfo() + "\nThread: ${thread.name}\n" +
                        "Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}\n\n" +
                        compact(trace).take(12_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * Freezes ("app not responding"): a watcher thread asks the main thread to answer every
     * second; when it hasn't for [FREEZE_MS], what the main thread is doing is saved like a
     * crash report (one per start, and never over a real crash), so it can be sent from the
     * next start. Off in debug builds (emulators in tests are slow on purpose-built software
     * graphics) and while a debugger is attached.
     */
    fun watchFreezes(context: Context) {
        if (app.mosalsalat.BuildConfig.DEBUG) return
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val lifecycle = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle
        started = android.os.SystemClock.elapsedRealtime()
        Thread({
            while (true) {
                val answered = java.util.concurrent.atomic.AtomicBoolean(false)
                val ping = Runnable { answered.set(true) }
                main.post(ping)
                val t0 = android.os.SystemClock.elapsedRealtime()
                runCatching { Thread.sleep(FREEZE_MS) }
                val slept = android.os.SystemClock.elapsedRealtime() - t0
                val frozen = !answered.get() &&
                    slept < FREEZE_MS + 1_000 &&   // longer: the whole app was paused by Android, not stuck
                    lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                    !android.os.Debug.isDebuggerConnected() &&
                    !File(app.filesDir, FILE).exists()
                if (frozen) {
                    val mainThread = android.os.Looper.getMainLooper().thread
                    val first = mainThread.stackTrace
                    runCatching { Thread.sleep(2_000) }
                    val stillStuck = !answered.get()
                    val later = if (stillStuck) mainThread.stackTrace else emptyArray()
                    runCatching { File(app.filesDir, FILE).writeText(freezeReport(app, first, stillStuck, later)) }
                    return@Thread   // one report per start
                }
                main.removeCallbacks(ping)
                runCatching { Thread.sleep(1_000) }
            }
        }, "freeze-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** The screen on show, set by the phone and TV navigation (for freeze reports). */
    @Volatile var screen: String = "start"

    /** What the video player was doing ("playing", "preview", or nothing), for freeze reports. */
    @Volatile var video: String = "none"

    @Volatile private var started = 0L

    /**
     * A freeze report short enough for a GitHub issue link (1,800 characters; 900 in the TV's QR code): what was
     * on screen first, then only the top of the main thread and the app's own lines, which
     * are what tell the freezes apart (Android's drawing and message-loop lines are the same
     * in every report).
     */
    internal fun freezeReport(
        app: Context,
        first: Array<StackTraceElement>,
        stillStuck: Boolean,
        later: Array<StackTraceElement>,
    ): String {
        val drawing = isStuckDrawing(first)
        val lightOn = drawing && isTv(app) && turnOnTvLight(app)
        return buildString {
            appendLine(deviceInfo())
            appendLine("Freeze: the app did not respond for ${FREEZE_MS / 1000} s" +
                if (stillStuck) " (still stuck 2 s later)" else " (then recovered)")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}")
            appendLine("Screen: $screen; video: $video; open for ${(android.os.SystemClock.elapsedRealtime() - started) / 60_000} min")
            appendLine("Memory: ${memoryLine(app)}; WebView: ${webViewLine(app)}, ${WebEngine.shared.state()}")
            if (drawing) appendLine("Waiting on: the graphics chip (drawing a frame)")
            if (lightOn) appendLine("Done: TV light mode turned on (no previews or moving artwork)")
            appendLine()
            append(compact("main thread:\n" + shortStack(first, top = 5)))
            if (stillStuck && !later.contentEquals(first)) {
                appendLine()
                append(compact("2 s later:\n" + shortStack(later, top = 6)))
            }
        }.take(12_000)
    }

    /** The first [top] lines, then the app's own lines further down (with a count of what was left out). */
    internal fun shortStack(stack: Array<StackTraceElement>, top: Int = 10, ownMax: Int = 12): String {
        val lines = stack.take(top).map { "\tat $it" }.toMutableList()
        val own = stack.drop(top).filter { it.className.startsWith("app.mosalsalat") }.take(ownMax)
        lines += own.map { "\tat $it" }
        val skipped = stack.size - top.coerceAtMost(stack.size) - own.size
        if (skipped > 0) lines += "\t… $skipped Android lines left out"
        return lines.joinToString("\n")
    }

    /** The main thread is waiting for the graphics thread to finish a frame. */
    internal fun isStuckDrawing(stack: Array<StackTraceElement>): Boolean =
        stack.take(4).any { it.className.endsWith("HardwareRenderer") || it.className.endsWith("ThreadedRenderer") }

    private fun isTv(context: Context): Boolean = runCatching {
        val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
        ui?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }.getOrDefault(false)

    /**
     * A TV whose graphics can't keep up gets light mode (no muted previews or moving artwork)
     * from the next start, unless the viewer chose light mode on or off themselves.
     */
    private fun turnOnTvLight(context: Context): Boolean {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.contains("tv_light")) return false
        return prefs.edit().putBoolean("tv_light", true).commit()
    }

    private fun memoryLine(context: Context): String = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        "${info.totalMem / (1024 * 1024)} MB, ${info.availMem / (1024 * 1024)} MB free" + if (info.lowMemory) ", low" else ""
    }.getOrDefault("?")

    private fun webViewLine(context: Context): String = runCatching {
        val pkg = androidx.webkit.WebViewCompat.getCurrentWebViewPackage(context) ?: return "none"
        "${pkg.packageName.substringAfterLast('.')} ${pkg.versionName}"
    }.getOrDefault("?")

    private const val FREEZE_MS = 5_000L

    /**
     * Release builds name every line "(r8-map-id-<64 hex>:12)"; the id is the same on each
     * line, so it is kept once at the top and lines become "(:12)". About three times more
     * of the trace then fits in a GitHub issue link. ("Read a crash report" on GitHub
     * turns the short names back into real ones.)
     */
    fun compact(trace: String): String {
        val id = Regex("r8-map-id-([0-9a-f]{12,})").find(trace)?.groupValues?.get(1) ?: return trace
        return "Map: ${id.take(16)}\n" + trace.replace(Regex("\\(r8-map-id-[0-9a-f]+:"), "(:").replace("\tat ", "  at ")
    }

    /** The saved report from the last crash, if there is one. */
    fun pending(context: Context): String? =
        File(context.filesDir, FILE).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}

object Reports {
    fun deviceInfo(): String =
        "App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /** A pre-filled "new issue" page on the project's GitHub (the body is shortened to fit a link). */
    fun issueUrl(title: String, body: String): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        return "${BuildConfig.REPO_URL}/issues/new?title=${enc(title)}&body=${enc(body.take(1_800))}"
    }

    fun openIssue(context: Context, title: String, body: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, (issueUrl(title, body)).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** The phone's share sheet (e-mail, messages, ...) with the report as text. */
    fun share(context: Context, subject: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private fun deviceInfo() = Reports.deviceInfo()

/** What can be wrong with a series in the catalog (shown as choices, sent as the issue title). */
val PROBLEM_REASONS = listOf(
    app.mosalsalat.R.string.problem_order,
    app.mosalsalat.R.string.problem_missing,
    app.mosalsalat.R.string.problem_not_series,
    app.mosalsalat.R.string.problem_unofficial,
    app.mosalsalat.R.string.problem_info,
    app.mosalsalat.R.string.problem_playback,
)

/** Issue title and body for a problem with [series]: enough to find and fix it in channels.yaml. */
fun problemReport(series: app.mosalsalat.core.Series, reason: String): Pair<String, String> {
    val title = "[${series.title}] $reason"
    val body = buildString {
        appendLine("**Problem:** $reason")
        appendLine("**Series:** ${series.title} (`${series.id}`)")
        appendLine("**Channel:** https://www.youtube.com/channel/${series.channelId}")
        series.seasons.forEach { s ->
            s.playlistId?.let { appendLine("**Season ${s.n}:** https://www.youtube.com/playlist?list=$it (${s.size} episodes)") }
        }
        appendLine()
        appendLine("Details: ")
        appendLine()
        appendLine("---")
        appendLine(Reports.deviceInfo())
        // (for the catalog: a maintainer adds lines such as "fix: title = …" and the catalog-fix label)
        append("<!-- fix: title = … | fix: country = SY | fix: hide_video = <link> | fix: merge = <series id> -->")
    }
    return title to body
}

/** Issue for one episode that is wrong (another episode, a clip, out of place), from the player. */
fun episodeProblemReport(series: app.mosalsalat.core.Series, ref: app.mosalsalat.core.EpisodeRef, reason: String): Pair<String, String> {
    val n = ref.episode.n.takeIf { it > 0 } ?: (ref.indexInSeason + 1)
    val title = "[${series.title}] S${ref.season.n} E$n: $reason"
    val body = buildString {
        appendLine("**Problem:** $reason")
        appendLine("**Series:** ${series.title} (`${series.id}`)")
        appendLine("**Episode:** season ${ref.season.n}, episode $n")
        appendLine("**Video:** https://www.youtube.com/watch?v=${ref.episode.v}")
        ref.season.playlistId?.let { appendLine("**Playlist:** https://www.youtube.com/playlist?list=$it") }
        appendLine()
        appendLine("Details: ")
        appendLine()
        appendLine("---")
        appendLine(Reports.deviceInfo())
        append("<!-- fix: hide_video = https://www.youtube.com/watch?v=${ref.episode.v} -->")
    }
    return title to body
}
