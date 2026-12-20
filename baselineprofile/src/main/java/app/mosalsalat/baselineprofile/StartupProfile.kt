package app.mosalsalat.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private fun androidx.benchmark.macro.MacrobenchmarkScope.fling(direction: Direction) {
    runCatching {
        device.findObject(By.scrollable(true))?.run {
            // Home reaches the top of the screen: a swipe that starts there pulls down the
            // notification shade instead of scrolling. Keep it away from both edges.
            setGestureMargins(0, device.displayHeight / 6, 0, device.displayHeight / 8)
            fling(direction)
        }
    }
    device.waitForIdle()
    Thread.sleep(500)
}

/** One line in the device log (the workflow prints it): what is on screen at [step]. */
private fun androidx.benchmark.macro.MacrobenchmarkScope.note(step: String) {
    val texts = runCatching {
        device.findObjects(By.text(java.util.regex.Pattern.compile(".+"))).take(14).joinToString(" | ") {
            val b = it.visibleBounds
            "${it.text.take(24)}@${b.centerX()},${b.centerY()}"
        }
    }.getOrElse { "(${it.javaClass.simpleName})" }
    android.util.Log.i("BaselineJourney", "$step: pkg=${device.currentPackageName} texts=$texts")
}

/** The viewer's first minute: start, Home, scrolling, the other tabs. */
@RunWith(AndroidJUnit4::class)
class StartupProfile {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun startup() = rule.collect(packageName = "app.mosalsalat", includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        // First start: the dedication page, then the setup choice; skip both.
        device.wait(Until.hasObject(By.pkg("app.mosalsalat").depth(0)), 5_000)
        Thread.sleep(2_000)
        repeat(2) {
            val skip = device.findObject(By.text("Skip")) ?: device.findObject(By.text("تخطٍّ"))
            runCatching { if (skip != null) skip.click() else if (device.findObject(By.scrollable(true)) == null) device.pressBack() }
            Thread.sleep(1_500)
        }
        device.wait(Until.hasObject(By.scrollable(true)), 20_000)
        note("home")
        // The screen redraws as artwork arrives: look the list up again for every move.
        repeat(3) { fling(Direction.DOWN) }
        // The bottom bar slides away while Home scrolls down: scroll back up until it shows.
        val firstTab = listOf("Browse", "تصفّح")
        repeat(4) {
            if (firstTab.any { device.hasObject(By.text(it)) }) return@repeat
            fling(Direction.UP)
        }
        note("before tabs")
        for (tab in listOf(firstTab, listOf("Search", "بحث"), listOf("My List", "قائمتي"), listOf("Home", "الرئيسية"))) {
            val found = runCatching {
                fun find() = tab.firstNotNullOfOrNull { device.findObject(By.text(it)) }
                // Search opens the keyboard, which covers the bar: Back closes it.
                (find() ?: run { device.pressBack(); device.waitForIdle(); Thread.sleep(500); find() })?.also { it.click() }
            }
            device.waitForIdle()
            Thread.sleep(1_000)
            note("tab ${tab[0]} found=${found.getOrNull() != null} error=${found.exceptionOrNull()?.javaClass?.simpleName}")
        }
        // A series page: the first series on Home, then back.
        device.wait(Until.hasObject(By.scrollable(true)), 10_000)
        runCatching { device.findObject(By.scrollable(true))?.findObject(By.clickable(true))?.click() }
        device.waitForIdle()
        Thread.sleep(2_000)
        note("series")
        device.pressBack()
        device.waitForIdle()
    }
}
