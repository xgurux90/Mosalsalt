package app.mosalsalat

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.core.Series
import app.mosalsalat.data.HomeChannel
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.util.CrashLog
import kotlinx.coroutines.runBlocking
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

/** The newer features: first-start setup, mark watched up to here, lock, shortcuts, TV search and home row. */
private object F {
    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val app: MosalsalatApp get() = ctx.applicationContext as MosalsalatApp

    fun prepare(setupDone: Boolean = true) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("dedication_shown", true)
            .putBoolean("setup_done", setupDone)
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

    fun str(res: Int, vararg args: Any): String {
        val tag = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { null }
            ?: return ctx.getString(res, *args)
        val conf = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return ctx.createConfigurationContext(conf).getString(res, *args)
    }

    fun intent(): Intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** A drama series with at least 3 episodes in its first season (episodes loaded). */
    fun seriesWithEpisodes(rule: ComposeTestRule): Series {
        val index = app.container.catalog.state.value.index!!
        val candidate = index.catalog.series.first { it.kind == Series.KIND_SERIES && it.episodeCount >= 5 && it.firstVideoId != null }
        runBlocking { app.container.catalog.ensureEpisodes(listOf(candidate.id)) }
        rule.waitUntil(20_000) { app.container.catalog.state.value.index?.byId?.get(candidate.id)?.hasEpisodes == true }
        return app.container.catalog.state.value.index!!.byId[candidate.id]!!
    }

    fun assertNoCrash() = assertNull("the app crashed:\n" + CrashLog.pending(ctx), CrashLog.pending(ctx))
}

