/*
 * Mesh geometry adapted from Pear Wall (Apache-2.0).
 * The shading follows its album-art composition and Lyricify-style color material,
 * implemented for Android's Canvas as one live RuntimeShader rather than GL targets.
 */
package mx.starsplayer.music

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import mx.starsplayer.music.pearfluid.MeshData
import mx.starsplayer.music.pearfluid.PearMeshMesh
import kotlin.math.roundToInt

/** One continuous field. On older Android versions retain the existing compatible renderer. */
internal class PlaybackFluidRenderer(experimental: Boolean = false) {
    private val textured = if (experimental && Build.VERSION.SDK_INT >= 33) {
        runCatching { TexturedCurveRenderer() }.onFailure {
            Log.w("StarsTextureCurve", "Experimental texture renderer unavailable", it)
        }.getOrNull()
    } else null
    private val pear = if (Build.VERSION.SDK_INT >= 33) {
        runCatching { PearFluidRenderer() }.onFailure {
            Log.w("StarsPearFluid", "Native background shader unavailable", it)
        }.getOrNull()
    } else null
    private val legacy by lazy { SharedFluidRenderer() }

    fun update(w: Float, h: Float, time: Float, pulse: Float, amount: Float) {
        if (Build.VERSION.SDK_INT >= 33 && textured != null) textured.update(w, h, time, pulse, amount)
        else if (Build.VERSION.SDK_INT >= 33 && pear != null) pear.update(w, h, time, pulse, amount)
        else legacy.update(w, h, time, pulse, amount)
    }

    fun draw(canvas: Canvas, cover: SharedFluidCover?, alpha: Float) {
        if (Build.VERSION.SDK_INT >= 33 && textured != null && canvas.isHardwareAccelerated) textured.draw(canvas, cover, alpha)
        else if (Build.VERSION.SDK_INT >= 33 && pear != null) pear.draw(canvas, cover, alpha)
        else legacy.draw(canvas, cover, alpha)
    }

    fun drawShade(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= 33 && textured != null && canvas.isHardwareAccelerated) return
        if (Build.VERSION.SDK_INT >= 33 && pear != null) pear.drawShade(canvas)
        else legacy.drawShade(canvas)
    }
}

/** Static softened artwork input, cached mesh buffers, continuous GPU color flow.
 * No bitmap mutation, native surface, or framebuffer readback occurs between tracks.
 */
@RequiresApi(33)
private class PearFluidRenderer {
    private class Material {
        val shader = RuntimeShader(PEAR_SHADER)
        var cover: SharedFluidCover? = null
        fun bind(artwork: SharedFluidCover) {
            if (cover === artwork) return
            cover = artwork
            val input = BitmapShader(artwork.texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            input.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            shader.setInputShader("album", input)
            shader.setFloatUniform("textureSize", artwork.texture.width.toFloat(), artwork.texture.height.toFloat())
            shader.setColorUniform("baseColor", artwork.base)
        }
    }

    private var first = Material()
    private var second = Material()
    private var portrait = true
    private var mesh: MeshData = PearMeshMesh.create(true, 1)
    private var positions = FloatArray(mesh.vertices.size / 3)
    private var tex = positions.copyOf()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private var shade: LinearGradient? = null
    private var width = 0f
    private var height = 0f
    private var time = Float.NaN
    private var pulse = Float.NaN
    private var amount = Float.NaN

    fun update(w: Float, h: Float, seconds: Float, imageScale: Float, lyricAmount: Float) {
        if (w <= 0f || h <= 0f) return
        val nextPortrait = w <= h
        if (portrait != nextPortrait) {
            portrait = nextPortrait
            mesh = PearMeshMesh.create(portrait, 1)
            positions = FloatArray(mesh.vertices.size / 3)
            tex = positions.copyOf()
        }
        val nextAmount = lyricAmount.coerceIn(0f, 1f)
        val nextPulse = sharedFluidPulseTravel(imageScale)
        if (width == w && height == h && time == seconds && pulse == nextPulse && amount == nextAmount) return
        if (width != w || height != h) {
            bounds.set(0f, 0f, w, h)
            shade = LinearGradient(0f, 0f, 0f, h,
                intArrayOf(0x00000000, 0x00000000, 0x70000000),
                floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        }
        width = w
        height = h
        time = seconds
        pulse = nextPulse
        amount = nextAmount
        val morph = lyricifyMeshMix(seconds)
        // The real control mesh is released into the lyric pane, then gently contracts
        // toward an ordinary rectilinear field. The clock is never reset.
        // Preserve the calibrated, subtly warped playback background.
        val points = mesh.vertices
        for (i in positions.indices step 2) {
            val src = i * 3
            val u = points[src + 4]
            val v = points[src + 5]
            val mx = (points[src] + (points[src + 2] - points[src]) * morph) * .5f + .5f
            val my = (points[src + 1] + (points[src + 3] - points[src + 1]) * morph) * .5f + .5f
            // Keep the outer rectangle exact for complete coverage during either mode.
            val strength = pearFluidWarpStrength(u, v, amount)
            positions[i] = (u + (mx - u) * strength) * w
            positions[i + 1] = (1f - (v + (my - v) * strength)) * h
            tex[i] = u * w
            tex[i + 1] = (1f - v) * h
        }
    }

    private fun material(cover: SharedFluidCover): Material {
        if (first.cover === cover) return first
        if (second.cover === cover) return second
        val slot = second
        second = first
        first = slot
        slot.bind(cover)
        return slot
    }

    fun draw(canvas: Canvas, cover: SharedFluidCover?, alpha: Float) {
        if (cover == null || alpha <= .001f || width <= 0f || height <= 0f) return
        val m = material(cover)
        m.shader.setFloatUniform("canvasSize", width, height)
        m.shader.setFloatUniform("phase", time)
        m.shader.setFloatUniform("lyricsMix", amount)
        m.shader.setFloatUniform("beat", pulse)
        paint.shader = m.shader
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, positions.size, positions, 0, tex, 0,
            null, 0, mesh.indices, 0, mesh.indices.size, paint)
        paint.shader = null
        paint.alpha = 255
    }

