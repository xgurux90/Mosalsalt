package app.mosalsalat

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Moving between pages: tabs, quick double taps, profile switching and language changes. */
private object Flow {
    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp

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

    fun waitForCatalog(rule: ComposeTestRule) =
        rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }

    /** A string in the app's current language (it may differ from the phone's). */
    fun str(res: Int, lang: String? = null): String {
        val tag = lang ?: androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { null }
        if (tag == null) return ctx.getString(res)
        val conf = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return ctx.createConfigurationContext(conf).getString(res)
    }

    /** Index of the first poster on screen (a clickable item showing a series title). */
    fun firstPoster(rule: ComposeTestRule): Int {
        val titles = app.container.catalog.state.value.index!!.catalog.series.map { it.title }.toHashSet()
        rule.waitUntil(20_000) {
            rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().any { n -> labels(n).any { it in titles } }
        }
        return rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().indexOfFirst { n -> labels(n).any { it in titles } }
    }

    private fun labels(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
        (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() +
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())

    fun backButtonShown(rule: ComposeTestRule): Boolean =
        rule.onAllNodes(hasContentDescription(str(R.string.back))).fetchSemanticsNodes().isNotEmpty()

    fun assertNoCrash() = assertNull("the app crashed:\n" + CrashLog.pending(ctx), CrashLog.pending(ctx))
}

@RunWith(AndroidJUnit4::class)
class PhoneFlowTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeFalse("phone tests", isTelevision(Flow.ctx))
        Flow.prepare()
    }

    /** Home tab while a series from Home is open: back to Home (it used to bring the series back). */
    @Test fun homeTabReturnsToHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Flow.waitForCatalog(rule)
            rule.onAllNodes(hasClickAction())[Flow.firstPoster(rule)].performClick()
            rule.waitUntil(10_000) { Flow.backButtonShown(rule) }   // the series page
            val home = Flow.str(R.string.nav_home)
            rule.onAllNodes(hasText(home) and hasClickAction()).onFirst().performClick()
            rule.waitForIdle()
            Thread.sleep(1_000)
            rule.waitForIdle()
            val stillOnSeries = Flow.backButtonShown(rule)
            Log.i("PERF", "Flow phone: Home tab from a series -> still on the series: $stillOnSeries")
            assertTrue("the Home tab should leave the series page", !stillOnSeries)
        }
        Flow.assertNoCrash()
    }

    /** From Browse the poster flies into the series' page and back: the same series, and Browse again after Back. */
    @Test fun browseToSeriesAndBack() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Flow.waitForCatalog(rule)
            rule.onAllNodes(hasText(Flow.str(R.string.nav_browse)) and hasClickAction()).onFirst().performClick()
            rule.waitForIdle()
            val filters = Flow.str(R.string.filters)
            rule.waitUntil(10_000) { rule.onAllNodes(hasText(filters, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(hasClickAction())[Flow.firstPoster(rule)].performClick()
            rule.waitUntil(10_000) { Flow.backButtonShown(rule) }
            rule.waitForIdle()
            Flow.device.pressBack()
            rule.waitUntil(10_000) { !Flow.backButtonShown(rule) }
            assertTrue("Browse should be back", rule.onAllNodes(hasText(filters, substring = true)).fetchSemanticsNodes().isNotEmpty())
        }
        Flow.assertNoCrash()
    }

    /** A quick double tap on a poster opens the series once: one Back returns to Home. */
    @Test fun doubleTapOpensOnce() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Flow.waitForCatalog(rule)
            val node = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()[Flow.firstPoster(rule)]
            val b = node.boundsInRoot
            val loc = IntArray(2).also { arr -> it.onActivity { a -> a.window.decorView.getLocationOnScreen(arr) } }
            val x = loc[0] + b.center.x.toInt()
            val y = loc[1] + b.center.y.toInt()
            Flow.device.click(x, y)
            Flow.device.click(x, y)
            Thread.sleep(2_500)
            rule.waitForIdle()
            Flow.device.pressBack()
            Thread.sleep(1_500)
            rule.waitForIdle()
            val stillOnSeries = Flow.backButtonShown(rule)
            Log.i("PERF", "Flow phone: double tap then one Back -> still on a series: $stillOnSeries")
            assertTrue("one Back should return to Home after a double tap", !stillOnSeries)
        }
        Flow.assertNoCrash()
    }
}

@RunWith(AndroidJUnit4::class)
class TvFlowTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue("Android TV tests", isTelevision(Flow.ctx))
        Flow.prepare()
    }

    private fun click(text: String) {
        val m = hasText(text) and hasClickAction()
        rule.waitUntil(15_000) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        val node = rule.onAllNodes(m).onFirst()
        runCatching { node.performScrollTo() }   // buttons further down Settings
        node.performClick()
        rule.waitForIdle()
    }

    private fun clickMenu(res: Int) {
        val text = Flow.str(res)
        val m = hasContentDescription(text) or (hasText(text) and hasClickAction())
        rule.waitUntil(15_000) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(m).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    /** Settings > Switch profile, then Back: Settings again (it used to leave the app). */
    @Test fun switchProfileThenBack() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Flow.waitForCatalog(rule)
            Thread.sleep(4_000)   // splash
            clickMenu(R.string.settings)
            val switch = Flow.str(R.string.tv_switch_profile)
            click(switch)
            Thread.sleep(1_000)
            Flow.device.pressBack()
            Thread.sleep(1_500)
            rule.waitForIdle()
            val back = shown(switch)
            Log.i("PERF", "Flow TV: Switch profile then Back -> Settings shown: $back")
            assertTrue("Back from profiles should return to Settings", back)
        }
        Flow.assertNoCrash()
    }

    /** Changing the language rebuilds the screen: it should stay on Settings, not start over on Home. */
    @Test fun languageChangeStaysOnSettings() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Flow.waitForCatalog(rule)
            Thread.sleep(4_000)
            clickMenu(R.string.settings)
            val other = if (Flow.str(R.string.nav_home) == Flow.str(R.string.nav_home, "en")) "ar" else "en"
            click(Flow.str(if (other == "ar") R.string.lang_ar else R.string.lang_en))
            Thread.sleep(4_000)   // the activity is rebuilt in the other language
            rule.waitForIdle()
            val onSettings = shown(Flow.str(R.string.tv_switch_profile, other))
            val texts = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("text") { n ->
                n.config.getOrNull(SemanticsProperties.Text) != null
            }).fetchSemanticsNodes().take(8).map { n -> n.config.getOrNull(SemanticsProperties.Text)!!.joinToString { t -> t.text } }
            Log.i("PERF", "Flow TV: language changed to $other -> still on Settings: $onSettings; " +
                "locales=${androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags()} on screen=$texts")
            // put the language back for the other tests
            click(Flow.str(if (other == "ar") R.string.lang_en else R.string.lang_ar, other))
            Thread.sleep(3_000)
            assertEquals("the screen should stay on Settings after a language change", true, onSettings)
        }
        Flow.assertNoCrash()
    }
}
