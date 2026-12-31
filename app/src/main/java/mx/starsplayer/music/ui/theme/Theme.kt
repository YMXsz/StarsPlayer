package mx.starsplayer.music.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.ui.ProvideGlasmioMixedTextCache
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.neoruaa.glasmio.scaffold.LocalPageOverscrollFactory
import top.yukonga.miuix.kmp.utils.MiuixOverscrollFactory

// Content clicks keep their semantics and gestures without painting a pressed background.
private object NoContentPressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource) = object : Modifier.Node() {}
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = javaClass.hashCode()
}

/** Standard black-page secondary ink and separators calibrated against the
 * supplied iOS library screen. Cover-driven and player-specific palettes
 * retain their own contrast recipes. */
internal fun starsNeutralGlassColors(dark: Boolean) =
    defaultGlassColors(dark, glasmioColorScheme(dark).primary).let { colors ->
        if (dark) colors.copy(
            secondaryContent = Color(0xFF909090),
            separator = Color(0x26FFFFFF),
        ) else colors
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarsPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    glassDarkness: (() -> Float)? = null,
    usePageGlassPalette: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = remember(darkTheme) { glasmioColorScheme(darkTheme) }
    val light = remember { starsNeutralGlassColors(false) }
    val dark = remember(usePageGlassPalette) { if (usePageGlassPalette) defaultGlassColors(true, glasmioColorScheme(true).primary) else starsNeutralGlassColors(true) }
    val t = glassDarkness?.invoke()?.coerceIn(0f, 1f) ?: if (darkTheme) 1f else 0f
    val rawColors = if (t <= 0f) light else if (t >= 1f) dark else light.copy(
        isDark = darkTheme,
        accent = lerp(light.accent, dark.accent, t),
        content = lerp(light.content, dark.content, t),
        secondaryContent = lerp(light.secondaryContent, dark.secondaryContent, t),
        container = lerp(light.container, dark.container, t),
        prominentContainer = lerp(light.prominentContainer, dark.prominentContainer, t),
        subtleStroke = lerp(light.subtleStroke, dark.subtleStroke, t),
        groupedBackground = lerp(light.groupedBackground, dark.groupedBackground, t),
        elevatedBackground = lerp(light.elevatedBackground, dark.elevatedBackground, t),
        separator = lerp(light.separator, dark.separator, t),
        tertiaryContent = lerp(light.tertiaryContent, dark.tertiaryContent, t),
        destructive = lerp(light.destructive, dark.destructive, t),
    )
    val colors = rawColors.withStarsAccent(LocalStarsAccentFraction.current)
    val normalAppearance = if (usePageGlassPalette) StarsGlass.pagePaletteAppearance else StarsGlass.appearance
    val covered = LocalStarsGlassCovered.current
    val appearance = if (covered) normalAppearance.coveredGlassAppearance() else normalAppearance
    GlasmioTheme(isDark = darkTheme, colorScheme = scheme, colors = colors, appearance = appearance) {
        CompositionLocalProvider(
            LocalStarsRawAccent provides rawColors.accent,
            LocalIndication provides NoContentPressIndication,
            LocalOverscrollFactory provides (LocalPageOverscrollFactory.current ?: MiuixOverscrollFactory),
            LocalRippleConfiguration provides null,
        ) { ProvideGlasmioMixedTextCache(content) }
    }
}

/** Player popups sit on an artwork-driven dark scene even when the app is light.
 * Scope this to the popup/anchor, not the animated main chrome behind the player. */
@Composable
internal fun PlayerGlassMenuTheme(content: @Composable () -> Unit) {
    val scheme = remember { glasmioColorScheme(true) }
    val colors = remember { defaultGlassColors(true, scheme.primary) }
    val appearance = GlasmioTheme.appearance.copy(adaptiveColorScheme = false)
    CompositionLocalProvider(
        LocalStarsAccentFraction provides 1f,
        LocalStarsRawAccent provides colors.accent,
        io.github.neoruaa.glasmio.glass.render.LocalGlassRetainInheritedTone provides false,
        io.github.neoruaa.glasmio.ui.LocalFixedDarkMenu provides true,
    ) {
        GlasmioTheme(isDark = true, colorScheme = scheme, colors = colors, appearance = appearance) {
            io.github.neoruaa.glasmio.glass.render.ProvideFixedGlassMaterial(colors, content)
        }
    }
}