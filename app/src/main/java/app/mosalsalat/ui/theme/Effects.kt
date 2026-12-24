package app.mosalsalat.ui.theme

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.mosalsalat.LocalContainer
import app.mosalsalat.ui.components.rememberReducedMotion
import app.mosalsalat.util.DeviceClass

/** How much show a device gets. Screens ask for this; none of them decides by itself. */
enum class Effects {
    /** Everything. */
    FULL,

    /** Colours and short movements, nothing that keeps running (small devices, TV light mode, battery saver). */
    LIGHT,

    /** Nothing moves by itself (animations are off in the phone's settings). */
    STILL,
}

internal fun effectsLevel(lowMemory: Boolean, tvLight: Boolean, powerSave: Boolean, reducedMotion: Boolean): Effects = when {
    reducedMotion -> Effects.STILL
    lowMemory || tvLight || powerSave -> Effects.LIGHT
    else -> Effects.FULL
}

@Composable
fun rememberEffects(): Effects {
    val context = LocalContext.current
    val settings = LocalContainer.current.settings
    val reduced = rememberReducedMotion()
    return remember(reduced) {
        val power = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        effectsLevel(DeviceClass.lowMemory(context), settings.tvLight, power?.isPowerSaveMode == true, reduced)
    }
}
