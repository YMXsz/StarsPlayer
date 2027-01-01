package io.github.neoruaa.glasmio.icons

import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.nevoit.sfcompose.symbols.SFSymbol
import com.nevoit.sfcompose.symbols.SymbolInstance
import com.nevoit.sfcompose.symbols.SymbolRenderingMode
import com.nevoit.sfcompose.symbols.SymbolResourceConfiguration
import com.nevoit.sfcompose.symbols.SymbolScale
import com.nevoit.sfcompose.symbols.SymbolWeight
import com.nevoit.sfcompose.symbols.rememberSymbolResourceConfiguration
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SymbolRequest(
    val assets: GlasmioSfComposeAssets,
    val name: String,
    val weight: Int,
    val scale: SymbolScale,
    val configuration: SymbolResourceConfiguration,
)

internal data class SfComposeGlyph(
    val symbol: SymbolInstance,
    val inkWidthEm: Float,
    val inkHeightEm: Float,
    val inkCenterOffsetXEm: Float,
    val inkCenterOffsetYEm: Float,
)
internal data class SfComposeGlyphState(val glyph: SfComposeGlyph?, val loading: Boolean)

// Keep warm icons available during composition without extending the store's large path caches.
private val recentGlyphs = LruCache<SymbolRequest, WeakReference<SfComposeGlyph>>(96)

@Composable
internal fun rememberSfComposeGlyph(name: String, weight: FontWeight, features: String): SfComposeGlyphState {
    val scale = when (features) {
        "'ss16' 1" -> SymbolScale.Large
        "'ss15' 1" -> SymbolScale.Small
        "" -> SymbolScale.Medium
        else -> return SfComposeGlyphState(null, false) // Let the host font apply arbitrary OpenType combinations verbatim.
    }
    val context = LocalContext.current
    val assets = remember(context.assets) { GlasmioSfComposeAssets.get(context) }
    val configuration = rememberSymbolResourceConfiguration()
    val request = remember(assets, name, weight, scale, configuration) {
        // SfIcon mirrors only when its caller requests it. Keep that transform outside the painter.
        SymbolRequest(assets, name, weight.weight, scale, configuration.copy(rightToLeft = false))
    }
    var glyph by remember(request) { mutableStateOf(recentGlyphs.get(request)?.get()) }
    var loading by remember(request) { mutableStateOf(glyph == null) }
    LaunchedEffect(request) {
        if (glyph == null) {
            glyph = try {
                withContext(Dispatchers.Default) { loadGlyph(request) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // An unavailable or unreadable asset keeps the font or resolver in place.
                null
            }
            glyph?.let { recentGlyphs.put(request, WeakReference(it)) }
            loading = false
        }
    }
    return SfComposeGlyphState(glyph, loading)
}

/** Draws the original speaker and wave paths independently, without cutting through the glyph. */
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@Composable
fun GlasmioVolumeWaveIcon(waveScales: List<Float>, modifier: Modifier = Modifier, tint: Color, size: Dp) {
    if (LocalUseLicensedGlyphs.current) {
        LicensedVolumeWaveIcon(waveScales, modifier, tint, size)
        return
    }
    val glyph = rememberSfComposeGlyph("speaker.wave.3.fill", FontWeight.Normal, "'ss16' 1").glyph
    if (glyph == null) {
        SfIcon("speaker.wave.3.fill", contentDescription = null, modifier = modifier, tint = tint, size = size)
        return
    }
    val nodes = remember(glyph) {
        glyph.symbol.prepared.mode(SymbolRenderingMode.Monochrome).layers
    }
    val bounds = remember(glyph) {
        RectF().apply { nodes.forEach { union(it.bounds) } }
    }
    Canvas(modifier.size(size)) {
        if (bounds.isEmpty || glyph.symbol.unitsPerEm <= 0f) return@Canvas
        val nominalScale = this.size.width / glyph.symbol.unitsPerEm
        val fit = minOf(1f, this.size.width * 0.88f / (bounds.width() * nominalScale),
            this.size.height * 0.88f / (bounds.height() * nominalScale))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = tint.toArgb()
            style = android.graphics.Paint.Style.FILL
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(this.size.width / 2f, this.size.height / 2f)
            native.scale(nominalScale * fit, -nominalScale * fit)
            native.translate(-bounds.centerX(), -bounds.centerY())
            nodes.forEachIndexed { index, node ->
                // SF Symbols lists the outer wave first, then the inner waves and speaker.
                val partIndex = 3 - index
                val factor = if (partIndex in 0..3) waveScales.getOrElse(partIndex) { 1f } else 1f
                native.save()
                if (partIndex > 0) native.translate((factor - 1f) * node.bounds.width() * .65f, 0f)
                native.scale(factor, factor, node.bounds.centerX(), node.bounds.centerY())
                native.drawPath(node.path, paint)
                native.restore()
            }
            native.restore()
        }
    }
}

