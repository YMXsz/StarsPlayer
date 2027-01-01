package mx.starsplayer.music

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

internal data class EditorialArtworkGeometry(
    val imageWidth: Float,
    val imageHeight: Float,
    val blendStart: Float,
    val blendEnd: Float,
    val imageLeft: Float = 0f,
)

/** Geometry in any consistent unit. The blend axis follows the control column:
 * portrait softens toward the title below, landscape toward the right controls.
 * The image's natural ratio governs its coverage, avoiding letterboxing.
 * Long artwork can extend behind controls but is clipped to the display. */
internal fun editorialArtworkGeometry(
    width: Float, height: Float, aspect: Float, controlStart: Float, landscape: Boolean,
    specialArtwork: Boolean = false,
    tabletPortrait: Boolean = false,
): EditorialArtworkGeometry {
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f ||
        !aspect.isFinite() || aspect <= 0f) return EditorialArtworkGeometry(0f, 0f, 0f, 0f)
    // Editorial video/irregular artwork follows the 3:4 presentation viewport,
    // with a reflected lower edge extending the art rather than stretching it.
    // The viewport and feather ranges were measured from the reference layout.
    if (specialArtwork) {
        val ratio = 3f / 4f
        if (landscape) {
            val panelW = minOf(height * .84f, width * .42f, maxOf(width * .38625f, height * ratio))
            val panelX = (width * .255f - panelW / 2f).coerceAtLeast(0f)
            val edge = panelX + panelW
            return EditorialArtworkGeometry(panelW, maxOf(height, panelW / ratio),
                (edge - width * .112f).coerceAtLeast(0f),
                (edge + width * .18f).coerceAtMost(width), panelX)
        }
        val portraitH = width / ratio
        val title = controlStart.takeIf { it.isFinite() } ?: height * .57f
        val anchor = minOf(title, height * .63f, portraitH * .91f).coerceAtLeast(0f)
        val feather = (anchor - width * .24f).coerceAtLeast(0f)
        val end = (feather + width * .64f).coerceAtMost(height)
        val start = if (tabletPortrait) maxOf(feather, end - width * .36f) else feather
        return EditorialArtworkGeometry(width, portraitH, start, end)
    }
    val cross = if (landscape) height else width
    val main = if (landscape) width else height
    val control = (if (controlStart.isFinite()) controlStart else main * .57f).coerceIn(0f, main)
    val reach = if (landscape) {
        // When a portrait cover is narrower than the left panel, extend its
        // viewport to the controls boundary; use a centred crop rather than bars.
        maxOf(height * aspect, control + cross * .12f).coerceAtMost(width)
    } else {
        // The portrait viewport follows the title, not the natural bottom of
        // a square/wide image. Crop evenly at the sides rather than stretching
        // the artwork, preserving a clear full-bleed image just above the text.
        maxOf(width / aspect, control + cross * .07f).coerceAtMost(height)
    }
    val end = minOf(reach, control + cross * if (landscape) .14f else .07f).coerceAtLeast(1f)
    val start = if (landscape) {
        minOf(reach * .61f, control - cross * .27f, end - cross * .20f)
    } else {
        // The reference image starts feathering around the lower third of
        // its magnified square and finishes just below the fixed title.
        minOf(control - cross * .33f, end - cross * .20f)
    }.coerceAtLeast(0f)
    return EditorialArtworkGeometry(
        imageWidth = if (landscape) reach else width,
        imageHeight = if (landscape) height else reach,
        blendStart = if (tabletPortrait && !landscape) maxOf(start, end - cross * .20f) else start,
        blendEnd = end,
    )
}

/** One continuous fitted-card to full-bleed viewport. The bitmap is cropped
 * proportionally inside these moving bounds and never stretched. */
internal data class EditorialArtworkPose(
    val left: Float, val top: Float, val width: Float, val height: Float,
    val corner: Float, val blendStart: Float, val blendEnd: Float,
)

