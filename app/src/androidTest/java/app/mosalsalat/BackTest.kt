package app.mosalsalat

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Back from a series lands where the viewer was (the same card on TV, the same scroll
 * place on a phone), not at the top of Home. Results are also logged (tag PERF) so they
 * show on the CI summary.
 */
private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

private fun prepare() {
    ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
        .putBoolean("dedication_shown", true)
        .putBoolean("locale_init", true)
        .putBoolean("webview_checked", true)
        .putBoolean("show_tv_hint", false)
        .putBoolean("asked_notif", true)
        .commit()
    ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
        .putLong("checked", System.currentTimeMillis()).commit()
    CrashLog.clear(ctx)
}

private fun waitForCatalog(rule: ComposeTestRule) {
    val app = ctx.applicationContext as MosalsalatApp
    rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
}

private fun SemanticsNode.label(): String {
    val texts = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
    val desc = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
    val inner = children.joinToString(" ") { it.label() }
    return listOf(texts, desc, inner).filter { it.isNotBlank() }.joinToString(" ").take(80)
}

private fun focused(rule: ComposeTestRule): String? =
    rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let { n ->
        "${n.label()} @${n.boundsInRoot.left.toInt()},${n.boundsInRoot.top.toInt()}"
    }

/** Titles on screen, top to bottom. */
private fun onScreen(rule: ComposeTestRule): List<String> {
    val h = device.displayHeight
    return rule.onAllNodes(SemanticsMatcher("has text") { it.config.getOrNull(SemanticsProperties.Text) != null })
        .fetchSemanticsNodes()
        .filter { it.boundsInRoot.top >= 0 && it.boundsInRoot.bottom <= h }
        .sortedBy { it.boundsInRoot.top }
        .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text } }
}

/** The focused item once focus has moved away from [other] and stayed put for a moment (up to 20 s). */
private fun settledFocus(rule: ComposeTestRule, other: String?): String? {
    val end = System.currentTimeMillis() + 20_000
    var last: String? = null
    var since = 0L
    while (System.currentTimeMillis() < end) {
        rule.waitForIdle()
        val now = focused(rule)
        if (now != last) { last = now; since = System.currentTimeMillis() }
        if (now != null && now != other && System.currentTimeMillis() - since > 1_500) return now
        Thread.sleep(250)
    }
    return last
}

@RunWith(AndroidJUnit4::class)
class TvBackTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue("Android TV tests", isTelevision(ctx))
        prepare()
    }

    @Test fun backReturnsToTheSameCard() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForCatalog(rule)
            Thread.sleep(4_000)   // splash
            rule.waitForIdle()
            repeat(3) { device.pressDPadDown(); Thread.sleep(400) }
            repeat(3) { device.pressDPadRight(); Thread.sleep(400) }
            rule.waitForIdle()
            val before = focused(rule)
            device.pressDPadCenter()
            // the series page; emulators without a GPU are slow, so wait for focus to settle
            val onSeries = settledFocus(rule, other = before)
            device.pressBack()
            val after = settledFocus(rule, other = onSeries)
            val view = device.findObject(androidx.test.uiautomator.By.focused(true))?.className
            Log.i("PERF", "TV back: before=[$before] series=[$onSeries] after=[$after] focused view=$view")
            assertTrue("nothing had focus before opening the series", before != null)
            assertEquals("Back should land on the card that was opened", before, after)
        }
    }
}

@RunWith(AndroidJUnit4::class)
class PhoneBackTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeFalse("phone tests", isTelevision(ctx))
        prepare()
    }

    @Test fun backKeepsTheScrollPlace() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForCatalog(rule)
            Thread.sleep(2_000)
            rule.waitForIdle()
            val w = device.displayWidth
            val h = device.displayHeight
            repeat(2) { device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 30); Thread.sleep(600) }
            rule.waitForIdle()
            val before = onScreen(rule)
            device.click(w / 4, h / 2)   // a poster in the middle of the screen
            Thread.sleep(3_000)
            rule.waitForIdle()
            val opened = onScreen(rule).take(3)
            device.pressBack()
            Thread.sleep(2_000)
            rule.waitForIdle()
            val after = onScreen(rule)
            Log.i("PERF", "Phone back: before=${before.take(6)} opened=$opened after=${after.take(6)}")
            assertTrue("nothing on screen", before.isNotEmpty())
            assertEquals("Back should return to the same place on Home", before.take(4), after.take(4))
        }
    }
}
