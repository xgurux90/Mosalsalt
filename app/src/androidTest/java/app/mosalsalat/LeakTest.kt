package app.mosalsalat

import android.content.Context
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Memory leaks: goes through the main pages (and closes and re-creates the screen); after the
 * test LeakCanary checks that nothing that should be gone (a closed screen, a removed page) is
 * still held, and fails with the chain of references that keeps it if so.
 */
@RunWith(AndroidJUnit4::class)
class LeakTest {
    private val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(DetectLeaksAfterTestSuccess()).around(compose)

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp

    @Before fun setUp() {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("dedication_shown", true)
            .putBoolean("setup_done", true)
            .putBoolean("locale_init", true)
            .putBoolean("webview_checked", true)
            .putBoolean("show_tv_hint", false)
            .putBoolean("asked_notif", true)
            .putBoolean("tv_previews", false)
            .commit()
        ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putLong("checked", System.currentTimeMillis()).commit()
        CrashLog.clear(ctx)
    }

    @Test fun pagesAndScreensAreLetGo() {
        val tv = isTelevision(ctx)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
            Thread.sleep(1_500)
            repeat(3) {
                if (tv) {
                    device.pressDPadDown(); Thread.sleep(400)
                    device.pressDPadCenter(); Thread.sleep(2_000)
                } else {
                    openFirstPoster(); Thread.sleep(2_000)
                }
                compose.waitForIdle()
                device.pressBack(); Thread.sleep(1_200)
                compose.waitForIdle()
            }
            // The screen made again (as after rotating the phone or changing the language).
            scenario.recreate()
            compose.waitForIdle()
            Thread.sleep(1_500)
        }
        assertNull("the app crashed:\n" + CrashLog.pending(ctx), CrashLog.pending(ctx))
    }

    private fun openFirstPoster() {
        val titles = app.container.catalog.state.value.index!!.catalog.series.map { it.title }.toHashSet()
        compose.waitUntil(20_000) {
            compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().any { n -> labels(n).any { it in titles } }
        }
        val i = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().indexOfFirst { n -> labels(n).any { it in titles } }
        compose.onAllNodes(hasClickAction())[i].performClick()
    }

    private fun labels(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() +
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
}
