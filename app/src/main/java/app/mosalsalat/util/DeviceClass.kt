package app.mosalsalat.util

import android.app.ActivityManager
import android.content.Context

/** How much the device can take. */
object DeviceClass {
    /** Android says "low RAM", or under about 2.5 GB in all (many TV boxes have 1–2 GB). */
    fun lowMemory(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return info.totalMem in 1 until 2_500L * 1024 * 1024
    }
}
