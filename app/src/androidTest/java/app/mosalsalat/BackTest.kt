package app.mosalsalat

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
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

private fun waitForCatalog(rule: ComposeTestRule) {
    val app = ctx.applicationContext as MosalsalatApp
    rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
}

private val inList = androidx.compose.ui.test.hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

/** Titles on screen, top to bottom. */
private fun onScreen(rule: ComposeTestRule): List<String> {
    // Only what is visible inside Home's scrolling list: not the top bar, and not rows the
    // list has prepared just outside its edges (newer Compose prepares more of them ahead).
    val list = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .fetchSemanticsNodes().maxByOrNull { it.boundsInRoot.height }?.boundsInRoot
    val top = list?.top ?: 0f
    val bottom = list?.bottom ?: device.displayHeight.toFloat()
    return rule.onAllNodes(SemanticsMatcher("has text") { it.config.getOrNull(SemanticsProperties.Text) != null } and inList)
        .fetchSemanticsNodes()
        // (What is scrolled out of sight reports an empty box in the corner.)
        .filter { it.layoutInfo.shown() && it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f && it.boundsInRoot.top >= top && it.boundsInRoot.bottom <= bottom }
        // Row by row, then left to right: a heading and its "See all" share a row with tops a
        // pixel apart, so sorting by top alone puts them in either order.
        .sortedWith(compareBy({ (it.boundsInRoot.top / 24f).toInt() }, { it.boundsInRoot.left }))
        .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text } }
}

/**
 * Really on screen: the node and everything around it is placed. The list keeps rows it has
 * scrolled past ready for reuse; their texts still report their old positions.
 */
internal fun androidx.compose.ui.layout.LayoutInfo.shown(): Boolean {
    var l: androidx.compose.ui.layout.LayoutInfo? = this
    while (l != null) {
        if (!l.isPlaced || !l.isAttached) return false
        l = l.parentInfo
    }
    return true
}

/** What is on Home's list once two looks half a second apart agree (up to 10 s). */
private fun settledScreen(rule: ComposeTestRule): List<String> {
    val end = System.currentTimeMillis() + 10_000
    rule.waitForIdle()
    var last = onScreen(rule)
    while (System.currentTimeMillis() < end) {
        Thread.sleep(500)
        rule.waitForIdle()
        val now = onScreen(rule)
        if (now == last) return now
        last = now
    }
    return last
}

/** What has focus, as Android's accessibility sees it: its texts and where it is. */
private fun focusedNow(): String? {
    fun texts(o: androidx.test.uiautomator.UiObject2): List<String> =
        listOfNotNull(o.text, o.contentDescription).filter { it.isNotBlank() } + o.children.flatMap { texts(it) }
    // The YouTube player's web page reports its own focused element; only the app's screens count.
    val n = device.findObjects(androidx.test.uiautomator.By.focused(true))
        .firstOrNull { o -> texts(o).none { "YouTube" in it } } ?: return null
    val b = n.visibleBounds
    return "${texts(n).joinToString(" ").take(80)} @${b.left},${b.top}"
}

/** The focused item once focus has moved away from [other] and stayed put for a moment (up to 20 s). */
private fun settledFocus(other: String?): String? {
    val end = System.currentTimeMillis() + 20_000
    var last: String? = null
    var since = 0L
    while (System.currentTimeMillis() < end) {
        val now = focusedNow()
        if (now != last) { last = now; since = System.currentTimeMillis() }
        if (now != null && now != other && System.currentTimeMillis() - since > 1_500) return now
        Thread.sleep(250)
    }
    return last
}

/**
 * Driven like a person with a remote (no Compose test rule, which would run the app's
 * timers on a test clock).
 */
@RunWith(AndroidJUnit4::class)
class TvBackTest {
    @Before fun setUp() {
        assumeTrue("Android TV tests", isTelevision(ctx))
        prepare()
    }

    @Test fun backReturnsToTheSameCard() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val app = ctx.applicationContext as MosalsalatApp
            val end = System.currentTimeMillis() + 60_000
            while (app.container.catalog.state.value.index?.catalog?.series.isNullOrEmpty() && System.currentTimeMillis() < end) {
                Thread.sleep(250)
            }
            Thread.sleep(5_000)   // splash
            repeat(3) { device.pressDPadDown(); Thread.sleep(500) }
            repeat(3) { device.pressDPadRight(); Thread.sleep(500) }
            val before = settledFocus(other = null)
            device.pressDPadCenter()
            val onSeries = settledFocus(other = before)
            device.pressBack()
            val after = settledFocus(other = onSeries)
            Log.i("PERF", "TV back: before=[$before] series=[$onSeries] after=[$after]")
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
            // The swipes fling the list: note the place (and tap) only once it has stopped moving,
            // or the tap lands somewhere else than what was noted.
            val before = settledScreen(rule)
            // A card near the middle of the screen (what is there depends on the day's catalogue:
            // it can also be a heading or the moods, which open nothing).
            val card = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))   // posters have a menu
                .fetchSemanticsNodes()
                .filter { n -> n.layoutInfo.shown() && n.boundsInRoot.center.let { it.x > 0 && it.x < w && it.y > h * 0.25f && it.y < h * 0.8f } }
                .minByOrNull { kotlin.math.abs(it.boundsInRoot.center.y - h / 2f) }
            assertTrue("no card on screen", card != null)
            val at = card!!.boundsInRoot.center
            device.click(at.x.toInt(), at.y.toInt())
            Thread.sleep(3_000)
            rule.waitForIdle()
            val opened = onScreen(rule).take(3)
            assertTrue("tapping a card should open its page", opened != before.take(3))
            device.pressBack()
            Thread.sleep(2_000)
            val after = settledScreen(rule)
            Log.i("PERF", "Phone back: before=${before.take(6)} opened=$opened after=${after.take(6)}")
            assertTrue("nothing on screen", before.isNotEmpty())
            assertEquals("Back should return to the same place on Home", before.take(4), after.take(4))
        }
    }
}
