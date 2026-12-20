package app.mosalsalat

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.core.Series
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke tests on an emulator: the app starts, the main screens open, and a series and
 * its player open, on a phone and on Android TV, without crashing. They don't check
 * looks; they catch crashes before an update reaches the phone or the TV.
 */
private object Setup {
    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp
    val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /** Skips first-start extras (dedication, language choice, update check) so screens show directly. */
    fun prepare() {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("dedication_shown", true)
            .putBoolean("setup_done", true)
            .putBoolean("locale_init", true)
            .putBoolean("webview_checked", true)
            .putBoolean("show_tv_hint", false)
            .putBoolean("asked_notif", true)
            .commit()
        ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putLong("checked", System.currentTimeMillis()).commit()
        CrashLog.clear(ctx)
    }

    /** The catalog bundled in the APK (or downloaded) is loaded. */
    fun waitForCatalog(rule: ComposeTestRule) {
        rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
    }

    /** A drama series with episodes (loaded or not: the series list alone has no episodes). */
    fun someSeries(): Series = app.container.catalog.state.value.index!!.catalog.series
        .first { s -> s.kind == Series.KIND_SERIES && s.episodeCount > 0 && s.firstVideoId != null }

    fun assertNoCrash() = assertNull("the app crashed:\n" + CrashLog.pending(ctx), CrashLog.pending(ctx))

    fun clickText(rule: ComposeTestRule, res: Int) {
        val text = ctx.getString(res)
        rule.waitUntil(15_000) { rule.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        val node = rule.onAllNodes(hasText(text) and hasClickAction()).onFirst()
        runCatching { node.performScrollTo() }   // only inside scrolling screens
        node.performClick()
        rule.waitForIdle()
    }

    /** An icon button by its spoken name, or by its text when the label is shown (TV menu open). */
    fun clickIcon(rule: ComposeTestRule, res: Int) {
        val text = ctx.getString(res)
        val matcher = hasContentDescription(text) or (hasText(text) and hasClickAction())
        rule.waitUntil(15_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(matcher).onFirst().performClick()
        rule.waitForIdle()
    }

    fun intent(): Intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

@RunWith(AndroidJUnit4::class)
class PhoneSmokeTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeFalse("phone tests", isTelevision(Setup.ctx))
        Setup.prepare()
    }

    @Test fun mainScreensOpen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Setup.waitForCatalog(rule)
            for (tab in listOf(R.string.nav_browse, R.string.nav_search, R.string.nav_mylist, R.string.nav_home)) {
                Setup.clickText(rule, tab)
            }
            // Settings is in Home's menu (with stats and surprise me).
            Setup.clickIcon(rule, R.string.home_menu)
            Setup.clickIcon(rule, R.string.settings)
            Setup.clickText(rule, R.string.licenses_title)
            Setup.device.pressBack()
            Setup.device.pressBack()
            rule.waitForIdle()
        }
        Setup.assertNoCrash()
    }

    @Test fun seriesAndPlayerOpen() {
        ActivityScenario.launch(MainActivity::class.java).use { Setup.waitForCatalog(rule) }
        val series = Setup.someSeries()
        ActivityScenario.launch<MainActivity>(Setup.intent().putExtra(MainActivity.EXTRA_SERIES_ID, series.id)).use {
            rule.waitUntil(20_000) { rule.onAllNodes(hasText(series.title)).fetchSemanticsNodes().isNotEmpty() }
        }
        ActivityScenario.launch<MainActivity>(
            Setup.intent().putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id).putExtra(MainActivity.EXTRA_PLAY_VIDEO, series.firstVideoId!!),
        ).use {
            Thread.sleep(10_000)   // the YouTube player loads and starts
            rule.waitForIdle()
            Setup.device.pressBack()
        }
        Setup.assertNoCrash()
    }
}

@RunWith(AndroidJUnit4::class)
class TvSmokeTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue("Android TV tests", isTelevision(Setup.ctx))
        Setup.prepare()
    }

    @Test fun mainScreensOpen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Setup.waitForCatalog(rule)
            Thread.sleep(3_000)   // splash
            for (item in listOf(R.string.nav_search, R.string.nav_mylist, R.string.settings, R.string.nav_home)) {
                Setup.clickIcon(rule, item)
            }
            // A few presses of the remote on Home.
            repeat(3) { Setup.device.pressDPadDown() }
            repeat(3) { Setup.device.pressDPadRight() }
            rule.waitForIdle()
        }
        Setup.assertNoCrash()
    }

    /** Every side-menu icon is drawn at full size: none squeezed into an empty pill at the bottom. */
    @Test fun sideMenuIconsAllShown() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Setup.waitForCatalog(rule)
            Thread.sleep(3_000)   // splash
            val density = Setup.ctx.resources.displayMetrics.density
            for (item in listOf(R.string.nav_search, R.string.nav_home, R.string.nav_mylist, R.string.settings)) {
                val label = Setup.ctx.getString(item)
                val node = rule.onAllNodes(hasContentDescription(label)).onFirst().fetchSemanticsNode()
                val heightDp = node.boundsInRoot.height / density
                assertTrue("$label icon is ${heightDp}dp tall", heightDp >= 20f)
            }
        }
        Setup.assertNoCrash()
    }

    @Test fun playerOpens() {
        ActivityScenario.launch(MainActivity::class.java).use { Setup.waitForCatalog(rule) }
        val series = Setup.someSeries()
        ActivityScenario.launch<MainActivity>(
            Setup.intent().putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id).putExtra(MainActivity.EXTRA_PLAY_VIDEO, series.firstVideoId!!),
        ).use {
            Thread.sleep(12_000)
            Setup.device.pressDPadCenter()
            Setup.device.pressBack()
            Setup.device.pressBack()
            rule.waitForIdle()
        }
        Setup.assertNoCrash()
    }
}
