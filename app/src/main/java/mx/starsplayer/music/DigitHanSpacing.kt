package mx.starsplayer.music

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import io.github.neoruaa.glasmio.ui.GlasmioMixedText
import io.github.neoruaa.glasmio.ui.MixedHanInlineContent as SharedMixedHanInlineContent
import io.github.neoruaa.glasmio.ui.mixedHanBoundaries as sharedMixedHanBoundaries
import io.github.neoruaa.glasmio.ui.withMixedHanSpacing as sharedMixedHanSpacing

// Existing title/metadata call sites use the same shared renderer as every other display label.
internal val MixedHanInlineContent = SharedMixedHanInlineContent
internal fun mixedHanBoundaries(value: String): List<Int> = sharedMixedHanBoundaries(value)
internal fun AnnotatedString.withMixedHanSpacing(): AnnotatedString = sharedMixedHanSpacing()

@Composable
internal fun MixedMusicText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    GlasmioMixedText(text, modifier, color = color, fontSize = fontSize,
        fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines,
        onTextLayout = onTextLayout, style = style)
}