internal fun editorialArtworkPose(
    geometry: EditorialArtworkGeometry, cardLeft: Float, cardTop: Float,
    cardSize: Float, cardCorner: Float, aspect: Float, landscape: Boolean, progress: Float,
): EditorialArtworkPose {
    val t = progress.coerceIn(0f, 1f)
    val fittedWidth = minOf(cardSize, cardSize * aspect)
    val fittedHeight = minOf(cardSize, cardSize / aspect)
    val left = cardLeft + (cardSize - fittedWidth) / 2f
    val top = cardTop + (cardSize - fittedHeight) / 2f
    val cardAxisStart = if (landscape) left else top
    val cardAxisLength = if (landscape) fittedWidth else fittedHeight
    fun mix(a: Float, b: Float) = a + (b - a) * t
    return EditorialArtworkPose(
        mix(left, geometry.imageLeft), mix(top, 0f), mix(fittedWidth, geometry.imageWidth),
        mix(fittedHeight, geometry.imageHeight), mix(cardCorner, 0f),
        mix(cardAxisStart + cardAxisLength * .70f, geometry.blendStart),
        mix(cardAxisStart + cardAxisLength, geometry.blendEnd),
    )
}
private fun eased(value: Float): Float {
    val p = value.coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}

/** Use the existing spring positions so the mini and compact header never jump. */
internal fun editorialArtworkOpacity(sheet: Float, detail: Float, ready: Float): Float =
    eased((sheet - .38f) / .60f) * (1f - eased(detail / .64f)) * ready.coerceIn(0f, 1f)

private fun editorialGround(base: Color): Color {
    val peak = maxOf(base.red, base.green, base.blue, .001f)
    val gain = minOf(.48f, .25f / peak)
    return Color(base.red.scaled(gain), base.green.scaled(gain), base.blue.scaled(gain))
}

private fun Float.scaled(gain: Float): Float = (this * gain).coerceIn(0f, 1f)

private fun edgeColor(bitmap: Bitmap, landscape: Boolean): Color {
    val sample = Bitmap.createScaledBitmap(bitmap, 18, 18, true)
    try {
        val image = if (sample.config == Bitmap.Config.HARDWARE) (sample.copy(Bitmap.Config.ARGB_8888, false) ?: error("Cannot sample hardware artwork")) else sample
        try {
            var red = 0f
            var green = 0f
            var blue = 0f
            var total = 0f
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val depth = if (landscape) x else y
                if (depth < 10) continue
                val pixel = image.getPixel(x, y)
                val weight = (depth - 9f) * ((pixel ushr 24) / 255f)
                red += ((pixel ushr 16) and 255) / 255f * weight
                green += ((pixel ushr 8) and 255) / 255f * weight
                blue += (pixel and 255) / 255f * weight
                total += weight
            }
            if (total <= 0f) error("Transparent artwork edge")
            return Color(red / total, green / total, blue / total)
        } finally { if (image !== sample) image.recycle() }
    } finally { if (sample !== bitmap) sample.recycle() }
}

/**
 * Independent editorial treatment. One sharp image/video layer occupies the
 * upper/left viewport; a fixed, low-resolution sample of only the transition
 * band is blurred and composited with a feather mask. The final shade is
 * applied at screen resolution. No full-screen per-frame multi-tap shader.
 * The same draw path receives the Android TextureView for moving covers.
 */
