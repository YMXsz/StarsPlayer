package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.os.Build
import android.os.Process
import android.os.Trace
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.LruCache
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Rasterizes the shaped text in its measured position once. Sampling the resulting texture
 * at fractional positions avoids the native text rasterizer snapping the animated baseline.
 */
internal class LyricGlyphInk private constructor(
    private val cache: Cache,
    private val shape: Shape,
    private val sourcePaint: TextPaint,
    shadowRadius: Float,
    private val originX: Float,
    private val originY: Float,
) {
    private val bodyBounds = RectF(originX, originY, originX + shape.width, originY + shape.height)
    private val haloBounds = RectF()
    private val paintedBodyBounds = RectF()
    private val haloKey = if (shadowRadius * shape.samples > 1f) HaloKey(shape, shadowRadius) else null
    private var haloQueued = false
    private var retainedBody: Texture? = null
    private var retainedHalo: Texture? = null
    val colorGlyph get() = shape.colorGlyph
    val hasHalo get() = haloKey != null

    fun drawHalo(
        canvas: Canvas,
        paint: Paint,
        alpha: Int,
        glowAlpha: Float,
        glowRadius: Float,
        scale: Float,
        shiftX: Float,
        shiftY: Float,
        retainTexture: Boolean = false,
    ) {
        val key = haloKey ?: return
        if (glowAlpha <= 0f) {
            releaseHalo()
            return
        }
        val glyph = retainedHalo ?: if (canvas.isHardwareAccelerated) {
            // A cold glow used to synchronously blur a bitmap on the handoff frame.
            // Keep drawing the original word; the same halo joins the next eligible
            // frame when the bounded background worker has published it.
            cache.haloTextureIfReady(key, retainTexture)?.also { if (retainTexture) retainedHalo = it }
                ?: run {
                    haloQueued = cache.prepareHalo(key, bodyTexture(retainTexture))
                    return
                }
        } else cache.haloTexture(key, retainTexture) {
            bodyTexture(retainTexture)
        }.also { if (retainTexture) retainedHalo = it }
        // Fade in the cached full-radius shadow during the initial radius ramp.
        val fraction = (glowRadius / key.radius).coerceIn(0f, 1f)
        val x = originX + glyph.x / glyph.density
        val y = originY + glyph.y / glyph.density
        val halo = glyph.bitmap
        haloBounds.set(x * scale + shiftX, y * scale + shiftY,
            (x + halo.width / glyph.density) * scale + shiftX,
            (y + halo.height / glyph.density) * scale + shiftY)
        paint.alpha = (alpha * glowAlpha * fraction).roundToInt()
        cache.drawTexture(canvas, glyph, haloBounds, paint)
    }

    fun drawBody(
        canvas: Canvas,
        paint: Paint,
        alpha: Int,
        scale: Float,
        shiftX: Float,
        shiftY: Float,
        warmHalo: Boolean = false,
        retainTexture: Boolean = false,
    ) {
        val glyph = bodyTexture(retainTexture)
        if (warmHalo && haloKey != null && !haloQueued) {
            haloQueued = cache.prepareHalo(haloKey, glyph)
        }
        paint.alpha = alpha
        val bounds = if (scale == 1f && shiftX == 0f && shiftY == 0f) {
            bodyBounds
        } else {
            paintedBodyBounds.apply {
                set(bodyBounds.left * scale + shiftX, bodyBounds.top * scale + shiftY,
                    bodyBounds.right * scale + shiftX, bodyBounds.bottom * scale + shiftY)
            }
        }
        cache.drawTexture(canvas, glyph, bounds, paint)
    }

    fun releaseHalo() {
        if (retainedHalo == null) return
        retainedHalo = null
        cache.release(checkNotNull(haloKey))
    }

    internal fun prewarmIn(targetCache: Cache) = targetCache.prepareBody(shape, sourcePaint)

    internal fun prewarmBeforeFirstDraw(targetCache: Cache, budget: ColdInkBudget) =
        targetCache.prepareColdBody(shape, sourcePaint, budget)

    internal fun collectColdTask(paint: TextPaint, targetCache: Cache = cache): (ColdInkBudget) -> Unit =
        { budget -> targetCache.prepareColdBody(shape, paint, budget) }

    internal class ColdInkBudget(private var masks: Int = 96, private var bytes: Int = 4_500_000) {
        fun claim(shape: Shape): Boolean {
            val pixels = shape.width.toLong() * shape.height * shape.samples * shape.samples
            val size = pixels * if (shape.colorGlyph) 4 else 1
            if (masks <= 0 || size > bytes) return false
            masks--
            bytes -= size.toInt()
            return true
        }
    }

    internal fun fork(targetCache: Cache): LyricGlyphInk =
        LyricGlyphInk(targetCache, shape, sourcePaint, haloKey?.radius ?: 0f, originX, originY)

    fun releaseTextures() {
        releaseHalo()
        if (retainedBody != null) {
            retainedBody = null
            cache.release(shape)
        }
        haloQueued = false
    }

    private fun bodyTexture(retain: Boolean): Texture =
        retainedBody ?: cache.bodyTexture(shape, sourcePaint, retain).also {
            if (retain) retainedBody = it
        }

    internal data class Texture(
        val bitmap: Bitmap,
        val density: Float,
        val x: Int = 0,
        val y: Int = 0,
    ) {
        // Retained with the original texture; no second bitmap or extra layer.
        val maskShader by lazy(LazyThreadSafetyMode.NONE) {
            BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                if (Build.VERSION.SDK_INT >= 33) it.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            }
        }
    }

    internal sealed interface TextureKey

    internal data class HaloKey(val shape: Shape, val radius: Float) : TextureKey

    internal data class Shape(
        val text: String,
        val rtl: Boolean,
        val typeface: Typeface?,
        val size: Float,
        val tracking: Float,
        val flags: Int,
        val leftPadding: Int,
        val baseline: Int,
        val width: Int,
        val height: Int,
    ) : TextureKey {
        val samples: Int get() = if (width <= 2_048 && height <= 1_024 && width * height <= 96_000) 2 else 1
        val colorGlyph: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
            var offset = 0
            while (offset < text.length) {
                val point = text.codePointAt(offset)
                if (point == 0xFE0F || UCharacter.hasBinaryProperty(point, UProperty.EMOJI_PRESENTATION)) {
                    return@lazy true
                }
                offset += Character.charCount(point)
            }
            false
        }
    }

    class Cache(private val maxBytes: Int = 1_536 * 1024) {
        internal data class Stats(
            val hits: Long,
            val misses: Long,
            val entries: Int,
            val bytes: Int,
            val maxBytes: Int,
        )

        private val entries = object : LruCache<TextureKey, Texture>(maxBytes) {
            override fun sizeOf(key: TextureKey, value: Texture): Int = value.bitmap.allocationByteCount
        }
        private class Retained(val texture: Texture, var users: Int = 1)

        // Visible rows share these references on the UI thread. An active body survives
        // cache pressure until its row releases it, even if halo prewarm fills the LRU.
        private val retained = HashMap<TextureKey, Retained>()
        private val queuedHalos = HashSet<HaloKey>()
        private val queuedBodies = HashSet<Shape>()
        private val shaderToBand = Matrix()
        private val shaderToBitmap = Matrix()

        // ALPHA_8 image drawing on some hardware/color-space pipelines can turn partially opaque white
        // ink into gray translucent ink. Sample the glyph and sweep as coverage,
        // not as color, and premultiply white exactly once. No per-glyph saveLayer.
        private val flatInk by lazy {
            LinearGradient(0f, 0f, 1f, 0f, Color.WHITE, Color.WHITE, Shader.TileMode.CLAMP)
        }
        private val coverageInkPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        private val coverageInkShader: RuntimeShader? by lazy {
            // An unavailable/vendor-rejected RuntimeShader is tried once per cache only.
            // Retain the existing bitmap path as a safe fallback.
            runCatching {
                RuntimeShader("""
                    uniform shader glyphMask;
                    uniform shader inkMask;
                    uniform float2 glyphOrigin;
                    uniform float2 glyphPixelsPerUnit;
                    uniform float opacity;
                    layout(color) uniform half4 inkColor;
                    half4 main(float2 p) {
                        half glyph = glyphMask.eval((p - glyphOrigin) * glyphPixelsPerUnit).a;
                        half alpha = clamp(glyph * inkMask.eval(p).a * opacity, 0.0, 1.0);
                        return half4(inkColor.rgb * alpha, alpha);
                    }
                """.trimIndent()).apply {
                    setColorUniform("inkColor", Color.WHITE)
                }
            }.onFailure { android.util.Log.w("LyricKt", "Coverage ink shader unavailable; using bitmap ink", it) }.getOrNull()
        }

        private var coverageInkDisabled = false
        private var coverageInkValidated = false

        private fun drawCoverageInk(canvas: Canvas, texture: Texture, bounds: RectF, paint: Paint,
            coverage: RuntimeShader) {
            val bitmap = texture.bitmap
            coverage.setInputShader("glyphMask", texture.maskShader)
            coverage.setInputShader("inkMask", paint.shader ?: flatInk)
            coverage.setFloatUniform("glyphOrigin", bounds.left, bounds.top)
            coverage.setFloatUniform("glyphPixelsPerUnit", bitmap.width / bounds.width(), bitmap.height / bounds.height())
            coverage.setFloatUniform("opacity", paint.alpha / 255f)
            coverageInkPaint.shader = coverage
            canvas.drawRect(bounds, coverageInkPaint)
        }

        internal fun drawTexture(canvas: Canvas, texture: Texture, bounds: RectF, paint: Paint) {
            val bitmap = texture.bitmap
            val shader = paint.shader
            val coverage = if (!coverageInkDisabled && shouldUseCoverageInk(Build.VERSION.SDK_INT,
                    canvas.isHardwareAccelerated, bitmap.config == Bitmap.Config.ALPHA_8, !bounds.isEmpty))
                coverageInkShader else null
            if (coverage != null) {
                if (coverageInkValidated) {
                    drawCoverageInk(canvas, texture, bounds, paint, coverage)
                    return
                }
                // Also guard the first shader binding/recording. Subsequent frames
                // take the normal direct path, or the old path after one failure.
                if (runCatching { drawCoverageInk(canvas, texture, bounds, paint, coverage) }
                        .onFailure { android.util.Log.w("LyricKt", "Coverage ink binding failed; using bitmap ink", it) }
                        .isSuccess) {
                    coverageInkValidated = true
                    return
                }
                coverageInkDisabled = true
            }
            if (shader == null || bitmap.config != Bitmap.Config.ALPHA_8) {
                canvas.drawBitmap(bitmap, null, bounds, paint)
                return
            }

            // Alpha masks sample their paint shader in bitmap space. Make the bitmap
            // placement explicit and undo it in the shader to keep the feather in band space.
            val scaleX = bounds.width() / bitmap.width
            val scaleY = bounds.height() / bitmap.height
            val hasShaderMatrix = shader.getLocalMatrix(shaderToBand)
            shaderToBitmap.setScale(1f / scaleX, 1f / scaleY)
            shaderToBitmap.preTranslate(-bounds.left, -bounds.top)
            if (hasShaderMatrix) shaderToBitmap.preConcat(shaderToBand)

            val saved = canvas.save()
            try {
                canvas.translate(bounds.left, bounds.top)
                canvas.scale(scaleX, scaleY)
                shader.setLocalMatrix(shaderToBitmap)
                canvas.drawBitmap(bitmap, 0f, 0f, paint)
            } finally {
                shader.setLocalMatrix(if (hasShaderMatrix) shaderToBand else null)
                canvas.restoreToCount(saved)
            }
        }

        fun get(
            text: String,
            start: Int,
            end: Int,
            rtl: Boolean,
            paint: TextPaint,
            x: Float,
            width: Float,
            top: Float,
            bottom: Float,
            baseline: Float,
            shadowRadius: Float,
        ): LyricGlyphInk {
            val pad = ceil(paint.textSize * .25f).toInt().coerceAtLeast(3)
            // Placement stays fractional on the quad. The same run has one cache key
            // even when it occurs at a different fractional x in another bubble or word cell.
            val shape = Shape(
                text.substring(start, end), rtl, paint.typeface, paint.textSize, paint.letterSpacing, paint.flags,
                pad, (baseline - top).roundToInt() + pad,
                (ceil(width).toInt() + pad * 2).coerceAtLeast(1),
                (ceil(bottom - top).toInt() + pad * 2).coerceAtLeast(1),
            )
            return LyricGlyphInk(this, shape, paint, shadowRadius, x - pad, top - pad)
        }

        internal fun bodyTexture(shape: Shape, paint: TextPaint, retain: Boolean): Texture = texture(shape, retain) {
            val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
            if (tracing) Trace.beginSection("LyricKt.glyphRaster")
            try {
                rasterize(shape, paint).also {
                    it.bitmap.prepareToDraw()
                    entries.put(shape, it)
                }
            } finally {
                if (tracing) Trace.endSection()
            }
        }

        internal fun haloTexture(key: HaloKey, retain: Boolean, body: () -> Texture): Texture =
            texture(key, retain) { rasterizeHalo(key, body()) }

        internal fun haloTextureIfReady(key: HaloKey, retain: Boolean): Texture? {
            retained[key]?.let { resident ->
                if (retain) resident.users++
                return resident.texture
            }
            val ready = entries.get(key) ?: return null
            if (retain) retained[key] = Retained(ready)
            return ready
        }

        private inline fun texture(key: TextureKey, retain: Boolean, create: () -> Texture): Texture {
            val resident = retained[key]
            if (resident != null) {
                if (retain) resident.users++
                return resident.texture
            }
            val texture = entries.get(key) ?: create()
            if (retain) retained[key] = Retained(texture)
            return texture
        }

        internal fun release(key: TextureKey) {
            val resident = checkNotNull(retained[key])
            resident.users--
            if (resident.users == 0) {
                retained.remove(key)
                entries.put(key, resident.texture)
            }
        }

        /** The layout and its paint have not yet been published to the UI. */
        internal fun prepareColdBody(key: Shape, paint: TextPaint, budget: ColdInkBudget) {
            if (entries.get(key) != null || !budget.claim(key)) return
            val texture = rasterize(key, paint)
            val published = synchronized(entries) {
                if (entries.get(key) != null) false else {
                    entries.put(key, texture)
                    true
                }
            }
            if (published) texture.bitmap.prepareToDraw()
        }

        /** Snapshot the UI paint; the worker touches only its own bitmap and cache entries. */
        internal fun prepareBody(key: Shape, paint: TextPaint) {
            if (retained.containsKey(key) || entries.get(key) != null) return
            synchronized(queuedBodies) {
                if (queuedBodies.size >= 32 || !queuedBodies.add(key)) return
            }
            val paintCopy = TextPaint(paint)
            haloWorker.execute {
                try {
                    if (entries.get(key) == null) {
                        val texture = rasterize(key, paintCopy)
                        synchronized(entries) {
                            if (entries.get(key) == null) entries.put(key, texture)
                        }
                        texture.bitmap.prepareToDraw()
                    }
                } finally {
                    synchronized(queuedBodies) { queuedBodies.remove(key) }
                }
            }
        }

        /** Warm only glyphs that were drawn, with a bounded backlog during rapid scrolling. */
        internal fun prepareHalo(key: HaloKey, body: Texture): Boolean {
            if (retained.containsKey(key) || entries.get(key) != null) return true
            synchronized(queuedHalos) {
                if (key in queuedHalos) return true
                if (queuedHalos.size >= MAX_QUEUED_HALOS) return false
                queuedHalos.add(key)
            }
            haloWorker.execute {
                try {
                    if (entries.get(key) == null) rasterizeHalo(key, body, prewarm = true)
                } finally {
                    synchronized(queuedHalos) { queuedHalos.remove(key) }
                }
            }
            return true
        }

        internal fun statsForTest(): Stats = Stats(
            hits = entries.hitCount().toLong(),
            misses = entries.missCount().toLong(),
            entries = entries.snapshot().size,
            bytes = entries.size(),
            maxBytes = maxBytes,
        )

        private fun rasterize(shape: Shape, paint: TextPaint): Texture {
            // Two samples per axis leave enough precision for a 0.05em float even
            // with the fixed-point bilinear path used by software Canvas.
            val samples = shape.samples
            val density = samples.toFloat()
            val config = if (shape.colorGlyph) Bitmap.Config.ARGB_8888 else Bitmap.Config.ALPHA_8
            val body = Bitmap.createBitmap(shape.width * samples, shape.height * samples, config)
            body.density = Bitmap.DENSITY_NONE
            Canvas(body).apply {
                scale(density, density)
                drawTextRun(shape.text, 0, shape.text.length, 0, shape.text.length,
                    shape.leftPadding.toFloat(), shape.baseline.toFloat(), shape.rtl, paint)
            }
            return Texture(body, density)
        }

        private fun rasterizeHalo(key: HaloKey, body: Texture, prewarm: Boolean = false): Texture {
            val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
            if (tracing) {
                Trace.beginSection(if (prewarm) "LyricKt.haloPrewarm" else "LyricKt.haloRaster")
            }
            try {
                val offset = IntArray(2)
                val sigma = key.radius * body.density / 2f
                // Match the CSS text-shadow sigma in Android's mask filter.
                val blur = Paint().apply {
                    color = Color.WHITE
                    maskFilter = BlurMaskFilter((sigma - .5f) / .57735026f, BlurMaskFilter.Blur.NORMAL)
                }
                val halo = body.bitmap.extractAlpha(blur, offset).apply {
                    density = Bitmap.DENSITY_NONE
                }
                val texture = Texture(halo, body.density, offset[0], offset[1])
                // A frame can need the halo before the worker finishes. Keep the texture
                // already published by either path so its GPU upload can be reused.
                val published = synchronized(entries) { entries.get(key) ?: texture.also { entries.put(key, it) } }
                if (published === texture) halo.prepareToDraw()
                return published
            } finally {
                if (tracing) Trace.endSection()
            }
        }

        companion object {
            // Do not infer actual hardware compositing from Window.colorMode: an
            // OEM can still render into a wide/HDR composition space in default mode.
            internal fun shouldUseCoverageInk(
                api: Int, hardware: Boolean, alphaMask: Boolean, nonEmpty: Boolean,
            ): Boolean = api >= 33 && hardware && alphaMask && nonEmpty

            private const val MIN_LYRIC_BYTES = 16 * 1024 * 1024
            private const val MAX_LYRIC_BYTES = 24 * 1024 * 1024
            private const val REFERENCE_SCALED_DENSITY = 3f
            private const val MAX_QUEUED_HALOS = 16
            private val haloWorker = Executors.newSingleThreadExecutor { work ->
                Thread({
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    work.run()
                }, "LyricKt glow").apply { isDaemon = true }
            }

            /**
             * Leaves room for both the outgoing and incoming lyric viewports during a seek.
             * At ordinary phone density this is 16 MiB. Larger text scales grow the budget
             * quadratically, capped at 24 MiB.
             */
            internal fun forLyrics(metrics: DisplayMetrics): Cache =
                Cache(recommendedBytesFor(metrics))

            internal fun recommendedBytesFor(metrics: DisplayMetrics): Int {
                val scale = (metrics.scaledDensity / REFERENCE_SCALED_DENSITY).coerceAtLeast(1f)
                val scaled = (MIN_LYRIC_BYTES.toDouble() * scale * scale).roundToLong()
                return scaled.coerceIn(MIN_LYRIC_BYTES.toLong(), MAX_LYRIC_BYTES.toLong()).toInt()
            }
        }
    }
}
