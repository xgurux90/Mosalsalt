package app.mosalsalat

import android.app.SearchManager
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
 * plus icon.png and featureGraphic.png.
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
        Thread.sleep(2_000)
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
                shot("${lang}_${kind}_4")
            }
            val vid = series.allEpisodes.getOrNull(2)?.episode?.v ?: series.firstVideoId!!
            ActivityScenario.launch<MainActivity>(
                intent().putExtra(MainActivity.EXTRA_PLAY_SERIES, series.id).putExtra(MainActivity.EXTRA_PLAY_VIDEO, vid),
            ).use {
                Thread.sleep(15_000)
                if (tv) { device.pressDPadUp(); Thread.sleep(1_000) }
                shot("${lang}_${kind}_5")
            }
        }
        setLanguage("")
        storeGraphics()
    }

    /** The 512 px icon and the 1024x500 feature graphic F-Droid shows. */
    private fun storeGraphics() {
        val dir = ctx.getExternalFilesDir("graphics")!!.apply { mkdirs() }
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
            drawText("Syrian · Egyptian · Gulf series, programmes and cartoons", 426f, 380f, grey.apply { textSize = 26f })
        }
        File(dir, "featureGraphic.png").outputStream().use { feature.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shell("cp ${dir.absolutePath}/icon.png $out/icon.png")
        shell("cp ${dir.absolutePath}/featureGraphic.png $out/featureGraphic.png")
    }
}
