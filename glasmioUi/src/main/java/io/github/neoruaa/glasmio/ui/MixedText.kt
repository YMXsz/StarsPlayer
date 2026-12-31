package io.github.neoruaa.glasmio.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text as semanticsText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

private const val MixedHanGap = "mixed-han-gap"

/** Inline presentation spacing; this does not change the stored or editable string. */
val MixedHanInlineContent = mapOf(
    MixedHanGap to InlineTextContent(
        Placeholder(0.125.em, 0.01.em, PlaceholderVerticalAlign.TextCenter)
    ) {},
)

private fun isHan(value: Int) = Character.UnicodeScript.of(value) == Character.UnicodeScript.HAN
private fun isLatinOrDigit(value: Int) = Character.isDigit(value) ||
    (Character.isLetter(value) && Character.UnicodeScript.of(value) == Character.UnicodeScript.LATIN)

/** UTF-16 offsets for direct Han/Latin or Han/digit boundaries. Punctuation keeps native glyph spacing. */
fun mixedHanBoundaries(value: String): List<Int> = buildList {
    var previous = -1
    var index = 0
    while (index < value.length) {
        val after = value.codePointAt(index)
        val mark = when (Character.getType(after)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }
        if (!mark) {
            if (previous >= 0 && ((isLatinOrDigit(previous) && isHan(after)) ||
                    (isHan(previous) && isLatinOrDigit(after)))) add(index)
            previous = after
        }
        index += Character.charCount(after)
    }
}

/** The visible layout and all measurement paths use the same gap widths. */
fun mixedHanPlaceholders(boundaries: List<Int>): List<AnnotatedString.Range<Placeholder>> =
    boundaries.mapIndexed { index, boundary ->
        val placeholder = MixedHanInlineContent.getValue(MixedHanGap).placeholder
        AnnotatedString.Range(placeholder, boundary + index, boundary + index + 1)
    }

private fun AnnotatedString.withMixedHanSpacing(boundaries: List<Int>): AnnotatedString {
    if (boundaries.isEmpty()) return this
    return buildAnnotatedString {
        var start = 0
        for (boundary in boundaries) {
            append(this@withMixedHanSpacing, start, boundary)
            appendInlineContent(MixedHanGap, "\u2060")
            start = boundary
        }
        append(this@withMixedHanSpacing, start, this@withMixedHanSpacing.length)
    }
}

fun AnnotatedString.withMixedHanSpacing(): AnnotatedString =
    withMixedHanSpacing(mixedHanBoundaries(text))

/** Measure exactly what [GlasmioMixedText] displays, including the inline gaps. */
fun TextMeasurer.measureMixedText(
    text: AnnotatedString,
    style: TextStyle = TextStyle.Default,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    constraints: Constraints = Constraints(),
): TextLayoutResult {
    val boundaries = mixedHanBoundaries(text.text)
    if (boundaries.isEmpty()) return measure(text, style, overflow, softWrap, maxLines,
        constraints = constraints)
    val spaced = text.withMixedHanSpacing(boundaries)
    val placeholders = mixedHanPlaceholders(boundaries)
    return measure(spaced, style, overflow, softWrap, maxLines,
        placeholders = placeholders, constraints = constraints)
}

fun TextMeasurer.measureMixedText(
    text: String,
    style: TextStyle = TextStyle.Default,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    constraints: Constraints = Constraints(),
): TextLayoutResult = measureMixedText(AnnotatedString(text), style, overflow, softWrap, maxLines, constraints)

private fun displayDots(value: String): String =
    value.replace("…", "...").replace("⋯", "...").replace("···", "...")

private fun AnnotatedString.withDisplayDots(): AnnotatedString {
    val regex = Regex("…|⋯|···")
    if (!regex.containsMatchIn(text)) return this
    return buildAnnotatedString {
        var start = 0
        regex.findAll(this@withDisplayDots.text).forEach { match ->
            append(this@withDisplayDots, start, match.range.first)
            append("...")
            start = match.range.last + 1
        }
        append(this@withDisplayDots, start, this@withDisplayDots.length)
    }
}

/** Android selects the locale-specific ellipsis glyph. In CJK fonts that glyph
 * sits at midline. Retain platform truncation, then draw three literal periods
 * at the exact final baseline without measuring or recomposing the rest of the row. */
private val LocalBaselineDotsMeasurer = staticCompositionLocalOf<TextMeasurer?> { null }
private val IgnoreTextLayout: (TextLayoutResult) -> Unit = {}

/** Share the bounded measurement cache for identical literal dots across list rows. */
@Composable
fun ProvideGlasmioMixedTextCache(content: @Composable () -> Unit) {
    val inherited = LocalBaselineDotsMeasurer.current
    val measurer = inherited ?: rememberTextMeasurer(cacheSize = 32)
    CompositionLocalProvider(LocalBaselineDotsMeasurer provides measurer, content = content)
}