@Composable
internal fun EditorialArtworkSurface(
    poster: Bitmap?,
    movie: CoverFile?,
    playMovie: Boolean,
    aspect: Float,
    controlStart: Dp,
    width: Dp,
    height: Dp,
    landscape: Boolean,
    background: Color,
    cardLeft: Dp,
    cardTop: Dp,
    cardSize: Dp,
    cardCorner: Dp,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    artworkInteraction: Modifier = Modifier,
    tabletGeometry: EditorialArtworkGeometry? = null,
    tabletPortrait: Boolean = false,
    tabletStaticLeadingMargin: Float? = null,
) {
    val specialArtwork = movie != null || kotlin.math.abs(aspect - 1f) > .01f
    val dimensions = tabletGeometry ?: remember(width, height, aspect, controlStart, landscape, specialArtwork, tabletPortrait) {
        editorialArtworkGeometry(width.value, height.value, aspect, controlStart.value, landscape, specialArtwork, tabletPortrait)
    }
    if (dimensions.imageWidth <= 0f || dimensions.imageHeight <= 0f) return
    val t = progress().coerceIn(0f, 1f)
    val pose = editorialArtworkPose(dimensions, cardLeft.value, cardTop.value,
        cardSize.value, cardCorner.value, aspect, landscape, t)
    val sharp = rememberGraphicsLayer()
    val soft = rememberGraphicsLayer()
    val masked = rememberGraphicsLayer()
    val leading = rememberGraphicsLayer()
    val leadingBlend = rememberGraphicsLayer()
    // Sample the actual lower/right edge off the UI thread. Use the album's
    // palette only until sampling succeeds; never pull a neutral/black shade.
    val ground by produceState(editorialGround(background), poster, landscape, background) {
        if (!landscape) return@produceState
        val image = poster ?: return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching { editorialGround(edgeColor(image, landscape)) }.getOrDefault(editorialGround(background))
        }
    }
    Box(modifier.clipToBounds().graphicsLayer {
        compositingStrategy = if (!landscape && t > 0f) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
    }.drawWithCache {
        if (t <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val axis = if (landscape) size.width else size.height
        val cross = if (landscape) size.height else size.width
        if (axis <= 0f || cross <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
        val pxPerDp = density
        val start = pose.blendStart * pxPerDp
        val end = pose.blendEnd * pxPerDp
        val span = (end - start).coerceAtLeast(1f)
        val ratio = minOf(1f, 152f / cross)
        val bandLength = (span * ratio).roundToInt().coerceAtLeast(1)
        val bandCross = (cross * ratio).roundToInt().coerceAtLeast(1)
        val bandSize = if (landscape) IntSize(bandLength, bandCross) else IntSize(bandCross, bandLength)
        val sx = bandSize.width / (if (landscape) span else cross)
        val sy = bandSize.height / (if (landscape) cross else span)
        val blurAmount = if (specialArtwork) (bandCross * .19f).coerceIn(2f, 30f) else (bandCross * .085f).coerceIn(2f, 16f)
        soft.renderEffect = RenderEffect.createBlurEffect(blurAmount, blurAmount, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
        masked.compositingStrategy = CompositingStrategy.Offscreen
        leadingBlend.compositingStrategy = CompositingStrategy.Offscreen
        if (specialArtwork && landscape) leading.renderEffect = RenderEffect.createBlurEffect(blurAmount, blurAmount,
            Shader.TileMode.CLAMP).asComposeRenderEffect()

        fun gradient(vararg stops: Pair<Float, Color>, a: Float, b: Float): Brush =
            if (landscape) Brush.horizontalGradient(*stops, startX = a, endX = b)
            else Brush.verticalGradient(*stops, startY = a, endY = b)

        val mask = if (specialArtwork && landscape) gradient(
            0f to Color.Transparent, .16f to Color.Black.copy(alpha = .35f * t),
            .35f to Color.Black.copy(alpha = t), 1f to Color.Black.copy(alpha = t),
            a = 0f, b = bandLength.toFloat(),
        ) else gradient(
            0f to Color.Transparent, .21f to Color.Black.copy(alpha = .12f * t),
            .53f to Color.Black.copy(alpha = .83f * t), 1f to Color.Black.copy(alpha = t),
            a = 0f, b = bandLength.toFloat(),
        )
        // The movie reference retains the same player background throughout
        // the portrait reveal. Only the artwork is progressively masked out.
        val shade = gradient(
            0f to Color.Transparent, .24f to ground.copy(alpha = .08f * t),
            .52f to ground.copy(alpha = .42f * t), .78f to ground.copy(alpha = .84f * t),
            1f to ground.copy(alpha = t),
            a = start, b = end.coerceAtLeast(start + 1f),
        )
        val fade = gradient(
            0f to Color.Black, .20f to Color.Black.copy(alpha = 1f - .06f * t),
            .48f to Color.Black.copy(alpha = 1f - .35f * t),
            .72f to Color.Black.copy(alpha = 1f - .75f * t),
            1f to Color.Black.copy(alpha = 1f - t),
            a = start, b = end.coerceAtLeast(start + 1f),
        )
        onDrawWithContent {
            sharp.record { this@onDrawWithContent.drawContent() }
            if (landscape) drawRect(ground.copy(alpha = t))
            drawLayer(sharp)
            if (specialArtwork && landscape && pose.left > 0f) {
                val leftPx = pose.left * pxPerDp
                // Blur across the border, not just the reflected side. Increasing
                // the region slightly into the image removes the vertical seam.
                val leadingSpan = leftPx + pose.width * pxPerDp * .065f
                val lowW = (leadingSpan * ratio).roundToInt().coerceAtLeast(1)
                val lowH = bandCross
                val factor = maxOf(1f, leftPx / (pose.width * pxPerDp * .18f))
                val bounds = IntSize(lowW, lowH)
                leading.record(size = bounds) {
                    scale(lowW / leadingSpan, lowH / cross, Offset.Zero) {
                        drawLayer(sharp)
                        clipRect(left = 0f, top = 0f, right = leftPx, bottom = cross) {
                            scale(-factor, 1f, Offset(leftPx, 0f)) { drawLayer(sharp) }
                        }
                    }
                }
                leadingBlend.record(size = bounds) {
                    drawLayer(leading)
                    val edgeFraction = (leftPx / leadingSpan).coerceIn(0f, .98f)
                    drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = t),
                        edgeFraction to Color.Black.copy(alpha = t), 1f to Color.Transparent,
                        startX = 0f, endX = lowW.toFloat()), blendMode = BlendMode.DstIn)
                }
                clipRect(right = leadingSpan) {
                    scale(leadingSpan / lowW, cross / lowH, Offset.Zero) { drawLayer(leadingBlend) }
                    drawRect(Brush.horizontalGradient(0f to ground, 1f to Color.Transparent,
                        startX = 0f, endX = leadingSpan))
                }
            }
            // Pre-scale the lower band without sampling an entire display-sized
            // blurred layer. The original layer remains sharp above the band.
            soft.record(size = bandSize) {
                scale(sx, sy, Offset.Zero) {
                    translate(left = if (landscape) -start else 0f,
                        top = if (landscape) 0f else -start) {
                        drawLayer(sharp)
                        if (specialArtwork) {
                            // Extend just the image foot/side from existing pixels. A
                            // narrow source strip is reflected into the feather band,
                            // so no repeated subject or abrupt edge appears below it.
                            val edge = if (landscape) (pose.left + pose.width) * pxPerDp else (pose.top + pose.height) * pxPerDp
                            val extra = end - edge
                            if (extra > 0f) {
                                val sourceSpan = (if (landscape) pose.width else pose.height) * pxPerDp
                                val stretch = maxOf(1f, extra / (sourceSpan * .18f))
                                if (landscape) clipRect(left = edge, top = 0f, right = end, bottom = cross) {
                                    scale(-stretch, 1f, Offset(edge, 0f)) { drawLayer(sharp) }
                                } else clipRect(left = 0f, top = edge, right = cross, bottom = end) {
                                    scale(1f, -stretch, Offset(0f, edge)) { drawLayer(sharp) }
                                }
                            }
                        }
                    }
                }
            }
            masked.record(size = bandSize) {
                drawLayer(soft)
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
            translate(left = if (landscape) start else 0f,
                top = if (landscape) 0f else start) {
                scale(1f / sx, 1f / sy, Offset.Zero) { drawLayer(masked) }
            }
            if (landscape) drawRect(shade)
            else {
                drawRect(fade, blendMode = BlendMode.DstIn)
                // Fade the sharp picture into the sampled ambient field, rather
                // than reflecting and stretching a thin vertical strip of pixels.
                tabletStaticLeadingMargin?.let { drawTabletStaticArtworkSeam(t, it) }
            }
        }
    }) {
        val shape = RoundedCornerShape(pose.corner.dp)
        val shadow = if (!landscape && tabletGeometry == null && t < 1f) Modifier.dropShadow(shape) {
            applyPlayerArtworkShadow(cardSize, visibility = 1f - t)
        } else Modifier
        Box(Modifier.offset(pose.left.dp, pose.top.dp)
            .then(if (specialArtwork && landscape || tabletGeometry != null && pose.height > height.value) Modifier.wrapContentSize(Alignment.TopStart, unbounded = true) else Modifier)
            .size(pose.width.dp, pose.height.dp)
            .then(shadow).clip(shape).then(artworkInteraction)) {
            if (poster != null) Image(
                remember(poster) { poster.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                alignment = if (landscape && !specialArtwork) Alignment.Center else Alignment.TopCenter,
                contentScale = ContentScale.Crop,
            )
            LocalMotionArtwork(movie, enabled = playMovie && t >= .995f,
                modifier = Modifier.fillMaxSize(), topAligned = !landscape || specialArtwork)
        }
    }
}
