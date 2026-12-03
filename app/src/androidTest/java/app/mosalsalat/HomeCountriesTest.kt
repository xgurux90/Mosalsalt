package app.mosalsalat

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every country the catalog has enough series of gets its row on Home when chosen in
 * Settings (phone and TV): catches a broken country filter or a country code the app
 * doesn't know.
 */
@RunWith(AndroidJUnit4::class)
class HomeCountriesTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp
    private var savedCountries: List<String> = emptyList()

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
        savedCountries = app.container.settings.homeCountries
        app.container.settings.homeOrder = emptyList()
        app.container.settings.homeHidden = emptySet()
    }

    @After fun tearDown() {
        app.container.settings.homeCountries = savedCountries
    }

    @Test fun eachCountryHasItsRow() {
        val kind = if (isTelevision(ctx)) "tv" else "phone"
        val missing = mutableListOf<String>()
        val checked = mutableListOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(60_000) { app.container.catalog.state.value.index?.catalog?.series?.isNotEmpty() == true }
            val index = app.container.catalog.state.value.index!!
            val countries = Labels.allCountries.filter { c ->
                index.browse(Filter(countries = setOf(c), kind = Series.KIND_SERIES)).size >= 3
            }
            assertTrue("the catalog has series of fewer than 3 countries", countries.size >= 3)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { app.container.settings.homeCountries = countries }
            Thread.sleep(3_000)
            rule.waitForIdle()
            for (c in countries) {
                checked += c
                // Row titles start with the flag and two spaces (flags on posters have no two spaces).
                val title = hasText("${flagOf(c)}  ", substring = true)
                val found = runCatching {
                    homeList().performScrollToNode(title)
                    rule.onAllNodes(title).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
                if (!found) missing += c
            }
        }
        Log.i("PERF", "Home country rows ($kind): ${checked.size - missing.size} of ${checked.size}" +
            if (missing.isEmpty()) "" else " (missing: ${missing.joinToString()})")
        assertTrue("no Home row for: ${missing.joinToString()}", missing.isEmpty())
    }

    /** The page's own (tallest) scrolling list, not one of the rows in it. */
    private fun homeList() = run {
        val tallest = rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes()
            .maxBy { it.boundsInRoot.height }.id
        rule.onNode(hasScrollToIndexAction() and SemanticsMatcher("node $tallest") { it.id == tallest })
    }
}
