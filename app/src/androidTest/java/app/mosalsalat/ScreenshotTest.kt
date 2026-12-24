package app.mosalsalat

import app.mosalsalat.ui.components.FirstSetupDialog
import app.mosalsalat.ui.components.CurtainFrame
import app.mosalsalat.ui.components.curtainColour
import app.mosalsalat.core.RamadanSeason
import app.mosalsalat.ui.ramadan.RamadanBanner
import app.mosalsalat.ui.components.StarPanel
import app.mosalsalat.ui.components.TitleBeingWritten
import app.mosalsalat.ui.theme.titleLettering
import androidx.compose.ui.unit.dp
import app.mosalsalat.data.YearReview
import app.mosalsalat.ui.stats.YearPage
import android.app.SearchManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import app.mosalsalat.core.Series
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.mylist.MyListStart
import app.mosalsalat.ui.player.ConfettiFrame
import app.mosalsalat.ui.player.SeriesFinished
import app.mosalsalat.ui.tv.TvSeriesFinished
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import app.mosalsalat.ui.theme.MosalsalatTheme
import app.mosalsalat.ui.tv.isTelevision
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * Store screenshots (F-Droid / README), in Arabic and English, on a phone and a TV.
 * Runs only when asked (instrumentation argument screenshots=true; see screenshots.yml).
 * Pictures go to /data/local/tmp/shots/ on the emulator: <lang>_<phone|tv>_<n>.png,
 * plus icon.png and featureGraphic.png in the app's cache (graphics/).
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device: UiDevice get() = UiDevice.getInstance(inst)
    private val app get() = ctx.applicationContext as MosalsalatApp
    private val tv by lazy { isTelevision(ctx) }
    private val out = "/data/local/tmp/shots"

    @Before fun setUp() {
        assumeTrue("only when asked", InstrumentationRegistry.getArguments().getString("screenshots") == "true")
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
        shell("mkdir -p $out")
        // A slow emulator's own apps can stop responding: Android's message about it would lie over every picture.
        shell("settings put global hide_error_dialogs 1")
    }

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd).close()
        Thread.sleep(300)
    }

    private fun shot(name: String) {
        Thread.sleep(800)
        shell("screencap -p $out/$name.png")
    }

    private fun str(res: Int, lang: String): String {
        val conf = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) }
        return ctx.createConfigurationContext(conf).getString(res)
    }

    private fun waitForCatalog() {
        val end = System.currentTimeMillis() + 60_000
        while (app.container.catalog.state.value.index?.catalog?.series.isNullOrEmpty() && System.currentTimeMillis() < end) Thread.sleep(250)
    }

    private fun intent() = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** A well-known series with artwork and many episodes, plus a little history so Home looks lived in. */
    private fun showcase(): Series {
        val all = app.container.catalog.state.value.index!!.catalog.series
        val picks = all.filter {
            it.kind == Series.KIND_SERIES && it.poster != null && it.backdrop != null && it.overview != null && it.episodeCount >= 10
        }.sortedByDescending { it.views }.take(4)
        runBlocking { app.container.catalog.ensureEpisodes(picks.map { it.id }) }
        // The end card's stars and the history need the episodes.
        val end = System.currentTimeMillis() + 60_000
        while (picks.any { app.container.catalog.state.value.index!!.byId[it.id]?.hasEpisodes != true } && System.currentTimeMillis() < end) Thread.sleep(250)
        Thread.sleep(500)
        val index = app.container.catalog.state.value.index!!
        val user = app.container.userData
        picks.mapNotNull { index.byId[it.id] }.forEachIndexed { i, s ->
            if (s.id !in user.data.value.myList) user.toggleMyList(s)
            if (i < 2) s.allEpisodes.getOrNull(2)?.let { ref ->
                val d = ref.episode.d.takeIf { it > 0 } ?: 2400
                user.saveProgress(s.id, ref.episode.v, d / 3, d)
            }
        }
        return index.byId[picks.first().id]!!
    }

    private fun setLanguage(lang: String) {
        inst.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang)) }
        Thread.sleep(500)
    }

    @Test fun screenshots() {
        ActivityScenario.launch(MainActivity::class.java).use { waitForCatalog() }
        val series = showcase()
        val kind = if (tv) "tv" else "phone"
        for (lang in listOf("ar", "en")) {
            setLanguage(lang)
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(if (tv) 7_000 else 4_000)
                if (tv) {
                    device.pressDPadDown(); Thread.sleep(600)
                    device.pressDPadDown(); Thread.sleep(2_500)   // a row in focus, its art behind
                }
                shot("${lang}_${kind}_1")
                if (!tv) {
                    device.findObject(By.text(str(R.string.nav_browse, lang)))?.click()
                    Thread.sleep(2_500)
                    shot("${lang}_${kind}_3")
                }
            }
            ActivityScenario.launch<MainActivity>(intent().putExtra(MainActivity.EXTRA_SERIES_ID, series.id)).use {
                Thread.sleep(if (tv) 6_000 else 4_000)
                shot("${lang}_${kind}_2")
            }
            val search = intent().setAction(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, series.title.take(4))
            ActivityScenario.launch<MainActivity>(if (tv) search else intent().setAction(MainActivity.ACTION_SEARCH)).use {
                Thread.sleep(3_000)
                if (!tv) {
                    device.findObject(By.clazz("android.widget.EditText"))?.text = series.title.take(4)
                    Thread.sleep(1_500)
                    device.pressBack()   // close the keyboard
                    Thread.sleep(800)
                }
                shot(if (tv) "${lang}_${kind}_3" else "${lang}_${kind}_4")
            }
            // (No player picture: YouTube won't play on an emulator.)
            if (!tv) {
                ActivityScenario.launch<MainActivity>(intent().setAction(MainActivity.ACTION_MY_LIST)).use {
                    Thread.sleep(3_500)
                    shot("${lang}_${kind}_5")
                }
            }
        }
        setLanguage("")
        storeGraphics()
    }

    /**
     * Pictures to look the design over: Home, a series, Browse and Search in each theme and
     * language, and the wide (tablet) layout. review_<theme|wide>_<lang>_<page>.png; the workflow
     * joins them into one sheet per theme (docs/screens/).
     */
    @Test fun review() {
        ActivityScenario.launch(MainActivity::class.java).use { waitForCatalog() }
        val series = showcase()
        val settings = app.container.settings
        val before = settings.theme.value
        fun pages(name: String, lang: String) {
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(4_500)
                shot("review_${name}_${lang}_1home")
                val w = device.displayWidth
                val h = device.displayHeight
                device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 40)
                Thread.sleep(1_500)
                shot("review_${name}_${lang}_2rows")
                device.swipe(w / 2, h * 4 / 10, w / 2, h * 6 / 10, 20)   // the bar comes back
                Thread.sleep(800)
                device.findObject(By.text(str(R.string.nav_browse, lang)))?.click()
                Thread.sleep(2_500)
                shot("review_${name}_${lang}_4browse")
                device.findObject(By.text(str(R.string.nav_search, lang)))?.click()
                Thread.sleep(2_500)
                device.pressBack()   // close the keyboard
                Thread.sleep(800)
                shot("review_${name}_${lang}_5search")
                device.findObject(By.text(str(R.string.nav_mylist, lang)))?.click()
                Thread.sleep(2_000)
                shot("review_${name}_${lang}_6mylist")
            }
            ActivityScenario.launch<MainActivity>(intent().putExtra(MainActivity.EXTRA_SERIES_ID, series.id)).use {
                Thread.sleep(4_000)
                shot("review_${name}_${lang}_3series")
            }
        }
        fun endCard(name: String, lang: String, confetti: Boolean = true, content: @androidx.compose.runtime.Composable () -> Unit) {
            ActivityScenario.launch(androidx.activity.ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val inLanguage = activity.createConfigurationContext(
                        android.content.res.Configuration(activity.resources.configuration).apply { setLocale(java.util.Locale(lang)) })
                    activity.setContent {
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalContainer provides app.container,
                            androidx.compose.ui.platform.LocalContext provides inLanguage,
                            androidx.compose.ui.platform.LocalConfiguration provides inLanguage.resources.configuration,
                            androidx.compose.ui.platform.LocalLayoutDirection provides
                                if (lang == "ar") androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
                        ) {
                            MosalsalatTheme {
                                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                                    content()
                                    // (Animations are off on the test emulator.)
                                    if (confetti) ConfettiFrame(androidx.compose.ui.Modifier.fillMaxSize()) { 0.5f }
                                }
                            }
                        }
                    }
                }
                Thread.sleep(4_000)
                shot(name)
            }
        }
        if (tv) {
            for (lang in listOf("ar", "en")) {
                setLanguage(lang)
                endCard("review_tv_${lang}_1end", lang) { TvSeriesFinished(series, remember { FocusRequester() }, onOpen = {}, onBack = {}) }
                // My List, then the week's schedule and the saved scenes (the buttons at its top).
                app.container.userData.saveMoment(series.id, series.allEpisodes[1].episode.v, 754)
                for ((i, page) in listOf(R.string.schedule_title, R.string.moments_title).withIndex()) {
                    ActivityScenario.launch<MainActivity>(intent().setAction(MainActivity.ACTION_MY_LIST)).use {
                        Thread.sleep(4_000)
                        if (i == 0) shot("review_tv_${lang}_2mylist")
                        device.findObject(By.text(str(page, lang)))?.click()
                        Thread.sleep(3_500)
                        shot("review_tv_${lang}_${i + 3}page")
                    }
                }
            }
            setLanguage("")
            return
        }
        /** The Ramadan sky before the season, on some of its nights, and after it. */
        fun skies(lang: String) = endCard("review_extra_${lang}_10sky", lang, confetti = false) {
            val season = RamadanSeason(2027, "2027-02-08", "2027-03-09")
            val start = RamadanSeason.epochDay(season.start)
            androidx.compose.foundation.layout.Column {
                for (day in listOf(-12L, 0L, 6L, 13L, 20L, 40L)) {
                    RamadanBanner(season, start + day, androidx.compose.ui.Modifier, onClick = null)
                }
            }
        }
        /** Panels of several sizes, and a title a third, half and wholly written. */
        fun signature(lang: String) = endCard("review_extra_${lang}_11stars", lang, confetti = false) {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                val gold = androidx.compose.material3.MaterialTheme.colorScheme.primary
                StarPanel(List(15) { if (it < 7) 1f else if (it == 7) 0.5f else 0f }, 7, gold)
                StarPanel(List(30) { 1f }, null, gold)
                StarPanel(List(31) { if (it < 12) 1f else 0f }, 12, gold)
                StarPanel(List(60) { if (it < 41) 1f else 0f }, 41, gold)
                for (t in listOf(0.33f, 0.5f, 1f)) {
                    TitleBeingWritten(
                        if (lang == "ar") "ليالي الحلمية والأيام الجميلة" else "Layali El Helmeya and the good days",
                        titleLettering(34f), androidx.compose.ui.Modifier, androidx.compose.ui.graphics.Color.Unspecified, 2,
                    ) { t }
                }
            }
        }
        fun extras(lang: String, series: Series) {
            val w = device.displayWidth
            val h = device.displayHeight
            ActivityScenario.launch(MainActivity::class.java).use {
                for ((i, kind) in listOf(R.string.tab_shows, R.string.tab_cartoons).withIndex()) {
                    Thread.sleep(3_000)
                    device.findObject(By.text(str(kind, lang)))?.click()
                    Thread.sleep(2_000)
                    device.swipe(w / 2, h * 8 / 10, w / 2, h * 2 / 10, 40)
                    Thread.sleep(2_500)
                    shot("review_extra_${lang}_${i + 1}posters")
                    device.swipe(w / 2, h * 3 / 10, w / 2, h * 9 / 10, 10)
                }
            }
            val all = app.container.catalog.state.value.index!!.catalog.series
            val gaps = all.first { s -> s.kind == Series.KIND_SERIES && s.seasons.size > 1 && s.seasons.any { !it.missing.isNullOrBlank() } }
            for ((i, s) in listOf(series, gaps).withIndex()) {
                ActivityScenario.launch<MainActivity>(intent().putExtra(MainActivity.EXTRA_SERIES_ID, s.id)).use {
                    Thread.sleep(4_000)
                    if (i == 0) { device.swipe(w / 2, h * 8 / 10, w / 2, h * 2 / 10, 40); Thread.sleep(2_000) }
                    shot("review_extra_${lang}_${i + 3}series")
                }
            }
            endCard("review_extra_${lang}_5end", lang) { SeriesFinished(series, onOpen = {}, onClose = {}) }
            MyListStart.history = true
            ActivityScenario.launch<MainActivity>(intent().setAction(MainActivity.ACTION_MY_LIST)).use {
                Thread.sleep(3_500)
                device.swipe(w / 3, h * 3 / 10, w * 2 / 3, h * 3 / 10, 60)   // the first one, away
                Thread.sleep(700)
                shot("review_extra_${lang}_6history")
            }
            app.container.userData.saveMoment(series.id, series.allEpisodes[1].episode.v, 754)
            app.container.userData.saveMoment(series.id, series.allEpisodes[2].episode.v, 3_725)
            ActivityScenario.launch<MainActivity>(intent().setAction(MainActivity.ACTION_MY_LIST)).use {
                Thread.sleep(3_500)
                device.findObject(By.text(str(R.string.moments_title, lang)))?.click()
                Thread.sleep(2_000)
                shot("review_extra_${lang}_7moments")
                device.findObject(By.desc(str(R.string.schedule_title, lang)))?.click()
                Thread.sleep(3_000)
                device.findObject(By.text(str(R.string.schedule_series, lang)))?.click()
                Thread.sleep(2_000)
                shot("review_extra_${lang}_8schedule")
            }
            val top = all.filter { it.poster != null && it.cast.isNotEmpty() }.sortedByDescending { it.views }.take(5)
            val year = YearReview(2026, 412_000, 187, top.map { it to 40_000L }, top.flatMap { it.cast.take(1) }.distinct().take(3), 14)
            endCard("review_extra_${lang}_9year", lang, confetti = false) { YearPage(year) }
            skies(lang)
            signature(lang)
            for (i in 0..2) endCard("review_extra_${lang}_${14 + i}setup", lang, confetti = false) {
                FirstSetupDialog(firstStep = i, onDone = {})
            }
            // The player's page (the video itself doesn't play on an emulator), and its "More".
            ActivityScenario.launch<MainActivity>(intent().putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id)
                .putExtra(MainActivity.EXTRA_PLAY_VIDEO, series.allEpisodes[2].episode.v)).use {
                Thread.sleep(9_000)
                shot("review_extra_${lang}_17player")
                device.findObject(By.desc(str(R.string.more_actions, lang)))?.click()
                Thread.sleep(2_000)
                shot("review_extra_${lang}_18more")
            }
            for ((i, t) in listOf(0.5f, 1f).withIndex()) endCard("review_extra_${lang}_${12 + i}curtain", lang, confetti = false) {
                CurtainFrame(curtainColour(series), str(R.string.episode_n, lang).format(5), androidx.compose.ui.Modifier.fillMaxSize()) { t }
            }
        }
        try {
            for (theme in listOf(Settings.THEME_VELVET, Settings.THEME_MAJLIS, Settings.THEME_PAPER)) {
                inst.runOnMainSync { settings.setTheme(theme) }
                for (lang in listOf("ar", "en")) { setLanguage(lang); pages(theme, lang) }
            }
            // What the pages above don't show: drawn posters, episode rows, an unfinished upload, the end card.
            inst.runOnMainSync { settings.setTheme(before) }
            for (lang in listOf("ar", "en")) { setLanguage(lang); extras(lang, series) }
            // A 10-inch tablet lying down.
            inst.runOnMainSync { settings.setTheme(Settings.THEME_VELVET) }
            shell("wm size 2000x1250")
            shell("wm density 240")
            Thread.sleep(3_000)
            for (lang in listOf("ar", "en")) { setLanguage(lang); pages("wide", lang) }
        } finally {
            shell("wm size reset")
            shell("wm density reset")
            inst.runOnMainSync { settings.setTheme(before) }
            setLanguage("")
        }
    }

    /** The 512 px icon and the 1024x500 feature graphic F-Droid shows. */
    private fun storeGraphics() {
        // Fetched by the workflow with "run-as" (the app stays installed after the run).
        val dir = File(ctx.cacheDir, "graphics").apply { mkdirs() }
        val icon = AppCompatResources.getDrawable(ctx, R.mipmap.ic_launcher)!!.toBitmap(512, 512)
        File(dir, "icon.png").outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val feature = Bitmap.createBitmap(1024, 500, Bitmap.Config.ARGB_8888)
        Canvas(feature).apply {
            drawRect(0f, 0f, 1024f, 500f, Paint().apply {
                shader = LinearGradient(0f, 0f, 1024f, 500f, 0xFF120E0A.toInt(), 0xFF3A2812.toInt(), Shader.TileMode.CLAMP)
            })
            val logo = AppCompatResources.getDrawable(ctx, R.mipmap.ic_launcher)!!.toBitmap(300, 300)
            drawBitmap(logo, null, Rect(70, 100, 370, 400), Paint(Paint.FILTER_BITMAP_FLAG))
            val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8A93A.toInt(); textSize = 120f; isFakeBoldText = true }
            drawText(str(R.string.app_name, "ar"), 420f, 230f, gold)
            val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5EBDD.toInt(); textSize = 56f }
            drawText(str(R.string.app_name, "en"), 424f, 320f, white)
            val grey = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3F5EBDD.toInt(); textSize = 34f }
            drawText("Arabic series · programmes · cartoons", 426f, 380f, grey.apply { textSize = 30f })
        }
        File(dir, "featureGraphic.png").outputStream().use { feature.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
