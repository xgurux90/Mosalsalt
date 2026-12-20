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
    runCatching { device.findObject(By.scrollable(true))?.fling(direction) }
    device.waitForIdle()
    Thread.sleep(500)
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
        // The screen redraws as artwork arrives: look the list up again for every move.
        repeat(3) { fling(Direction.DOWN) }
        // The bottom bar slides away while Home scrolls down: scroll back up until it shows.
        val firstTab = listOf("Browse", "تصفّح")
        repeat(4) {
            if (firstTab.any { device.hasObject(By.text(it)) }) return@repeat
            fling(Direction.UP)
        }
        for (tab in listOf(firstTab, listOf("Search", "بحث"), listOf("My List", "قائمتي"), listOf("Home", "الرئيسية"))) {
            runCatching { tab.firstNotNullOfOrNull { device.findObject(By.text(it)) }?.click() }
            device.waitForIdle()
            Thread.sleep(1_000)
        }
        // A series page: the first series on Home, then back.
        device.wait(Until.hasObject(By.scrollable(true)), 10_000)
        runCatching { device.findObject(By.scrollable(true))?.findObject(By.clickable(true))?.click() }
        device.waitForIdle()
        Thread.sleep(2_000)
        device.pressBack()
        device.waitForIdle()
    }
}