    fun drawShade(canvas: Canvas) {
        paint.shader = shade
        canvas.drawRect(bounds, paint)
        paint.shader = null
    }
}

/** Smoothly join the fixed perimeter to the flowing inner control mesh. */
internal fun pearFluidWarpStrength(u: Float, v: Float, lyricsMix: Float): Float {
    val edge = (minOf(u, 1f-u, v, 1f-v) / .17f).coerceIn(0f, 1f)
    return (.055f + .705f * lyricsMix.coerceIn(0f, 1f)) * edge * edge * (3f-2f*edge)
}

/** Three separable box passes approximate broad album-art defocus, once per track. */
internal fun pearSoftArtwork(source: IntArray, side: Int): IntArray {
    require(side > 0 && source.size == side * side)
    val radius = (side / 10).coerceAtLeast(1)
    var current = source.copyOf()
    repeat(3) {
        repeat(2) { axis ->
            val next = IntArray(current.size)
            for (y in 0 until side) for (x in 0 until side) {
                var r = 0; var g = 0; var b = 0
                for (d in -radius..radius) {
                    val xx = if (axis == 0) (x+d).coerceIn(0,side-1) else x
                    val yy = if (axis == 1) (y+d).coerceIn(0,side-1) else y
                    val c = current[yy*side+xx]
                    r += c ushr 16 and 255; g += c ushr 8 and 255; b += c and 255
                }
                val n = radius*2+1
                next[y*side+x] = lyricifyRgb(r/n,g/n,b/n)
            }
            current = next
        }
    }
    return current
}

private const val PEAR_SHADER = """
    uniform shader album;
    uniform float2 canvasSize;
    uniform float2 textureSize;
    layout(color) uniform half4 baseColor;
    uniform float phase;
    uniform float lyricsMix;
    uniform float beat;

    float2 rotate(float2 p, float a) {
        float s = sin(a);
        float c = cos(a);
        return float2(p.x*c-p.y*s,p.x*s+p.y*c);
    }
    half3 sampleArt(float2 uv) {
        return album.eval(clamp(uv, float2(0.012), float2(0.988)) * textureSize).rgb;
    }
    float weight(float2 p, float2 center, float2 radius) {
        float2 q = (p-center)/radius;
        return 1.0-smoothstep(0.18,1.0,dot(q,q));
    }

    half4 main(float2 xy) {
        float2 uv = xy / canvasSize;
        float t = phase * 0.05235987756;
        float flow = mix(0.065,1.0,lyricsMix);
        float2 aspect = float2(min(1.0,canvasSize.x/canvasSize.y),
                               min(1.0,canvasSize.y/canvasSize.x));
        float2 p = (uv-0.5)*aspect;
        // Preserve the cover-derived base material in both modes. Three soft,
        // intersecting artwork planes move through the pinched curve rather than
        // spinning a full-screen rectangle.
        float2 beatTravel = beat * float2(cos(t*3.0+0.34),sin(t*3.0+0.34));
        float2 motion = flow*(float2(0.22*sin(t*2.0),0.16*cos(t*2.0))+beatTravel*0.72);
        float2 p0 = p/1.28+motion;
        float2 q0 = mix(p0,rotate(p0,t+0.25),flow);
        float2 center1 = float2(0.26+0.13*flow*sin(2.0*t+0.3),0.29+0.16*flow*cos(t));
        float2 center2 = float2(0.73+0.12*flow*cos(2.0*t+0.4),0.71+0.12*flow*sin(t+1.3));
        float2 p1 = (uv-center1)*aspect/0.76+beatTravel*0.64;
        float2 p2 = (uv-center2)*aspect/0.79-beatTravel*0.64;
        float2 q1 = mix(p1,rotate(p1,-t*2.0+1.0),flow);
        float2 q2 = mix(p2,rotate(p2,t*3.0-0.4),flow);

        half3 foundation = sampleArt(q0+0.5);
        half3 c1 = sampleArt(q1+0.5);
        half3 c2 = sampleArt(q2+0.5);
        float w1 = weight(uv,center1,float2(0.81,0.70))*mix(0.13,0.48,lyricsMix);
        float w2 = weight(uv,center2,float2(0.79,0.73))*mix(0.10,0.37,lyricsMix);
        half3 color = mix(mix(foundation,c1,half(w1)),c2,half(w2));
        half luma = dot(color,half3(0.2126,0.7152,0.0722));
        color = mix(half3(luma),color,half(mix(1.02,1.18,lyricsMix)));
        color = clamp(color,half3(0.0),half3(1.0));
        color = max(color-half(mix(0.12,0.18,lyricsMix)*pow(max(float(luma),0.0),1.25)),half3(0.0));
        // The ordinary player's base color is strong, but even in lyrics some
        // of it remains below the moving broad, brighter color surface.
        half3 result = mix(baseColor.rgb,color,half(mix(0.26,0.72,lyricsMix)));
        result *= half(mix(0.90,0.80,lyricsMix));
        float noise = fract(52.9829189*fract(dot(xy,float2(0.06711056,0.00583715))))-0.5;
        return half4(clamp(result+half(noise/255.0),half3(0.045),half3(0.97)),1.0);
    }
"""