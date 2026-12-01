package app.mosalsalat

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.ui.tv.isTelevision
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Performance numbers on the emulator, written to the log with the tag "PERF" (the CI
 * workflow adds them to the run's summary): catalog load time, time until the home screen
 * shows, and frame times while scrolling the home screen. They don't fail the build;
 * they show whether a change made things faster or slower.
 */
@RunWith(AndroidJUnit4::class)
class PerfTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext
    private val app get() = ctx.applicationContext as MosalsalatApp
    private val device get() = UiDevice.getInstance(instr)

    private fun report(name: String, value: Any) = Log.i("PERF", "${if (isTelevision(ctx)) "tv" else "phone"} $name: $value")

    private fun shell(cmd: String): String =
        instr.uiAutomation.executeShellCommand(cmd).let { pfd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
        }

    @Test fun startupAndScrolling() {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("dedication_shown", true)
            .putBoolean("setup_done", true).putBoolean("locale_init", true)
            .putBoolean("webview_checked", true).commit()
        ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putLong("checked", System.currentTimeMillis()).commit()

        val t0 = SystemClock.elapsedRealtime()
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(60_000) { app.container.catalog.state.value.index != null }
            rule.waitForIdle()
            report("home shown (ms)", SystemClock.elapsedRealtime() - t0)
            report("catalog load at start (ms)", app.container.catalog.startLoadMillis)
            report("series in catalog", app.container.catalog.state.value.index?.catalog?.series?.size ?: 0)
            val rt = Runtime.getRuntime()
            report("memory used (MB)", (rt.totalMemory() - rt.freeMemory()) / 1_000_000)

            // Scroll the home screen (touch on the phone, the remote on TV) and read the frame stats.
            shell("dumpsys gfxinfo ${ctx.packageName} reset")
            repeat(8) {
                if (isTelevision(ctx)) device.pressDPadDown()
                else device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 12)
                SystemClock.sleep(250)
            }
            repeat(8) {
                if (isTelevision(ctx)) device.pressDPadRight() else device.swipe(device.displayWidth / 2, device.displayHeight / 4,
                    device.displayWidth / 2, device.displayHeight * 3 / 4, 12)
                SystemClock.sleep(250)
            }
            rule.waitForIdle()
            val stats = shell("dumpsys gfxinfo ${ctx.packageName}")
            for (key in listOf("Total frames rendered", "Janky frames", "50th percentile", "90th percentile", "99th percentile")) {
                stats.lineSequence().firstOrNull { it.trim().startsWith(key) }?.let { report("scroll " + key.lowercase(), it.substringAfter(':').trim()) }
            }
        }
    }
}
