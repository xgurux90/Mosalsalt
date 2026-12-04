package app.mosalsalat

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The largest text: the app's biggest text size on top of a large system font size. Takes a
 * picture of the main pages (in the test report, bigtext/) and fails if a line of text is cut
 * off (clipped instead of ending in "…"), in Arabic and in English.
 */
@RunWith(AndroidJUnit4::class)
class BigTextTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp
    private val out = "/data/local/tmp/bigtext"

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd).close()
        Thread.sleep(300)
    }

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
        shell("mkdir -p $out")
        shell("settings put system font_scale 1.3")
        app.container.settings.setTextScale(Settings.TEXT_SCALES.last())
    }

    @After fun tearDown() {
        shell("settings put system font_scale 1.0")
        app.container.settings.setTextScale(1f)
        inst.runOnMainSync { androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.getEmptyLocaleList()) }
    }

    @Test fun nothingIsCutOff() {
        val kind = if (isTelevision(ctx)) "tv" else "phone"
        val clipped = mutableListOf<String>()
        for (lang in listOf("ar", "en")) {
            inst.runOnMainSync {
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(lang))
            }
            Thread.sleep(500)
            ActivityScenario.launch(MainActivity::class.java).use {
                rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
                Thread.sleep(3_000)
                clipped += check("$lang home")
                shell("screencap -p $out/${lang}_${kind}_home.png")
            }
            val series = app.container.catalog.state.value.index!!.catalog.series
                .filter { it.overview != null && it.cast.isNotEmpty() }.maxByOrNull { it.views } ?: continue
            val open = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SERIES_ID, series.id)
            ActivityScenario.launch<MainActivity>(open).use {
                Thread.sleep(4_000)
                clipped += check("$lang series")
                shell("screencap -p $out/${lang}_${kind}_series.png")
            }
            if (kind == "tv") {
                // The busiest actor's page: name, facts, biography, "often with" and their series.
                val person = series.cast.firstOrNull()
                if (person != null) {
                    ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_PERSON, person)).use {
                        Thread.sleep(4_000)
                        clipped += check("$lang person")
                        shell("screencap -p $out/${lang}_${kind}_person.png")
                    }
                }
            }
            if (kind == "phone") {
                ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_MY_LIST)).use {
                    Thread.sleep(3_000)
                    clipped += check("$lang my list")
                    shell("screencap -p $out/${lang}_${kind}_mylist.png")
                }
            }
        }
        clipped.forEach { Log.i("PERF", "Cut-off text ($kind, largest text): $it") }
        Log.i("PERF", "Largest text ($kind): ${clipped.size} cut-off lines")
        assertTrue("text cut off at the largest text size:\n" + clipped.joinToString("\n"), clipped.isEmpty())
        assertTrue("the app crashed:\n" + CrashLog.pending(ctx), CrashLog.pending(ctx) == null)
    }

    /** Text on screen whose last visible line is cut through instead of ending in "…". */
    private fun check(page: String): List<String> {
        rule.waitForIdle()
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val found = mutableListOf<String>()
        for (n in nodes) {
            val layouts = mutableListOf<TextLayoutResult>()
            val get = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            inst.runOnMainSync { runCatching { get(layouts) } }
            val layout = layouts.firstOrNull() ?: continue
            if (n.boundsInRoot.height <= 1f || n.boundsInRoot.width <= 1f) continue   // off screen
            val last = layout.lineCount - 1
            val cut = layout.didOverflowHeight && !layout.isLineEllipsized(last) && layout.getLineEnd(last) < layout.layoutInput.text.length
            if (cut) {
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: layout.layoutInput.text.text
                found += "$page: \"${text.take(60)}\""
            }
        }
        return found.distinct()
    }
}
