@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package mx.starsplayer.music.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.LocalGlassColors
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.applyGlassDragScale
import io.github.neoruaa.glasmio.glass.navigationGlassBackground
import io.github.neoruaa.glasmio.glass.rememberNavigationInnerShadows
import io.github.neoruaa.glasmio.ui.rememberGlasmioSurfaceTouch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.glassSurfaceOutputEpoch
import io.github.neoruaa.glasmio.glass.render.GlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.LocalGlassAdaptiveLuminanceRange
import io.github.neoruaa.glasmio.glass.render.ProvideGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.rememberBackdropLuminance
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.sampleBackdropLuminance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Use Glasmio's existing material interpolation without starting a GPU probe. */
@Composable
internal fun chromeMaterial(darkness: Float): GlassMaterialContext {
    val systemDark = isSystemInDarkTheme()
    val light = remember { starsNeutralGlassColors(false) }
    val dark = remember { starsNeutralGlassColors(true) }
    val probe = rememberBackdropLuminance()
    val t = darkness.coerceIn(0f, 1f)
    val isDark = t >= .5f
    val accentFraction = LocalStarsAccentFraction.current
    return remember(t, systemDark, probe, accentFraction) {
        val colors = if (t <= 0f) light else if (t >= 1f) dark else light.copy(
            isDark = isDark, accent = lerp(light.accent, dark.accent, t),
            content = lerp(light.content, dark.content, t),
            secondaryContent = lerp(light.secondaryContent, dark.secondaryContent, t),
            tertiaryContent = lerp(light.tertiaryContent, dark.tertiaryContent, t),
            container = lerp(light.container, dark.container, t),
            prominentContainer = lerp(light.prominentContainer, dark.prominentContainer, t),
            subtleStroke = lerp(light.subtleStroke, dark.subtleStroke, t),
            groupedBackground = lerp(light.groupedBackground, dark.groupedBackground, t),
            elevatedBackground = lerp(light.elevatedBackground, dark.elevatedBackground, t),
            separator = lerp(light.separator, dark.separator, t),
            destructive = lerp(light.destructive, dark.destructive, t),
        )
        // Descendants inherit the shared fraction, but none owns a luminance probe.
        GlassMaterialContext(systemDark, isDark, colors.withStarsAccent(accentFraction), (if (systemDark) dark else light).withStarsAccent(accentFraction),
            probe, adaptive = true, ownsLuminance = false, darkFraction = t)
    }
}

private val LocalChromeControlMaterial = compositionLocalOf<GlassMaterialContext?> { null }
/** Keep the resident glass group's resolved tone while changing its theme accent.
 * A nested covered scope consumes the same raw color and combined fraction. */
@Composable
internal fun ProvideStarsCoveredChromeAccent(
    previousColors: GlassColors, rawAccent: Color, fraction: Float, content: @Composable () -> Unit,
) {
    val shared = LocalChromeControlMaterial.current
    if (shared == null || shared.colors != previousColors || (fraction >= 1f && rawAccent == previousColors.accent)) {
        content()
    } else {
        val presented = remember(shared, rawAccent, fraction) {
            GlassMaterialContext(shared.environmentDark, shared.isDark,
                shared.colors.withStarsAccent(fraction, rawAccent),
                shared.environmentColors.withStarsAccent(fraction, rawAccent),
                shared.probe, shared.adaptive, ownsLuminance = false,
                darkFraction = shared.darkFraction, luminanceRange = shared.luminanceRange)
        }
        ProvideGlassMaterialContext(presented) {
            CompositionLocalProvider(LocalChromeControlMaterial provides presented) { content() }
        }
    }
}

@Composable
internal fun currentChromeControlMaterial(): GlassMaterialContext =
    checkNotNull(LocalChromeControlMaterial.current)

/** Capture the displayed group recipe, not its target or the system theme. */
internal class ChromeTransitionMaterial<T : Any> {
    private var current: T? = null
    var frozen: T? by mutableStateOf(null)
        private set

    fun observe(material: T) { current = material }
    fun begin() { frozen = current }
    fun finish() { frozen = null }
}

