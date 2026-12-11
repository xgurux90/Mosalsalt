package app.mosalsalat

import app.mosalsalat.util.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreezeReportTest {
    private fun frame(cls: String, method: String = "run") = StackTraceElement(cls, method, "F.java", 1)

    // The freeze from issue #46: the main thread waits for the graphics thread to draw a frame.
    private val drawing = arrayOf(
        frame("android.graphics.HardwareRenderer", "nSyncAndDrawFrame"),
        frame("android.graphics.HardwareRenderer", "syncAndDrawFrame"),
        frame("android.view.ThreadedRenderer", "draw"),
        frame("android.view.ViewRootImpl", "draw"),
    ) + Array(30) { frame("android.view.Choreographer", "doFrame$it") } +
        frame("app.mosalsalat.MainActivity", "onCreate") +
        Array(10) { frame("android.os.Looper", "loop$it") }

    @Test fun drawingFreezeIsRecognised() {
        assertTrue(CrashLog.isStuckDrawing(drawing))
        assertFalse(CrashLog.isStuckDrawing(arrayOf(frame("java.lang.Thread", "sleep"), frame("app.mosalsalat.X"))))
    }

    @Test fun shortStackKeepsTopAndAppLines() {
        val s = CrashLog.shortStack(drawing, top = 10).lines()
        assertEquals(12, s.size)   // 10 top lines, 1 app line, 1 "left out" line
        assertTrue(s[0].contains("nSyncAndDrawFrame"))
        assertTrue(s[10].contains("app.mosalsalat.MainActivity"))
        assertTrue(s[11].contains("${drawing.size - 11} Android lines left out"))
    }

    @Test fun shortStackOfShortTrace() {
        val s = CrashLog.shortStack(arrayOf(frame("a.B")), top = 10)
        assertEquals("\tat a.B.run(F.java:1)", s)
    }
}
