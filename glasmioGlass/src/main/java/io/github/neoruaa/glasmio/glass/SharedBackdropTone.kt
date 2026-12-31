package io.github.neoruaa.glasmio.glass

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * An independent glass lens can use its parent's resolved contrast tone while
 * keeping its own outline, refraction, highlight, and interaction geometry.
 */
val LocalGlassShareBackdropTone = staticCompositionLocalOf { false }