@RunWith(AndroidJUnit4::class)
class PhoneFeatureTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeFalse("phone tests", isTelevision(F.ctx))
        F.prepare()
    }

    @Test fun firstStartSetupSavesChoices() {
        F.prepare(setupDone = false)
        F.app.container.userData.clearHistory()
        F.app.container.settings.favouriteGenres = emptyList()
        ActivityScenario.launch(MainActivity::class.java).use {
            F.waitForCatalog(rule)
            // Colours, then posters, then the rows.
            val next = hasText(F.str(R.string.setup_next)) and hasClickAction()
            for (title in listOf(R.string.setup_theme_title, R.string.setup_title)) {
                rule.waitUntil(15_000) { rule.onAllNodes(hasText(F.str(title))).fetchSemanticsNodes().isNotEmpty() }
                rule.onAllNodes(next).onFirst().performClick()
            }
            rule.waitUntil(15_000) { rule.onAllNodes(hasText(F.str(R.string.genre_comedy))).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(hasText(F.str(R.string.genre_comedy)) and hasClickAction()).onFirst().apply {
                runCatching { performScrollTo() }
                performClick()
            }
            rule.onAllNodes(hasText(F.str(R.string.setup_done)) and hasClickAction()).onFirst().apply {
                runCatching { performScrollTo() }
                performClick()
            }
            rule.waitForIdle()
            val genres = F.app.container.settings.favouriteGenres
            Log.i("PERF", "Feature phone: first-start setup saved genres $genres")
            assertEquals(listOf("comedy"), genres)
            assertTrue(F.app.container.settings.setupDone)
        }
        F.app.container.settings.favouriteGenres = emptyList()
        F.assertNoCrash()
    }

    @Test fun longPressMarksWatchedUpToHere() {
        ActivityScenario.launch(MainActivity::class.java).use { F.waitForCatalog(rule) }
        val series = F.seriesWithEpisodes(rule)
        val third = series.seasons.first().episodes[2]
        val firstThree = series.seasons.first().episodes.take(3).map { it.v }
        F.app.container.userData.setSeasonWatched(series.id, series.allEpisodes.map { it.episode.v }, false)
        ActivityScenario.launch<MainActivity>(F.intent().putExtra(MainActivity.EXTRA_SERIES_ID, series.id)).use {
            val label = F.str(R.string.episode_n, third.n)
            rule.waitUntil(20_000) { rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
            // The episode row (it has a long-press action); "Most watched episodes" cards above
            // it can carry the same "Episode 3" text but only play.
            val row = hasText(label) and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row)
            // The row's own long-press action: after scrolling, the row can sit under the
            // bottom bar, where a finger press would land on the bar instead.
            Log.i("PERF", "Feature phone: long-press test on ${series.id} (${series.seasons.size} seasons), " +
                "rows with \"$label\": ${rule.onAllNodes(row).fetchSemanticsNodes().size}")
            rule.onAllNodes(row).onFirst().performSemanticsAction(
                androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
            rule.waitForIdle()
            val upTo = hasText(F.str(R.string.mark_watched_up_to)) and hasClickAction()
            rule.waitUntil(5_000) { rule.onAllNodes(upTo).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(upTo).onFirst().performClick()
            rule.waitForIdle()
            runCatching { rule.waitUntil(3_000) { firstThree.all { it in F.app.container.userData.data.value.watched } } }
            val watched = F.app.container.userData.data.value.watched
            Log.i("PERF", "Feature phone: long-press episode ${third.n} -> first 3 watched: ${firstThree.all { it in watched }}" +
                " (watched in series: ${series.allEpisodes.count { it.episode.v in watched }})")
            assertTrue("episodes 1-3 should be marked watched", firstThree.all { it in watched })
        }
        F.app.container.userData.setSeasonWatched(series.id, firstThree, false)
        F.assertNoCrash()
    }

    @Test fun lockedPlayerIgnoresBack() {
        ActivityScenario.launch(MainActivity::class.java).use { F.waitForCatalog(rule) }
        val series = F.app.container.catalog.state.value.index!!.catalog.series
            .first { it.kind == Series.KIND_SERIES && it.episodeCount > 0 && it.firstVideoId != null }
        ActivityScenario.launch<MainActivity>(
            F.intent().putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id).putExtra(MainActivity.EXTRA_PLAY_VIDEO, series.firstVideoId!!),
        ).use {
            val lock = F.str(R.string.lock_screen)
            rule.waitUntil(30_000) { rule.onAllNodes(hasContentDescription(lock)).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(hasContentDescription(lock)).onFirst().performClick()
            rule.waitForIdle()
            F.device.pressBack()
            Thread.sleep(1_000)
            rule.waitForIdle()
            val stillThere = rule.onAllNodes(hasContentDescription(lock)).fetchSemanticsNodes().isNotEmpty()
            Log.i("PERF", "Feature phone: locked player, Back -> still in the player: $stillThere")
            assertTrue("Back should do nothing while locked", stillThere)
            // Hold to unlock, then Back leaves.
            val w = F.device.displayWidth
            val h = F.device.displayHeight
            F.device.swipe(w / 2, h / 2, w / 2, h / 2, 200)
            Thread.sleep(500)
            F.device.pressBack()
            Thread.sleep(1_000)
        }
        F.assertNoCrash()
    }

    /** A saved scene is listed in My List and opens the player; the week's schedule opens from there too. */
    @Test fun momentsAndSchedule() {
        ActivityScenario.launch(MainActivity::class.java).use { F.waitForCatalog(rule) }
        val series = F.seriesWithEpisodes(rule)
        val user = F.app.container.userData
        val video = series.allEpisodes.first().episode.v
        user.saveMoment(series.id, video, 754)
        ActivityScenario.launch<MainActivity>(F.intent().setAction(MainActivity.ACTION_MY_LIST)).use {
            val schedule = hasContentDescription(F.str(R.string.schedule_title))
            rule.waitUntil(20_000) { rule.onAllNodes(schedule).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(schedule).onFirst().performClick()
            val mine = hasText(F.str(R.string.schedule_mine))
            rule.waitUntil(15_000) { rule.onAllNodes(mine).fetchSemanticsNodes().isNotEmpty() }
            F.device.pressBack()
            val tab = hasText(F.str(R.string.moments_title))
            rule.waitUntil(15_000) { rule.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(tab).onFirst().performClick()
            val row = hasText(series.title) and hasClickAction()
            rule.waitUntil(20_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(row).onFirst().performClick()
            val lock = hasContentDescription(F.str(R.string.lock_screen))
            rule.waitUntil(30_000) { rule.onAllNodes(lock).fetchSemanticsNodes().isNotEmpty() }
            Log.i("PERF", "Feature phone: a saved scene opens the player")
            // The curtain of the page change is gone by itself, whether or not the video can play.
            rule.waitUntil(5_000) { app.mosalsalat.ui.components.Curtain.start == null }
        }
        user.data.value.savedMoments.forEach { user.removeMoment(it) }
        F.assertNoCrash()
    }

    @Test fun iconShortcutsOpenTheirPage() {
        ActivityScenario.launch<MainActivity>(F.intent().setAction(MainActivity.ACTION_MY_LIST)).use {
            F.waitForCatalog(rule)
            val history = F.str(R.string.history)
            rule.waitUntil(15_000) { rule.onAllNodes(hasText(history)).fetchSemanticsNodes().isNotEmpty() }
        }
        ActivityScenario.launch<MainActivity>(F.intent().setAction(MainActivity.ACTION_SEARCH)).use {
            val hint = F.str(R.string.search_hint)
            rule.waitUntil(15_000) { rule.onAllNodes(hasText(hint)).fetchSemanticsNodes().isNotEmpty() }
        }
        Log.i("PERF", "Feature phone: My List and Search shortcuts open their pages")
        F.assertNoCrash()
    }
}

@RunWith(AndroidJUnit4::class)
class TvFeatureTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun setUp() {
        assumeTrue("Android TV tests", isTelevision(F.ctx))
        F.prepare()
    }

    @Test fun tvSearchFindsSeries() {
        ActivityScenario.launch(MainActivity::class.java).use { F.waitForCatalog(rule) }
        val series = F.app.container.catalog.state.value.index!!.catalog.series.first { it.title.length >= 4 }
        val uri = Uri.parse("content://${F.ctx.packageName}.search/search_suggest_query/" + Uri.encode(series.title))
        val titles = F.ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1)) }
        }.orEmpty()
        Log.i("PERF", "Feature TV: search \"${series.title}\" -> ${titles.take(3)}")
        assertTrue("the TV's search should find ${series.title}", series.title in titles)
    }

    @Test fun homeScreenRowIsPublished() {
        ActivityScenario.launch(MainActivity::class.java).use { F.waitForCatalog(rule) }
        val c = F.app.container
        HomeChannel.update(F.ctx, c.catalog.state.value.index!!, c.userData.data.value, kidsOnly = false, force = true)
        val channels = androidx.tvprovider.media.tv.PreviewChannelHelper(F.ctx).allChannels
        Log.i("PERF", "Feature TV: home screen channels ${channels.size}")
        assertTrue("a Mosalsalat row should be on the TV home screen", channels.isNotEmpty())
    }

    @Test fun holdingBackGoesHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            F.waitForCatalog(rule)
            Thread.sleep(4_000)   // splash
            val settings = F.str(R.string.settings)
            val m = hasContentDescription(settings) or (hasText(settings) and hasClickAction())
            rule.waitUntil(15_000) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(m).onFirst().performClick()
            val switch = F.str(R.string.tv_switch_profile)
            rule.waitUntil(15_000) { rule.onAllNodes(hasText(switch) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(hasText(switch) and hasClickAction()).onFirst().performClick()
            Thread.sleep(1_500)
            // Hold Back: down, a repeat flagged as a long press, then up.
            val inst = InstrumentationRegistry.getInstrumentation()
            val down = SystemClock.uptimeMillis()
            inst.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
            Thread.sleep(600)
            inst.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 1, 0, -1, 0,
                KeyEvent.FLAG_LONG_PRESS))
            inst.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
            Thread.sleep(1_500)
            rule.waitForIdle()
            val onSettings = rule.onAllNodes(hasText(switch)).fetchSemanticsNodes().isNotEmpty()
            val home = F.str(R.string.nav_home)
            val homeShown = rule.onAllNodes(hasContentDescription(home) or hasText(home)).fetchSemanticsNodes().isNotEmpty()
            Log.i("PERF", "Feature TV: hold Back from profiles -> settings shown: $onSettings, home menu shown: $homeShown")
            assertTrue("holding Back should leave the profile and settings screens", !onSettings && homeShown)
        }
        F.assertNoCrash()
    }
}
