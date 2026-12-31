package io.github.neoruaa.glasmio.glass.render

import io.github.neoruaa.glasmio.core.defaultGlassColors
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class CoveredGlassToneTest {
    @Test fun lightThemeDarkPageRetainsToneWithoutLuminanceOwner() {
        val light = defaultGlassColors(false, Color.Blue)
        val dark = defaultGlassColors(true, Color.Blue)
        val probe = BackdropLuminance()
        val context = GlassMaterialContext(false, true, dark, light, probe, true, true, .9f)
        assertSame(probe, context.luminanceState)
        val held = context.retainingToneWithoutSampling()
        assertNull(held.luminanceState)
        assertTrue(held.isDark)
        assertFalse(held.environmentDark)
        assertEquals(.9f, held.darkFraction, 0f)
        assertEquals(dark, held.colors)
        assertSame(held, held.retainingToneWithoutSampling())
    }
}