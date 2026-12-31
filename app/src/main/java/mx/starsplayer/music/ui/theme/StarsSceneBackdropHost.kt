package mx.starsplayer.music.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import android.os.Build
import android.view.Window
import io.github.neoruaa.glasmio.glass.render.configureGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.observeGlassDynamicRange
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.LocalGlassColors
import androidx.compose.ui.draw.drawWithContent
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassLightingFraction
import io.github.neoruaa.glasmio.glass.render.LocalGlassRetainInheritedTone
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition

internal val LocalStarsGlassCovered = compositionLocalOf { false }
// A single visual accent weight follows optical coverage; semantic enabled/selected
// states and ordinary content colors are independent. Keep the original accent
// separate so nested resident surfaces never apply the fade twice.
internal val LocalStarsAccentFraction = compositionLocalOf { 1f }
internal val LocalStarsRawAccent = compositionLocalOf<Color?> { null }

internal fun starsAccentFraction(parent: Float, own: Float): Float =
    minOf(parent.coerceIn(0f, 1f), own.coerceIn(0f, 1f))

internal fun GlassColors.withStarsAccent(fraction: Float, rawAccent: Color = accent): GlassColors {
    val target = when {
        fraction <= 0f -> secondaryContent
        fraction >= 1f -> rawAccent
        else -> lerp(secondaryContent, rawAccent, fraction)
    }
    return if (target == accent) this else copy(accent = target)
}

internal fun coveredGlassLightingFraction(covered: Boolean): Float = if (covered) 0f else 1f

// Keep the resident backdrop covered while it animates, but restore the lens
// lighting at the beginning of a committed dismissal, before it is revealed.
internal fun overlaySuppressesGlassLighting(covered: Boolean, closing: Boolean): Boolean =
    covered && !closing

/** The two full-sheet dialog windows own their actual foreground glass HDR output. */
@Composable
internal fun StarsForegroundGlassWindow(window: Window?) {
    DisposableEffect(window) {
        val observation = window?.takeIf { Build.VERSION.SDK_INT >= 35 }?.let {
            if (configureGlassDynamicRange(it, hdrEnabled = true, desiredHeadroom = 0f).hdrRequested)
                observeGlassDynamicRange(it) else null
        }
        onDispose { observation?.close() }
    }
}

/** Keep the real background and lens, but bias the existing Clear-to-Tinted recipe. */
internal fun GlassAppearance.coveredGlassAppearance() = copy(
    glassDiffusion = .75f,
    adaptiveColorScheme = false,
)

/** Change only how a resident background is painted; it is not an outgoing destination. */
@Composable
internal fun StarsCoveredGlass(
    covered: Boolean,
    lightingCovered: Boolean = covered,
    content: @Composable () -> Unit,
) {
    val normal = LocalGlassAppearance.current
    val appearance = remember(normal, covered) {
        if (covered) normal.coveredGlassAppearance()
        else normal
    }
    val inheritedLighting = LocalGlassLightingFraction.current
    // Optical highlights and shadows disappear at the start of coverage, not along
    // the sheet progress. The existing scrim alone continues its animated fade.
    val lighting = remember(inheritedLighting, lightingCovered) {
        if (lightingCovered) ({ coveredGlassLightingFraction(true) })
        else inheritedLighting
    }
    val inheritedFraction = LocalStarsAccentFraction.current
    val currentColors = LocalGlassColors.current
    val rawAccent = LocalStarsRawAccent.current ?: currentColors.accent
    val ownFraction = animateFloatAsState(
        targetValue = if (lightingCovered || !normal.usesBackdrop) 0f else 1f,
        animationSpec = tween(180), label = "Resident theme accent",
    )
    val fraction = starsAccentFraction(inheritedFraction, ownFraction.value)
    val presentedColors = currentColors.withStarsAccent(fraction, rawAccent)
    CompositionLocalProvider(
        LocalStarsAccentFraction provides fraction,
        LocalStarsRawAccent provides rawAccent,
        LocalGlassColors provides presentedColors,
        LocalStarsGlassCovered provides covered,
        LocalGlassRetainInheritedTone provides covered,
        LocalGlassLightingFraction provides lighting,
        LocalGlassAppearance provides appearance,
    ) {
        ProvideStarsCoveredChromeAccent(currentColors, rawAccent, fraction, content)
    }
}

/**
 * Normal navigation samples the live page display list already recorded for the toolbar.
 * Do not record a second full-screen layer that also includes the toolbar's own refraction and
 * the status mask: that makes each bottom lens walk and prepare the top compositing tree.
 * Keep the composite source for opening, expanded and closing player scenes.
 */
@Composable
internal fun StarsSceneBackdropHost(
    modifier: Modifier,
    pageBackdrop: LayerBackdrop,
    needsCompositedBackdrop: Boolean,
    pageFullyOccluded: Boolean = false,
    backgroundCovered: Boolean,
    lightingCovered: Boolean,
    sampledContent: @Composable BoxScope.(LayerBackdrop) -> Unit,
    overlayContent: @Composable BoxScope.(LayerBackdrop) -> Unit,
) {
    val composite = rememberLayerBackdrop()
    val overlayBackdrop = if (needsCompositedBackdrop) composite else pageBackdrop
    Box(modifier) {
        Box(
            Modifier.fillMaxSize()
                // Never traverse hidden page display lists while the opaque player is at rest.
                // This is draw-only: keep the page composition and layout, and restore it
                // immediately when the closing or drag transition begins.
                .drawWithContent { if (!pageFullyOccluded) drawContent() }
                .conditionalLayerBackdrop(composite, captureEnabled = needsCompositedBackdrop, reuseContent = true)
                .trackBackdropPosition(composite),
        ) {
            // The recorded page must continue sampling its own page backdrop.
            // Switching it to the composited scene when the player opens both
            // invalidated the entire tab and made its lenses sample their own
            // composite. Only the overlay above this recording needs that scene.
            CompositionLocalProvider(
                LocalGlassBackdrop provides pageBackdrop,
                LocalBlurBackdrop provides pageBackdrop,
            ) {
                StarsCoveredGlass(backgroundCovered, lightingCovered) { sampledContent(pageBackdrop) }
            }
        }
        CompositionLocalProvider(
            LocalGlassBackdrop provides overlayBackdrop,
            LocalBlurBackdrop provides overlayBackdrop,
        ) { overlayContent(overlayBackdrop) }
    }
}
