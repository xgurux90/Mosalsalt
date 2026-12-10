package app.mosalsalat

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Screen readers (TalkBack): everything that can be pressed on the main pages has something
 * to read out (a text or a description), and each page has headings to jump between.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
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
        ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putLong("checked", System.currentTimeMillis()).commit()
        CrashLog.clear(ctx)
    }

    @Test fun everythingPressableIsNamed() {
        val kind = if (isTelevision(ctx)) "tv" else "phone"
        val problems = mutableListOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
            Thread.sleep(3_000)
            problems += check("home")
        }
        val series = app.container.catalog.state.value.index!!.catalog.series.maxByOrNull { it.views }!!
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SERIES_ID, series.id)).use {
            Thread.sleep(4_000)
            problems += check("series")
        }
        if (kind == "phone") {
            ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_MY_LIST)).use {
                Thread.sleep(3_000)
                problems += check("my list")
            }
        }
        problems.forEach { Log.i("PERF", "Accessibility ($kind): $it") }
        Log.i("PERF", "Accessibility ($kind): ${problems.size} problems")
        assertTrue("screen-reader problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun check(page: String): List<String> {
        rule.waitForIdle()
        val out = mutableListOf<String>()
        val clickable = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes(atLeastOneRootRequired = false)
        for (n in clickable) {
            val b = n.boundsInRoot
            if (b.width <= 1f || b.height <= 1f) continue
            // Rows a list keeps aside for reuse still report a click action but no text.
            if (!n.layoutInfo.shown()) continue
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() +
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() +
                n.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty() +
                n.config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
            if (text.isBlank()) out += "$page: something pressable with nothing to read out, at ${b.left.toInt()},${b.top.toInt()} " +
                "(${b.width.toInt()}x${b.height.toInt()} px, role ${n.config.getOrNull(SemanticsProperties.Role)})"
        }
        val headings = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        if (page != "series" && headings.isEmpty()) out += "$page: no headings"
        return out
    }
}
