package io.github.neoruaa.glasmio.glass

import androidx.compose.runtime.staticCompositionLocalOf

internal val FullGlassLighting: () -> Float = { 1f }

/** Draw-time lighting weight, independent of glass fill, diffusion and refraction. */
val LocalGlassLightingFraction = staticCompositionLocalOf<() -> Float> { FullGlassLighting }

internal fun (() -> Float).lightingFraction(): Float =
    invoke().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f