@Composable
private fun baselineEllipsis(
    overflow: TextOverflow, ink: () -> Color, onLayout: ((TextLayoutResult) -> Unit)?,
): Pair<Modifier, ((TextLayoutResult) -> Unit)?> {
    if (overflow != TextOverflow.Ellipsis) return Modifier to onLayout
    val truncated = remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = LocalBaselineDotsMeasurer.current ?: rememberTextMeasurer(cacheSize = 2)
    val localInk = LocalContentColor.current
    val layer = Modifier.drawWithCache {
        val result = truncated.value
        if (result == null) onDrawWithContent { drawContent() }
        else {
            val line = (0 until result.lineCount).lastOrNull(result::isLineEllipsized)
            if (line == null) onDrawWithContent { drawContent() }
            else {
                val offset = result.getLineEnd(line, visibleEnd = true)
                val start = result.getLineStart(line)
                val rtl = result.getParagraphDirection(start) == ResolvedTextDirection.Rtl
                val left = result.getLineLeft(line).coerceIn(0f, size.width)
                val right = result.getLineRight(line).coerceIn(left, size.width)
                val edge = result.getHorizontalPosition(offset, true).coerceIn(left, right)
                val dotLayout = measurer.measure("...", style = result.layoutInput.style.copy(textAlign = TextAlign.Start),
                    maxLines = 1, softWrap = false, density = result.layoutInput.density,
                    layoutDirection = result.layoutInput.layoutDirection,
                    fontFamilyResolver = result.layoutInput.fontFamilyResolver)
                val expected = dotLayout.size.width.toFloat()
                val x = if (rtl) (edge - expected).coerceAtLeast(left) else edge.coerceAtMost((right - expected).coerceAtLeast(left))
                val eraseLeft = if (rtl) left else x
                val eraseRight = if (rtl) edge.coerceAtLeast(x + expected) else right
                val top = result.getLineTop(line)
                val bottom = result.getLineBottom(line)
                val y = result.getLineBaseline(line) - dotLayout.firstBaseline
                onDrawWithContent {
                    clipRect(eraseLeft, top, eraseRight, bottom, clipOp = ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                    val color = ink().let { if (it != Color.Unspecified) it else result.layoutInput.style.color }
                        .let { if (it != Color.Unspecified) it else localInk }
                    drawText(dotLayout, color = color, topLeft = Offset(x, y))
                }
            }
        }
    }
    return layer to { result ->
        truncated.value = result.takeIf { (0 until it.lineCount).any(it::isLineEllipsized) }
        onLayout?.invoke(result)
    }
}
/** Shared non-editable text renderer across Stars Player and its Glasmio UI. */
@Composable
fun GlasmioMixedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    val display = remember(text) { displayDots(text) }
    val (dots, reportLayout) = baselineEllipsis(overflow, { color }, onTextLayout)
    val boundaries = remember(display) { mixedHanBoundaries(display) }
    if (boundaries.isEmpty()) {
        MaterialText(display, modifier.then(dots), color, autoSize = autoSize, fontSize = fontSize,
            fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
            letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign,
            lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
            minLines = minLines, onTextLayout = reportLayout, style = style)
    } else {
        val original = remember(display) { AnnotatedString(display) }
        val spaced = remember(original, boundaries) { original.withMixedHanSpacing(boundaries) }
        MaterialText(spaced, modifier.then(dots).semantics { semanticsText = original }, color,
            autoSize = autoSize, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
            fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
            textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap,
            maxLines = maxLines, minLines = minLines, inlineContent = MixedHanInlineContent,
            onTextLayout = reportLayout ?: IgnoreTextLayout, style = style)
    }
}

@Composable
fun GlasmioMixedText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val display = remember(text) { text.withDisplayDots() }
    val (dots, reportLayout) = baselineEllipsis(overflow, { color }, onTextLayout)
    val spaced = remember(display) { display.withMixedHanSpacing() }
    val hasNewGaps = spaced !== display
    val content = remember(inlineContent, hasNewGaps) {
        if (hasNewGaps) inlineContent + MixedHanInlineContent else inlineContent
    }
    MaterialText(spaced, if (hasNewGaps) modifier.then(dots).semantics { semanticsText = display } else modifier.then(dots),
        color, autoSize = autoSize, fontSize = fontSize, fontStyle = fontStyle,
        fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
        textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        inlineContent = content, onTextLayout = reportLayout ?: IgnoreTextLayout, style = style)
}

/** Draw-phase color stays a producer for animated tab labels. */
@Composable
internal fun GlasmioMixedText(
    text: String,
    color: ColorProducer,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
) {
    val display = remember(text) { displayDots(text) }
    val (dots, reportLayout) = baselineEllipsis(overflow, { color() }, null)
    val boundaries = remember(display) { mixedHanBoundaries(display) }
    if (boundaries.isEmpty()) {
        BasicText(display, color = color, modifier = modifier.then(dots), style = style,
            overflow = overflow, maxLines = maxLines, onTextLayout = reportLayout)
    } else {
        val original = remember(display) { AnnotatedString(display) }
        val spaced = remember(original, boundaries) { original.withMixedHanSpacing(boundaries) }
        BasicText(spaced, color = color, modifier = modifier.then(dots).semantics { semanticsText = original },
            style = style, overflow = overflow, maxLines = maxLines, inlineContent = MixedHanInlineContent, onTextLayout = reportLayout)
    }
}