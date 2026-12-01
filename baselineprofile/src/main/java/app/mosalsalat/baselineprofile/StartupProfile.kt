package app.mosalsalat.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
            if (skip != null) skip.click() else if (device.findObject(By.scrollable(true)) == null) device.pressBack()
            Thread.sleep(1_500)
        }
        device.wait(Until.hasObject(By.scrollable(true)), 20_000)
        device.findObject(By.scrollable(true))?.let { list ->
            repeat(3) { list.fling(Direction.DOWN); device.waitForIdle() }
            list.fling(Direction.UP)
        }
        for (tab in listOf(listOf("Browse", "تصفّح"), listOf("Search", "بحث"), listOf("My List", "قائمتي"), listOf("Home", "الرئيسية"))) {
            tab.firstNotNullOfOrNull { device.findObject(By.text(it)) }?.click()
            device.waitForIdle()
            Thread.sleep(1_000)
        }
    }
}
