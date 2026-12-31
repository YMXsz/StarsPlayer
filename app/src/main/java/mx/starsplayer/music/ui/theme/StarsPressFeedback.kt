package mx.starsplayer.music.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Library entry press covers the whole cell, outside the internal content padding. */
internal data class StarsPressIndication(val tint: Color, val fullWidth: Boolean = false) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        StarsPressNode(interactionSource, tint, fullWidth)
}

private class StarsPressNode(
    private val interactionSource: InteractionSource,
    private val tint: Color,
    private val fullWidth: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private var amount = Animatable(0f)

    override fun onAttach() {
        amount = Animatable(0f)
        coroutineScope.launch {
            val presses = mutableSetOf<PressInteraction.Press>()
            val focuses = mutableSetOf<FocusInteraction.Focus>()
            val hovers = mutableSetOf<HoverInteraction.Enter>()
            var animation: Job? = null
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses.add(interaction)
                    is PressInteraction.Release -> presses.remove(interaction.press)
                    is PressInteraction.Cancel -> presses.remove(interaction.press)
                    is FocusInteraction.Focus -> focuses.add(interaction)
                    is FocusInteraction.Unfocus -> focuses.remove(interaction.focus)
                    is HoverInteraction.Enter -> hovers.add(interaction)
                    is HoverInteraction.Exit -> hovers.remove(interaction.enter)
                }
                val target = when {
                    presses.isNotEmpty() -> 1f
                    focuses.isNotEmpty() -> .65f
                    hovers.isNotEmpty() -> .45f
                    else -> 0f
                }
                animation?.cancel()
                animation = launch {
                    if (interaction is PressInteraction.Press) amount.snapTo(1f)
                    else amount.animateTo(target, tween(durationMillis = 150))
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val opacity = amount.value
        if (opacity > 0f) {
            val color = tint.copy(alpha = opacity * .10f)
            if (fullWidth) drawRect(color)
            else {
                val radius = 8.dp.toPx().coerceAtMost(size.minDimension / 2f)
                drawRoundRect(color, cornerRadius = CornerRadius(radius))
            }
        }
    }
}

@Composable
internal fun Modifier.starsButtonPress(
    interactionSource: InteractionSource,
    tint: Color = GlasmioTheme.colors.content,
): Modifier = clip(CircleShape).indication(interactionSource, StarsPressIndication(tint))

/** Retains the button's shape, padding, role and disabled behavior without Material ripple. */
@Composable
internal fun StarsTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val colors = GlasmioTheme.colors
    val ink = if (enabled) colors.accent else colors.tertiaryContent
    CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(TextStyle(color = ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)) {
            Row(
                modifier.starsButtonPress(source).heightIn(min = 40.dp)
                    .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}