private suspend fun loadGlyph(request: SymbolRequest): SfComposeGlyph? {
    val (assets, requestedName, weight, scale, configuration) = request
    val name = assets.resolveName(requestedName) ?: return null
    val store = assets.store
    val clamped = weight.coerceIn(100, 900)
    val lower = SymbolWeight.entries[clamped / 100 - 1]
    val symbol = if (clamped % 100 == 0) {
        store.load(name, lower, scale, configuration = configuration)
    } else {
        val positions = store.catalog().weightPositions
        val lowerPosition = positions.getValue(lower)
        val upperPosition = positions.getValue(SymbolWeight.entries[lower.ordinal + 1])
        val position = lowerPosition + (upperPosition - lowerPosition) * (clamped % 100 / 100f)
        store.load(name, position, scale, configuration = configuration)
    }
    return symbol.withInkMetrics()
}

// SFCompose 0.1.2 draws around its metric center. Its public SymbolInstance exposes advance,
// but these renderer metrics are needed to honor SfIcon's visible-ink sizing and centering.
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
private fun SymbolInstance.withInkMetrics(): SfComposeGlyph? {
    val ink = visibleMonochromeBounds()
    if (ink.isEmpty || unitsPerEm <= 0f) return null
    return SfComposeGlyph(
        this, ink.width() / unitsPerEm, ink.height() / unitsPerEm,
        (ink.centerX() - metricCenterX) / unitsPerEm, (metricCenterY - ink.centerY()) / unitsPerEm,
    )
}

@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
private fun SymbolInstance.visibleMonochromeBounds(): RectF {
    val monochrome = SymbolRenderingMode.Monochrome
    val mode = prepared.mode(monochrome)

    // Match the static painter at opaque tint. Native clear-behind copies its material into
    // the layer. Legacy erase uses DST_OUT, so a partial erase retains visible destination ink.
    fun operation(node: com.nevoit.sfcompose.symbols.PreparedSymbol.Node): Path.Op? {
        val style = node.style(monochrome)
        val alpha = if (style.native) (255f * style.materialOpacity).toInt()
            else (255 * style.opacity / 100.0).toInt()
        return when {
            !style.native && style.erases -> if (alpha >= 255) Path.Op.DIFFERENCE else null
            alpha > 0 -> Path.Op.UNION
            style.clearBehind -> Path.Op.DIFFERENCE
            else -> null
        }
    }

    val hasCutout = mode.requiresIsolation && mode.layers.any { operation(it) == Path.Op.DIFFERENCE }
    if (!hasCutout) {
        return RectF().apply {
            for (node in mode.layers) if (operation(node) == Path.Op.UNION) union(node.bounds)
        }
    }
    // Work in the source path coordinates, in painter order. Leave its larger saveLayer bounds
    // intact, since the painter still needs room to apply every erasing mask.
    val visible = Path()
    for (node in mode.layers) {
        val op = operation(node) ?: continue
        if (!visible.op(node.path, op)) return mode.inkBounds
    }
    return com.nevoit.sfcompose.symbols.symbolPathBounds(visible)
}

@Composable
internal fun SfComposeIcon(
    glyph: SfComposeGlyph,
    modifier: Modifier,
    tint: Color,
    slotSize: Dp,
    fontSizePx: Float,
    inkHeightPx: Float?,
    fitToSlot: Boolean,
    nativeBounds: Rect?,
) {
    SFSymbol(
        symbol = glyph.symbol,
        contentDescription = null,
        tint = tint,
        pointSize = slotSize,
        modifier = modifier.drawWithContent {
            if (size.height <= 0f) return@drawWithContent
            val emSize = if (inkHeightPx != null && inkHeightPx.isFinite() && inkHeightPx > 0f) {
                inkHeightPx / glyph.inkHeightEm
            } else fontSizePx
            val fit = if (fitToSlot && emSize > 0f) {
                val limit = slotSize.toPx() * 0.88f
                minOf(1f, limit / (emSize * glyph.inkWidthEm), limit / (emSize * glyph.inkHeightEm))
            } else 1f
            // A supplied font is still the layout reference, including Android's pixel rounding.
            val widthEmPx = nativeBounds?.takeUnless { it.isEmpty }?.width()?.div(glyph.inkWidthEm) ?: (emSize * fit)
            val heightEmPx = nativeBounds?.takeUnless { it.isEmpty }?.height()?.div(glyph.inkHeightEm) ?: (emSize * fit)
            withTransform({
                translate(-glyph.inkCenterOffsetXEm * widthEmPx, -glyph.inkCenterOffsetYEm * heightEmPx)
                scale(widthEmPx / size.height, heightEmPx / size.height, center)
            }) { this@drawWithContent.drawContent() }
        },
    )
}
