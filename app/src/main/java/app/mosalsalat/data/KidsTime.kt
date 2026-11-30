package app.mosalsalat.data

import android.content.Context
import androidx.core.content.edit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Daily viewing limit for kids profiles (all kids profiles together, per day).
 * The players count seconds of actual playback; when the day's time is used up they
 * pause and ask for the parent PIN, which adds more time for today.
 */
class KidsTime(context: Context) {
    private val prefs = context.getSharedPreferences("kids_time", Context.MODE_PRIVATE)

    /** Minutes allowed per day; 0 = no limit. */
    var dailyMinutes: Int
        get() = prefs.getInt("daily", 0)
        set(v) = prefs.edit { putInt("daily", v) }

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun rollOver() {
        if (prefs.getString("day", null) != today()) {
            prefs.edit { putString("day", today()); putInt("used", 0); putInt("extra", 0) }
        }
    }

    /** Seconds watched today. */
    val usedSeconds: Int get() { rollOver(); return prefs.getInt("used", 0) }

    fun add(seconds: Int) {
        if (seconds <= 0) return
        rollOver()
        prefs.edit { putInt("used", prefs.getInt("used", 0) + seconds) }
    }

    /** Seconds left today, or null when there is no limit. */
    fun remainingSeconds(): Int? {
        val limit = dailyMinutes.takeIf { it > 0 } ?: return null
        rollOver()
        return (limit + prefs.getInt("extra", 0)) * 60 - prefs.getInt("used", 0)
    }

    fun isUsedUp(): Boolean = (remainingSeconds() ?: 1) <= 0

    /** A parent allows [minutes] more for today. */
    fun extend(minutes: Int) {
        rollOver()
        prefs.edit { putInt("extra", prefs.getInt("extra", 0) + minutes) }
    }

    companion object {
        val CHOICES = listOf(0, 30, 60, 90, 120)
        const val EXTEND_MINUTES = 30
    }
}

/**
 * Counts one player's playback for [KidsTime]: feed it the player's current second;
 * it returns true once today's time is used up. Saves every few seconds, not each one.
 */
class KidsMeter(private val time: KidsTime) {
    private var lastSecond = -1
    private var pending = 0

    fun tick(second: Int): Boolean {
        if (lastSecond >= 0 && second - lastSecond == 1) pending++   // seeking doesn't count
        lastSecond = second
        if (pending >= 10) flush()
        val left = time.remainingSeconds() ?: return false
        return left - pending <= 0
    }

    fun flush() {
        time.add(pending)
        pending = 0
    }
}
