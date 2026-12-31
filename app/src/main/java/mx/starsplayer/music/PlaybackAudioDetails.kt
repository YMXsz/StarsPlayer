package mx.starsplayer.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.ui.rememberGlasmioSurfaceTouch
import io.github.neoruaa.glasmio.glass.applyGlassDragScale
import io.github.neoruaa.glasmio.glass.render.Backdrop
import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import java.text.NumberFormat
import java.util.Locale

internal fun audioSampleRateKhz(sampleRate: Int, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        maximumFractionDigits = 3
    }.format(sampleRate / 1000.0)

@Composable
internal fun audioQualityName(quality: PlaybackAudioQuality): String =
    stringResource(if (quality == PlaybackAudioQuality.HiResLossless)
        R.string.playback_hi_res_lossless else R.string.playback_lossless)

@Composable
internal fun PlaybackAudioDetails(
    format: SourceAudioFormat?,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    var lastFormat by remember { mutableStateOf<SourceAudioFormat?>(null) }
    if (format != null) SideEffect { lastFormat = format }
    val info = format ?: lastFormat

    val title = info?.quality?.let { audioQualityName(it) }.orEmpty()
    PlayerInfoGlassOverlay(format != null, backdrop, title, modifier, darkTheme = true, onDismiss = onDismiss) {
        if (info != null && info.quality != null) {
            val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
            val rate = remember(info.sampleRate, locale) { audioSampleRateKhz(info.sampleRate, locale) }
            val description = stringResource(R.string.playback_quality_resolution, info.bits, rate, info.codec.label)
            Icon(painterResource(R.drawable.ic_playback_lossless), null,
                modifier = Modifier.align(Alignment.CenterHorizontally).size(55.dp, 48.5.dp), tint = Color.White.copy(alpha = .60f))
            Spacer(Modifier.height(9.dp))
            Text(title, Modifier.fillMaxWidth().semantics { heading() }, color = Color.White,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(remember(description) { AnnotatedString(description).withMixedHanSpacing() },
                Modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString(description) },
                inlineContent = MixedHanInlineContent, color = Color.White.copy(alpha = .62f),
                fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(16.dp))
            PlayerInfoConfirmButton(
                stringResource(R.string.playback_quality_confirm),
                fill = Color.White, tint = Color(0xFF121217), enabled = format != null, onClick = onDismiss,
            )
        }
    }
}

/** The lossless panel and other short explanations use the same live, pressable glass card. */
@Composable
internal fun PlayerInfoGlassOverlay(
    visible: Boolean,
    backdrop: Backdrop,
    title: String,
    modifier: Modifier = Modifier,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.matchParentSize(),
            enter = fadeIn(tween(190)),
            exit = fadeOut(tween(175)),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .24f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss)
                .clearAndSetSemantics {})
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(195, easing = LinearOutSlowInEasing)) +
                scaleIn(tween(285, easing = LinearOutSlowInEasing), initialScale = 1.21f),
            exit = fadeOut(tween(165, easing = LinearEasing)) +
                scaleOut(tween(175, easing = FastOutSlowInEasing), targetScale = .98f),
        ) {
            val touch = rememberGlasmioSurfaceTouch()
            val cardSize = remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
            StarsPlayerTheme(darkTheme = darkTheme, usePageGlassPalette = true) {
                GlassSurface(
                    backdrop = backdrop,
                    shape = RoundedCornerShape(24.dp),
                    style = StarsGlass.controlStyle,
                    pressHighlight = { touch.sample(cardSize.value) },
                    modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(.75f)
                        .semantics { paneTitle = title }
                        .onSizeChanged { cardSize.value = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
                        .then(touch.inputModifier(visible, followFinger = false))
                        .graphicsLayer {
                            applyGlassDragScale(
                                pressProgress = touch.highlight.pressProgress,
                                offset = Offset.Zero,
                                nativeButtonLift = true,
                            )
                        }.then(touch.targetModifier()),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 13.dp),
                        horizontalAlignment = Alignment.Start,
                        content = content,
                    )
                }
            }
        }
    }
}

