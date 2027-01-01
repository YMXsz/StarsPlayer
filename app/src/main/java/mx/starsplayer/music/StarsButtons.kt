package mx.starsplayer.music

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import mx.starsplayer.music.ui.theme.StarsGlass

/** App button entry points. A page owns the action, placement and current state, not the touch target or stock glyph. */
internal fun Modifier.starsButtonAction(
    enabled: Boolean = true,
    feedback: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = if (feedback) clickable(enabled = enabled, role = role, onClick = onClick)
else clickable(interactionSource = null, indication = null, enabled = enabled, role = role, onClick = onClick)

internal fun Modifier.starsButtonAction(
    enabled: Boolean,
    interactionSource: MutableInteractionSource,
    indication: Indication?,
    onClick: () -> Unit,
): Modifier = clickable(enabled = enabled, interactionSource = interactionSource, indication = indication,
    role = Role.Button, onClick = onClick)

@Composable
internal fun StarsActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    feedback: Boolean = true,
    role: Role? = Role.Button,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) = Box(modifier.starsButtonAction(enabled, feedback, role, onClick),
    contentAlignment = contentAlignment, content = content)

/** The same button surface is used for circular or pill controls; bounds are supplied by the caller. */
@Composable
internal fun StarsPillButton(
    modifier: Modifier,
    fill: Color,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val face = modifier.clip(CircleShape).background(fill)
    Box(if (onClick == null) face else face.starsButtonAction(enabled = enabled, role = role, onClick = onClick),
        contentAlignment = Alignment.Center, content = content)
}

@Composable
internal fun StarsPlaybackPill(
    shuffle: Boolean,
    modifier: Modifier,
    fill: Color,
    ink: Color,
    iconSize: Dp,
    gap: Dp,
    labelSize: TextUnit,
    onClick: () -> Unit,
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    Row(
        modifier.clip(CircleShape).background(fill).starsButtonAction(onClick = onClick).padding(innerPadding),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shuffle) PlaybackShuffleGlyph(tint = ink)
        else SfIcon("play.fill", null, size = iconSize, tint = ink)
        Text(stringResource(if (shuffle) R.string.library_shuffle_play else R.string.player_play),
            color = ink, fontSize = labelSize, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun StarsLabelButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) = TextButton(onClick = onClick, modifier = modifier, content = content)

@Composable
internal fun StarsAudioAccessButton(onClick: () -> Unit) =
    StarsLabelButton(onClick) { Text(stringResource(R.string.grant_audio_access)) }

internal enum class StarsButtonIcon(@DrawableRes val drawable: Int) {
    More(R.drawable.icon_more_custom),
    Close(R.drawable.icon_ref_close),
    Done(R.drawable.icon_ref_done),
}

@Composable
internal fun StarsButtonGlyph(
    icon: StarsButtonIcon, description: String?, size: Dp, tint: Color,
    modifier: Modifier = Modifier,
) = Icon(painterResource(icon.drawable), description, modifier.size(size), tint = tint)

@Composable
internal fun StarsMoreButton(
    onClick: () -> Unit,
    modifier: Modifier,
    size: Dp,
    tint: Color,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    amll: Boolean = false,
) = StarsActionButton(onClick, modifier, enabled, feedback = false, role = null, contentAlignment = contentAlignment) {
    if (amll) AmllPlaybackIcon("ellipsis", stringResource(R.string.player_more), size = size, tint = tint, visibleScale = 15.04f / 28f)
    else StarsButtonGlyph(StarsButtonIcon.More, stringResource(R.string.player_more), size, tint)
}

@Composable
internal fun StarsGlassIconButton(
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    grouped: Boolean = false,
    tint: Color? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) = GlasmioIconButton(
    onClick = onClick, modifier = modifier, enabled = enabled, size = size,
    nativeNavigationFlex = grouped, style = StarsGlass.controlStyle, navigationSurfaceColor = tint,
    onLongClick = onLongClick, content = content,
)

@Composable
internal fun StarsGlassGlyphButton(
    icon: StarsButtonIcon, label: String?, size: Dp, glyphSize: Dp,
    tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
) = StarsGlassIconButton(onClick, size, modifier, enabled) {
    StarsButtonGlyph(icon, label, glyphSize, tint)
}

@Composable
internal fun EditorConfirmButton(enabled: Boolean, label: String, onClick: () -> Unit) =
    StarsGlassIconButton(onClick, TopChromeControlHeight, enabled = enabled) {
        StarsButtonGlyph(StarsButtonIcon.Done, label, 19.dp, LocalContentColor.current)
    }

@Composable
internal fun PlayerInfoConfirmButton(
    label: String, fill: Color, tint: Color, enabled: Boolean, onClick: () -> Unit,
) = StarsPillButton(Modifier.fillMaxWidth().height(42.dp), fill, onClick, enabled) {
    Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}
