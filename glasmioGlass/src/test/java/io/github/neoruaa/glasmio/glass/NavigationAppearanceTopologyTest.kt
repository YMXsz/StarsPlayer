package io.github.neoruaa.glasmio.glass

import org.junit.Assert.*
import org.junit.Test

class NavigationAppearanceTopologyTest {
    @Test fun adaptiveChromeRetainsIdenticalEndpointRecipes() {
        val light = NavigationMaterialRecipe.resolve(false, null)
        val dark = NavigationMaterialRecipe.resolve(true, null)
        for (fraction in listOf(0f, .01f, .5f, .99f, 1f)) {
            val recipe = NavigationMaterialRecipe.resolve(fraction, null, retainAppearanceTopology = true)
            assertTrue(recipe.copy(darkFraction = 0f, appearanceAlternate = null).matches(light))
            assertTrue(requireNotNull(recipe.appearanceAlternate).matches(dark))
            assertEquals(fraction, recipe.darkFraction, 0f)
        }
    }

    @Test fun adaptiveBottomProgramsDoNotChangeTopologyAtToneEndpoints() {
        for (press in listOf(null, NativeGlassPressGlow(null))) {
            val topologies = listOf(0f, .01f, .5f, .99f, 1f).map { fraction ->
                NativeGlassCompletion(
                    NavigationMaterialRecipe.resolve(fraction, null, retainAppearanceTopology = true),
                    isDark = fraction >= .5f,
                    clearFraction = 0f,
                    pressGlow = press,
                ).programTopology()
            }
            assertEquals(1, topologies.distinct().size)
            assertTrue(topologies.first().hasTargetAppearance)
            assertEquals(press != null, topologies.first().hasPressGlow)
        }
    }

    @Test fun ordinaryNonAdaptiveControlsKeepSpecializedEndpointPrograms() {
        assertNull(NavigationMaterialRecipe.resolve(0f, null).appearanceAlternate)
        assertNull(NavigationMaterialRecipe.resolve(1f, null).appearanceAlternate)
        assertNotNull(NavigationMaterialRecipe.resolve(.5f, null).appearanceAlternate)
    }

    @Test fun onboardingVerticalHdrIsAnOptInShaderVariant() {
        val recipe = NavigationMaterialRecipe.resolve(false, null)
        val base = NativeGlassCompletion(recipe, isDark = false, clearFraction = 0f)
        val standard = base.programTopology()
        val welcome = base.copy(verticalHdrOnly = true).programTopology()
        assertFalse(standard.verticalHdrOnly)
        assertTrue(welcome.verticalHdrOnly)
        assertEquals(standard, welcome.copy(verticalHdrOnly = false))
        assertNotEquals(standard.cacheKey, welcome.cacheKey)
        assertFalse(nativeGlassCompletionShader(standard).contains("verticalHdrWeight"))
        assertTrue(nativeGlassCompletionShader(welcome).contains("max(visibleRgb - 1.0"))
        assertTrue(nativeGlassCompletionShader(welcome, twoRateSample = true).contains("verticalHdrWeight"))
    }
    @Test fun neutralDarkCalibrationPreservesClearTintedAndLightRecipes() {
        val dark = NavigationMaterialRecipe.resolve(true, NavigationGlassMaterial.RegularSmall)
        assertEquals(.165f, dark.black, .0001f)
        val bottom = NavigationMaterialRecipe.resolve(1f, null, retainAppearanceTopology = true, sharedBottomFace = true)
        assertEquals(.158f, requireNotNull(bottom.appearanceAlternate).black, .0001f)
        assertEquals(1.125f, dark.white, .0001f)
        assertEquals(.4f, NavigationMaterialRecipe.resolve(false, null).black, .0001f)
        assertEquals(.125f, NavigationMaterialRecipe.resolve(true, NavigationGlassMaterial.Clear).black, .0001f)
        assertEquals(.125f, NavigationMaterialRecipe.resolve(true, null,
            prominentTint = androidx.compose.ui.graphics.Color.Blue).black, .0001f)
        assertEquals(.125f, NavigationMaterialRecipe.resolve(true, null,
            materialTint = androidx.compose.ui.graphics.Color.Red).black, .0001f)
    }
}