/** Mixed pages take one short, debounced reading per group when movement settles. */
@Composable
internal fun ChromeControlGroup(
    backdrop: Backdrop, sharedDarkness: (() -> Float)?, adaptive: Boolean, sampleKey: Any, settled: Boolean,
    sampleRegion: BoxScope.() -> Modifier,
    onMaterialResolved: ((GlassMaterialContext) -> Unit)? = null,
    retainDynamicTone: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val original = LocalGlassAppearance.current
    val covered = LocalStarsGlassCovered.current
    val enabled = adaptive || sharedDarkness != null
    val appearance = remember(original, enabled, covered) { original.copy(adaptiveColorScheme = enabled && !covered) }
    var sampledDarkness by remember(sampleKey, systemDark) { mutableStateOf<Float?>(null) }
    val latestSharedDarkness by rememberUpdatedState(sharedDarkness)
    val latestAdaptive by rememberUpdatedState(adaptive)
    val latestSampledDarkness by rememberUpdatedState(sampledDarkness)
    val liveDarkness = remember { Animatable(sharedDarkness?.invoke() ?: if (systemDark) 1f else 0f) }
    LaunchedEffect(liveDarkness, retainDynamicTone) {
        // Explicit route colors already own the exact animation clock. Retain this
        // displayed fraction across a route/probe handoff and interpolate each new
        // optical reading rather than resetting to the system endpoint mid-motion.
        snapshotFlow {
            latestSharedDarkness?.invoke()?.let { it to true }
                ?: if (latestAdaptive) latestSampledDarkness?.let { it to false } else null
        }.collectLatest { request ->
            if (request != null) {
                val (tone, followsRoute) = request
                if (followsRoute) liveDarkness.snapTo(tone.coerceIn(0f, 1f))
                else liveDarkness.animateTo(tone, tween(if (retainDynamicTone) 160 else 235))
            }
        }
    }
    val canRead = !covered && adaptive && sharedDarkness == null && original.usesBackdrop
    var probeEpoch by remember(sampleKey, canRead, settled) { mutableIntStateOf(0) }
    val probe = key(sampleKey, canRead, settled, probeEpoch) { rememberBackdropLuminance() }
    var reading by remember(probe) { mutableStateOf(false) }
    LaunchedEffect(probe, canRead, settled) {
        if (!canRead) return@LaunchedEffect
        // Read immediately as the motion begins, then at a bounded cadence only
        // during movement. There is never a probe attached every rendered frame.
        reading = true
        try {
            val value = withTimeoutOrNull(115) { snapshotFlow { probe.value }.filterNotNull().first() }
            if (value != null) {
                if (value < .31f) sampledDarkness = 1f
                else if (value > .56f) sampledDarkness = 0f
            }
        } finally { reading = false }
        // The tone itself animates for 160/235ms. Sampling faster repeatedly restarts
        // that animation and adds needless GPU readback pressure while the list moves.
        // The first motion sample and the final settled sample remain immediate.
        if (!settled) { delay(if (retainDynamicTone) 160 else 235); probeEpoch++ }
    }
    CompositionLocalProvider(
        LocalGlassAppearance provides appearance,
        LocalGlassAdaptiveLuminanceRange provides null,
    ) {
        val material = when {
            sharedDarkness != null -> chromeMaterial(sharedDarkness.invoke())
            adaptive -> chromeMaterial(liveDarkness.value)
            else -> rememberGlassMaterialContext(inheritLuminance = false)
        }

        if (onMaterialResolved != null) SideEffect { onMaterialResolved(material) }
        Box(Modifier.fillMaxSize()) {
            if (canRead && reading) Box(sampleRegion().sampleBackdropLuminance(backdrop, probe))
            ProvideGlassMaterialContext(material) {
                val rawAccent = if (enabled) {
                    val light = starsNeutralGlassColors(false).accent
                    val dark = starsNeutralGlassColors(true).accent
                    lerp(light, dark, material.darkFraction)
                } else LocalStarsRawAccent.current ?: material.colors.accent
                CompositionLocalProvider(LocalChromeControlMaterial provides material,
                    LocalStarsRawAccent provides rawAccent) { content() }
            }
        }
    }
}
/** Standalone GlassSurface normally opens its own luminance probe. Shared chrome
 * follows its control group's resolved recipe and keeps the live refractive backdrop. */
@Composable
internal fun SharedChromeSurface(
    onClick: (() -> Unit)?, sharePalette: Boolean, cancelPressFeedback: Boolean,
    modifier: Modifier, shape: Shape, materialOverride: GlassMaterialContext? = null,
    sampleBackdrop: Boolean = true,
    retainAppearanceTopology: Boolean = false,
    preserveNativeContentHost: Boolean = false,
    backdropOverride: Backdrop? = null,

    content: @Composable BoxScope.() -> Unit,
) {
    val latest = rememberUpdatedState(content)
    val retained = remember { movableContentOf<BoxScope> { scope -> latest.value(scope) } }
    val shared = materialOverride ?: LocalChromeControlMaterial.current
    if (!sharePalette || shared == null) {
        GlassSurface(onClick = onClick, cancelPressFeedback = cancelPressFeedback,
            modifier = modifier, style = StarsGlass.controlStyle, shape = shape, sampleBackdrop = sampleBackdrop) { retained(this) }
    } else {
        val localAppearance = LocalGlassAppearance.current
        val appearance = if (materialOverride != null) localAppearance.copy(adaptiveColorScheme = shared.adaptive && !LocalStarsGlassCovered.current)
            else localAppearance
        val backdrop = backdropOverride ?: LocalGlassBackdrop.current

        val touch = rememberGlasmioSurfaceTouch()
        val shadows = rememberNavigationInnerShadows(appearance.usesBackdrop)
        val pressed = remember(touch) { derivedStateOf { touch.highlight.pressProgress } }
        // The Glass renderer already rebinds its GPU layers via outputRevision.
        // A native child (the AMLBG TextureView) must not detach when the
        // window regains HDR headroom after a system shade or app transition.
        val opticalEpoch = if (preserveNativeContentHost) 0 else glassSurfaceOutputEpoch()
        key(opticalEpoch) { Box(modifier
            .then(touch.inputModifier(enabled = onClick != null))
            .then(if (sampleBackdrop) Modifier.navigationGlassBackground(
                backdrop = backdrop, shape = { shape }, containerColor = shared.colors.container,
                navigationMaterial = appearance.usesBackdrop, innerShadows = shadows,
                isDark = shared.isDark, pressProgressState = pressed, appearance = appearance,
                materialContext = shared,
                retainAppearanceTopology = retainAppearanceTopology,
                layerBlock = { applyGlassDragScale(pressed.value, Offset.Zero, nativeButtonLift = true) },
            ) else Modifier)
            .clip(shape)
            .then(touch.targetModifier()).then(touch.glowModifier(shared.isDark))
            .then(if (onClick != null) Modifier.clickable(interactionSource = null, indication = null,
                role = Role.Button, onClick = onClick) else Modifier),
        ) { retained(this) } }
    }
}