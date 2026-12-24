package app.mosalsalat.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class EffectsTest {
    @Test fun theDeviceDecides() {
        assertEquals(Effects.FULL, effectsLevel(lowMemory = false, tvLight = false, powerSave = false, reducedMotion = false))
        assertEquals(Effects.LIGHT, effectsLevel(lowMemory = true, tvLight = false, powerSave = false, reducedMotion = false))
        assertEquals(Effects.LIGHT, effectsLevel(lowMemory = false, tvLight = true, powerSave = false, reducedMotion = false))
        assertEquals(Effects.LIGHT, effectsLevel(lowMemory = false, tvLight = false, powerSave = true, reducedMotion = false))
        assertEquals(Effects.STILL, effectsLevel(lowMemory = true, tvLight = true, powerSave = true, reducedMotion = true))
    }
}
