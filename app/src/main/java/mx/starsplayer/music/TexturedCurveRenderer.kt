package mx.starsplayer.music

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Experimental texture-first background. Screen points flow through an inverse curved
 * mesh into the complete cover, then a separate low-resolution GPU Gaussian pass
 * softens the already deformed texture. No rotated artwork layers or palette patches.
 */
internal fun texturedCurveKnots(seconds: Float, amount: Float, pulse: Float): FloatArray {
    val t = seconds * (2f * PI.toFloat() / SharedFluidLoopSeconds)
    val flow = .075f + .925f * amount.coerceIn(0f, 1f)
    val base = floatArrayOf(.17f, .30f, .53f, .73f, .80f)
    val phase = floatArrayOf(.4f, 1.7f, 2.8f, 4.3f, 5.2f)
    return FloatArray(5) { i ->
        val p = phase[i]
        val drift = .070f * sin(t * 3f + p) + .044f * sin(t * 5f - p * .72f) +
            .021f * sin(t * 7f + i * .86f)
        (base[i] + flow * (drift + pulse * .34f * sin(p + t * 2f))).coerceIn(.07f, .93f)
    }
}

@RequiresApi(33)
internal class TexturedCurveRenderer {
    private class Material {
        val shader = RuntimeShader(TEXTURE_CURVE_SHADER)
        val node = RenderNode("Playback texture curve blur")
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        var cover: SharedFluidCover? = null
        var w = 0
        var h = 0
        fun bind(next: SharedFluidCover) {
            if (cover === next) return
            cover = next
            val tex = next.rawTexture ?: next.texture
            val image = BitmapShader(tex, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            image.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            shader.setInputShader("artwork", image)
            shader.setFloatUniform("textureSize", tex.width.toFloat(), tex.height.toFloat())
            shader.setColorUniform("ground", next.base)
            paint.shader = shader
        }
        fun resize(width: Int, height: Int) {
            if (w == width && h == height) return
            w = width
            h = height
            node.setPosition(0, 0, w, h)
            val radius = minOf(w, h) * .102f
            node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
            shader.setFloatUniform("viewport", w.toFloat(), h.toFloat())
        }
    }

    private var first = Material()
    private var second = Material()
    private var width = 0f
    private var height = 0f
    private var seconds = 0f
    private var pulse = 0f
    private var amount = 0f
    private var field = texturedCurveKnots(0f, 0f, 0f)
    private var renderWidth = 0
    private var renderHeight = 0

    fun update(w: Float, h: Float, time: Float, imageScale: Float, lyricAmount: Float) {
        if (w <= 0f || h <= 0f) return
        width = w
        height = h
        val ratio = 192f / minOf(w, h)
        renderWidth = (w * ratio).roundToInt().coerceIn(1, 560)
        renderHeight = (h * ratio).roundToInt().coerceIn(1, 560)
        seconds = time
        pulse = sharedFluidPulseTravel(imageScale)
        amount = lyricAmount.coerceIn(0f, 1f)
        field = texturedCurveKnots(seconds, amount, pulse)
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
        if (cover == null || alpha <= .001f || width <= 0f || height <= 0f ||
            !canvas.isHardwareAccelerated) return
        val m = material(cover)
        m.resize(renderWidth, renderHeight)
        m.shader.setFloatUniform("phase", seconds * (2f * PI.toFloat() / SharedFluidLoopSeconds))
        m.shader.setFloatUniform("lyricsMix", amount)
        m.shader.setFloatUniform("beat", pulse)
        m.shader.setFloatUniform("knotsA", field[0], field[1], field[2], field[3])
        m.shader.setFloatUniform("knotB", field[4])
        // Draw only the warped full artwork. The node's Gaussian blur runs afterwards
        // on this small render target, not on the lyrics, controls, or screen-sized layer.
        val recording = m.node.beginRecording(renderWidth, renderHeight)
        recording.drawRect(0f, 0f, renderWidth.toFloat(), renderHeight.toFloat(), m.paint)
        m.node.endRecording()
        m.node.alpha = alpha.coerceIn(0f, 1f)
        val save = canvas.save()
        canvas.scale(width / renderWidth, height / renderHeight)
        canvas.drawRenderNode(m.node)
        canvas.restoreToCount(save)
    }
}

private const val TEXTURE_CURVE_SHADER = """
    uniform shader artwork;
    uniform float2 viewport;
    uniform float2 textureSize;
    layout(color) uniform half4 ground;
    uniform float phase;
    uniform float lyricsMix;
    uniform float beat;
    uniform float4 knotsA;
    uniform float knotB;

    float cubic(float a, float b, float c, float d, float t) {
        return b + 0.5*t*((c-a)+t*((2.0*a-5.0*b+4.0*c-d)+t*(3.0*(b-c)+d-a)));
    }
    float curve(float y) {
        float t=clamp(y,0.0,1.0)*4.0;
        if(t<1.0) return cubic(knotsA.x,knotsA.x,knotsA.y,knotsA.z,t);
        if(t<2.0) return cubic(knotsA.x,knotsA.y,knotsA.z,knotsA.w,t-1.0);
        if(t<3.0) return cubic(knotsA.y,knotsA.z,knotsA.w,knotB,t-2.0);
        return cubic(knotsA.z,knotsA.w,knotB,knotB,t-3.0);
    }
    half4 main(float2 xy) {
        float2 p = xy / viewport;
        // Move the boundary itself, not the entire image. The two panels stretch
        // away from a narrow curved confluence running from upper-left to lower-right.
        float center=clamp(curve(p.y),0.045,0.955);
        float delta=p.x-center;
        float span=delta<0.0?center:1.0-center;
        float q=clamp(abs(delta)/span,0.0,1.0);
        float steep=1.0-pow(1.0-q,2.55);
        float u=0.5+sign(delta)*0.5*steep;
        float motion=0.1+lyricsMix*0.9;
        float v=p.y + motion*(0.14*sin(p.y*4.8+phase*3.0+delta*2.2)
                    +0.075*sin(p.x*5.0-phase*4.0+p.y*2.7)
                    +0.105*delta*sin(p.y*5.2+phase*2.0));
        u+=motion*(0.051*sin(p.y*6.0-phase*2.0)+0.024*sin(p.y*9.0+phase*5.0));
        float2 mapped = mix(p,float2(u,v),0.10+lyricsMix*0.90);
        mapped = 0.5+(mapped-0.5)*(1.0-beat*0.65);
        half3 c = artwork.eval(clamp(mapped,float2(0.002),float2(0.998))*textureSize).rgb;
        half lum=dot(c,half3(0.2126,0.7152,0.0722));
        // Preserve local artwork hues (including blue/grey) instead of recoloring
        // every area with the dominant cover color. Compress extreme brightness.
        half3 local=clamp(half3(0.105+0.43*lum)+0.56*(c-lum),half3(0.025),half3(0.86));
        half3 base=ground.rgb;
        half baseLum=dot(base,half3(0.2126,0.7152,0.0722));
        base=clamp(base-half(max(0.0,float(baseLum)-0.50)),half3(0.035),half3(0.94));
        half3 mixed=mix(base,local,half(0.30+0.52*lyricsMix));
        mixed*=half(0.94-0.33*smoothstep(0.30,1.00,p.y));
        return half4(mixed,1.0);
    }
"""
