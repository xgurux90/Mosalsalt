package app.mosalsalat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mosalsalat.core.Season
import app.mosalsalat.core.Series
import app.mosalsalat.data.Profile
import app.mosalsalat.ui.components.PosterCard
import app.mosalsalat.ui.theme.MosalsalatTheme
import app.mosalsalat.ui.tv.Rail
import app.mosalsalat.ui.tv.TvButton
import app.mosalsalat.ui.tv.TvChrome
import app.mosalsalat.ui.tv.TvDest
import app.mosalsalat.ui.tv.TvPosterCard
import app.mosalsalat.ui.tv.TvWideCard
import app.mosalsalat.ui.tv.isTelevision
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Visual checks of the building blocks, drawn with fixed sample data:
 * - each is compared with a reference picture (androidTest/assets/golden/<phone|tv>/), and the
 *   test fails when more than a few pixels differ. References are recorded on the CI
 *   emulators by the "Visual baselines" workflow; until then a case is only reported.
 *   They show the default theme (Velvet): re-record them after a change of colours.
 * - the TV side menu must be fully solid over a bright background (nothing shows through).
 */
@RunWith(AndroidJUnit4::class)
class VisualTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val tv by lazy { isTelevision(inst.targetContext) }
    private val kind get() = if (tv) "tv" else "phone"
    private val record = InstrumentationRegistry.getArguments().getString("recordGolden") == "true"
    private val app get() = inst.targetContext.applicationContext as MosalsalatApp

    private val sample = Series(
        id = "sTest000001", title = "باب الحارة", titleEn = "Bab Al Hara", year = 2006,
        countries = listOf("SY"), genres = listOf("shami"), rating = 8.4,
        seasons = listOf(Season(n = 1, count = 31)),
    )

    private val content = mutableStateOf<(@Composable () -> Unit)?>(null)

    private fun start() {
        rule.setContent {
            CompositionLocalProvider(LocalContainer provides app.container) {
                MosalsalatTheme {
                    // A surface sets the text colour, as the app's screens do.
                    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.testTag("frame").background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                            content.value?.invoke()
                        }
                    }
                }
            }
        }
    }

    private fun capture(case: @Composable () -> Unit): Bitmap {
        rule.runOnUiThread { content.value = case }
        rule.mainClock.advanceTimeBy(3_000)   // placeholders stop shimmering after 2.5 s
        rule.waitForIdle()
        return rule.onNodeWithTag("frame").captureToImage().asAndroidBitmap()
    }

    /** Fraction of pixels whose colour differs noticeably, or 1 when the sizes differ. */
    private fun difference(a: Bitmap, b: Bitmap): Double {
        if (a.width != b.width || a.height != b.height) return 1.0
        var diff = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            val d = maxOf(
                abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)),
                abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)),
                abs((p and 0xFF) - (q and 0xFF)),
            )
            if (d > 24) diff++
        }
        return diff.toDouble() / (a.width * a.height)
    }

    /** Compares with the reference (or records it); returns a problem, or null. */
    private fun compare(name: String, shot: Bitmap): String? {
        if (record) {
            val dir = File(inst.targetContext.cacheDir, "golden/$kind").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Log.i("PERF", "Visual $kind/$name: recorded")
            return null
        }
        val golden = runCatching { inst.context.assets.open("golden/$kind/$name.png").use(BitmapFactory::decodeStream) }.getOrNull()
        if (golden == null) {
            Log.i("PERF", "Visual $kind/$name: no reference yet")
            return null
        }
        val d = difference(shot.copy(Bitmap.Config.ARGB_8888, false), golden.copy(Bitmap.Config.ARGB_8888, false))
        Log.i("PERF", "Visual $kind/$name: %.2f%% of pixels differ".format(d * 100))
        return if (d > 0.005) "$name differs from its reference picture (%.1f%% of pixels)".format(d * 100) else null
    }

    @Test fun buildingBlocksLookTheSame() {
        start()
        val problems = mutableListOf<String>()
        val cases: List<Pair<String, @Composable () -> Unit>> = if (tv) listOf(
            "rail" to {
                // A loud background: the menu must cover it completely.
                Box(Modifier.size(120.dp, 640.dp).background(Brush.verticalGradient(listOf(Color.Magenta, Color.Cyan)))) {
                    Rail(TvDest.Section(null), Profile("main", ""), showProfile = true, chrome = TvChrome(), onSelect = {})
                }
            },
            "poster" to { TvPosterCard(sample, onFocus = {}, onClick = {}) },
            "buttons" to {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvButton("Play", Icons.Filled.PlayArrow, onClick = {}, primary = true)
                    TvButton("My List", null, onClick = {})
                }
            },
            "wide" to { TvWideCard(image = null, title = "Episode 3", subtitle = "46 min", progress = 0.4f, onClick = {}) },
        ) else listOf(
            "poster" to { PosterCard(sample, onClick = {}) },
            // The other designs of drawn posters.
            "poster_comedy" to { PosterCard(sample.copy(genres = listOf("comedy")), onClick = {}) },
            "poster_show" to { PosterCard(sample.copy(kind = Series.KIND_SHOW), onClick = {}) },
            "poster_cartoon" to { PosterCard(sample.copy(kind = Series.KIND_CARTOON), onClick = {}) },
        )
        for ((name, case) in cases) {
            val shot = capture(case)
            compare(name, shot)?.let(problems::add)
            if (name == "rail") railIsSolid(shot)?.let(problems::add)
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** The menu (88 dp wide, from the frame's 16 dp padding) is one solid colour where it has no items. */
    private fun railIsSolid(shot: Bitmap): String? {
        val density = inst.targetContext.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val railW = (88 * density).toInt()
        // The bottom strip (below the last item), at both edges and the middle: one colour, not the background.
        val y = (pad + 620 * density).toInt().coerceAtMost(shot.height - 1)
        val colours = listOf(pad + 2, pad + railW / 2, pad + railW - 3).map { shot.getPixel(it.coerceAtMost(shot.width - 1), y) }
        val first = colours.first()
        fun far(a: Int, b: Int) = maxOf(abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)), abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)),
            abs((a and 0xFF) - (b and 0xFF))) > 6
        val background = listOf(Color.Magenta.toArgb(), Color.Cyan.toArgb())
        val bad = colours.any { far(it, first) } || colours.any { c -> background.any { !far(c, it) } } ||
            maxOf(first shr 16 and 0xFF, first shr 8 and 0xFF, first and 0xFF) > 120   // the menu is dark
        Log.i("PERF", "Visual tv/rail: colours along the menu ${colours.map { Integer.toHexString(it) }}")
        return if (bad) "the TV side menu isn't solid: the background shows through" else null
    }
}
