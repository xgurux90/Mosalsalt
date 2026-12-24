package app.mosalsalat.baselineprofile

import android.content.pm.PackageManager
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "app.mosalsalat"

/**
 * How fast the release build is (the "Performance" workflow runs these on a phone and a TV
 * emulator and compares them with the last run on main):
 *
 * * start-up: cold start until the first frame / until Home is fully drawn
 * * Home: frame times while scrolling (phone: flings; TV: the remote's Down / Right keys)
 * * series: opening a series page from Home and going back
 *
 * Emulators draw in software, so the numbers are for comparing runs, not for absolute speed.
 */
@RunWith(AndroidJUnit4::class)
class AppBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    private val tv: Boolean by lazy {
        InstrumentationRegistry.getInstrumentation().context.packageManager
            .hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    @Test fun startup() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.COLD,
        iterations = 8,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        firstRunDone()
        device.wait(Until.hasObject(By.scrollable(true)), 20_000)
    }

    @Test fun scrollHome() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            firstRunDone()
            device.wait(Until.hasObject(By.scrollable(true)), 20_000)
            Thread.sleep(2_000)   // artwork of the first rows
        },
    ) {
        if (tv) {
            repeat(6) { device.pressDPadDown(); Thread.sleep(350) }
            repeat(6) { device.pressDPadRight(); Thread.sleep(250) }
            repeat(6) { device.pressDPadUp(); Thread.sleep(350) }
        } else {
            repeat(3) { fling(Direction.DOWN) }
            repeat(3) { fling(Direction.UP) }
        }
    }

    /** TV only: moving quickly along the rows, as when the remote's arrow key is held. */
    @Test fun tvRowFocus() {
        org.junit.Assume.assumeTrue("TV only", tv)
        rule.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(),
            startupMode = StartupMode.WARM,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                firstRunDone()
                device.wait(Until.hasObject(By.scrollable(true)), 20_000)
                Thread.sleep(2_000)
                repeat(2) { device.pressDPadDown(); Thread.sleep(400) }
            },
        ) {
            repeat(12) { device.pressDPadRight(); Thread.sleep(120) }
            device.pressDPadDown(); Thread.sleep(200)
            repeat(12) { device.pressDPadLeft(); Thread.sleep(120) }
            Thread.sleep(600)
        }
    }

    @Test fun openSeries() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            firstRunDone()
            device.wait(Until.hasObject(By.scrollable(true)), 20_000)
            Thread.sleep(1_500)
        },
    ) {
        if (tv) {
            device.pressDPadDown(); Thread.sleep(400)
            device.pressDPadCenter()
        } else {
            // A poster on Home. A fixed spot on the screen could land on a button or a heading
            // when the layout changes.
            if (!openFirstPoster()) device.click(device.displayWidth / 3, device.displayHeight * 3 / 4)
        }
        device.waitForIdle()
        Thread.sleep(2_000)
        device.pressBack()
        device.waitForIdle()
        Thread.sleep(800)
    }

    /** Phone only: from Browse, where a full page of posters is on screen when one flies into the series. */
    @Test fun openFromBrowse() {
        org.junit.Assume.assumeFalse("phone only", tv)
        rule.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(),
            startupMode = StartupMode.WARM,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                firstRunDone()
                device.wait(Until.hasObject(By.scrollable(true)), 20_000)
                (device.findObject(By.text("Browse")) ?: device.findObject(By.text("تصفّح")))?.click()
                Thread.sleep(2_500)
            },
        ) {
            openFirstPoster()
            device.waitForIdle()
            Thread.sleep(1_500)
            device.pressBack()
            device.waitForIdle()
            Thread.sleep(800)
        }
    }
}

/** The first start shows a dedication page and a setup choice: skip both. */
internal fun MacrobenchmarkScope.firstRunDone() {
    device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), 5_000)
    repeat(2) {
        val skip = device.findObject(By.text("Skip")) ?: device.findObject(By.text("تخطٍّ"))
            ?: device.findObject(By.text("Start")) ?: device.findObject(By.text("ابدأ"))
        if (skip == null) return
        runCatching { skip.click() }
        Thread.sleep(1_500)
    }
}

/** A quick swipe in the middle of the screen. Home reaches the top of the screen, and a swipe
 *  that starts there pulls down the notification shade instead of scrolling. */
private fun MacrobenchmarkScope.fling(direction: Direction) {
    val x = device.displayWidth / 2
    val high = device.displayHeight * 3 / 10
    val low = device.displayHeight * 8 / 10
    if (direction == Direction.DOWN) device.swipe(x, low, x, high, 6) else device.swipe(x, high, x, low, 6)
    device.waitForIdle()
    Thread.sleep(300)
}

/** Opens the first poster below Home's big picture (a tap on the picture could land on its
 *  Watch now button). Posters are the tall tappable cards in the lower half of the screen. */
internal fun androidx.benchmark.macro.MacrobenchmarkScope.openFirstPoster(): Boolean {
    val poster = runCatching {
        device.findObjects(By.clickable(true)).firstOrNull {
            val b = it.visibleBounds
            b.top > device.displayHeight / 2 && b.height() > device.displayHeight / 10
        }
    }.getOrNull() ?: return false
    return runCatching { poster.click() }.isSuccess
}
