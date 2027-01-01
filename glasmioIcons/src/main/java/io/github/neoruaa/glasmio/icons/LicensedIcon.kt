package io.github.neoruaa.glasmio.icons

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import kotlin.math.abs

/** Static licensed vectors; original symbol names are only semantic lookup keys. */
internal data class LicensedGlyph(val path: Path, val bounds: RectF, val spec: LicensedIconSpec)
private data class GlyphKey(val name: String, val weight: Int)
private val glyphCache = android.util.LruCache<GlyphKey, LicensedGlyph>(96)

private fun parse(data: String, evenOdd: Boolean): Path =
    PathParser().parsePathString(data).toPath().asAndroidPath().apply {
        fillType = if (evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
    }

private fun bounds(path: Path) = RectF().apply { path.computeBounds(this, true) }

private fun adjustedWeight(path: Path, weight: Int): Path {
    val b = bounds(path)
    val delta = ((weight - 400) / 100f).coerceIn(-2.5f, 4f) * maxOf(b.width(), b.height()) * .010f
    if (abs(delta) < .001f) return path
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * abs(delta)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    val edge = Path()
    if (!stroke.getFillPath(path, edge)) return path
    return Path().takeIf { it.op(path, edge, if (delta > 0f) Path.Op.UNION else Path.Op.DIFFERENCE) && !it.isEmpty } ?: path
}

@Composable
internal fun rememberLicensedGlyph(name: String, weight: FontWeight): LicensedGlyph? {
    return remember(name, weight) {
        val spec = LicensedIconPaths.icons[name] ?: return@remember null
        val key = GlyphKey(name, weight.weight)
        glyphCache.get(key) ?: run {
            val path = adjustedWeight(parse(spec.pathData, spec.evenOdd), weight.weight)
            LicensedGlyph(path, bounds(path), spec).also { glyphCache.put(key, it) }
        }
    }
}

internal fun LicensedIconSpec.nominalExtent(features: String): Float = when (features) {
    "'ss15' 1" -> small
    "'ss16' 1" -> large
    else -> medium
}

internal fun licensedGlyphScale(
    width: Float, height: Float, nominalExtent: Float, requestedSize: Float,
    slot: Float, requestedInkHeight: Float?, fit: Boolean,
): Float {
    if (width <= 0f || height <= 0f || !requestedSize.isFinite()) return 0f
    val initial = if (requestedInkHeight != null && requestedInkHeight.isFinite() && requestedInkHeight > 0f)
        requestedInkHeight / height else requestedSize * nominalExtent / maxOf(width, height)
    return if (fit) minOf(initial, slot * .88f / maxOf(width, height)) else initial
}

@Composable
internal fun LicensedIcon(
    glyph: LicensedGlyph,
    modifier: Modifier,
    tint: Color,
    requestedSize: Float,
    requestedInkHeight: Float?,
    features: String,
    fitToSlot: Boolean,
) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    Canvas(modifier) {
        val b = glyph.bounds
        val scale = licensedGlyphScale(b.width(), b.height(), glyph.spec.nominalExtent(features),
            requestedSize, minOf(size.width, size.height), requestedInkHeight, fitToSlot)
        if (scale <= 0f) return@Canvas
        paint.color = tint.toArgb()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(center.x, center.y)
            native.scale(scale, scale)
            native.translate(-b.centerX(), -b.centerY())
            native.drawPath(glyph.path, paint)
            native.restore()
        }
    }
}

/** Keep the independently animated four portions of the licensed speaker glyph. */
@Composable
internal fun LicensedVolumeWaveIcon(waveScales: List<Float>, modifier: Modifier = Modifier, tint: Color, size: Dp) {
    val glyph = rememberLicensedGlyph("speaker.wave.3.fill", FontWeight.Normal) ?: return
    val layers = remember(glyph) {
        glyph.spec.parts.map { parse(it, glyph.spec.evenOdd) }.map { it to bounds(it) }
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    Canvas(modifier.size(size)) {
        val b = glyph.bounds
        val scale = licensedGlyphScale(b.width(), b.height(), glyph.spec.large,
            this.size.width, minOf(this.size.width, this.size.height), null, true)
        if (scale <= 0f) return@Canvas
        paint.color = tint.toArgb()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(center.x, center.y)
            native.scale(scale, scale)
            native.translate(-b.centerX(), -b.centerY())
            layers.forEachIndexed { index, (path, rect) ->
                val factor = waveScales.getOrElse(index) { 1f }
                native.save()
                if (index > 0) native.translate((factor - 1f) * rect.width() * .65f, 0f)
                native.scale(factor, factor, rect.centerX(), rect.centerY())
                native.drawPath(path, paint)
                native.restore()
            }
            native.restore()
        }
    }
}
