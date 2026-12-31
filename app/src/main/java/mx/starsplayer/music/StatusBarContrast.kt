package mx.starsplayer.music

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

@Composable
internal fun rememberStatusBarContrastEffectProvider(
    start: Float, end: Float, darkStatus: Boolean, readTone: () -> Color,
): (() -> RenderEffect?)? {
    if (Build.VERSION.SDK_INT < 33) return null
    // Every mask owns its compiled shader. Read the painted tint inside the
    // graphics layer, not in composition. Reuse an effect when the tint is
    // unchanged; the exact (unquantized) uniforms are preserved.
    val shader = remember { runCatching { StatusBarContrastShader() }.getOrNull() } ?: return null
    return remember(shader, start, end, darkStatus, readTone) {
        var previousTone: Color? = null
        var effect: RenderEffect? = null
        val provider: () -> RenderEffect? = {
            val tone = readTone()
            if (previousTone != tone || effect == null) {
                effect = runCatching { shader.create(start, end, darkStatus, tone) }.getOrNull()
                previousTone = tone
            }
            effect
        }
        provider
    }
}

@RequiresApi(33)
private class StatusBarContrastShader {
    private val shader = RuntimeShader(Source)

    // Work underneath the OS icons and only lift/darken areas that need it.
    // On a tinted page the real painted surface is the contrast reference, so a
    // flat area already matching that surface never picks up a neutral strip.
    private companion object {
        const val Source = """
        uniform shader content;
        uniform float bandStart;
        uniform float bandEnd;
        uniform float darkStatus;
        uniform float3 contrastTone;
        half4 main(float2 p) {
            half4 sampled = content.eval(p);
            if (sampled.a < 0.001 || p.y >= bandEnd) return sampled;
            float3 srgb = clamp(float3(sampled.rgb) / sampled.a, 0.0, 1.0);
            float3 linear = toLinearSrgb(srgb);
            float luma = dot(linear, float3(0.2126, 0.7152, 0.0722));
            float coverage = 1.0 - smoothstep(bandStart, bandEnd, p.y);
            float3 reference = toLinearSrgb(contrastTone);
            float referenceLuma = dot(reference, float3(0.2126, 0.7152, 0.0722));
            float ceiling = max(0.155, referenceLuma);
            float floor = min(0.235, referenceLuma);
            float darken = clamp((luma - ceiling) / max(luma - referenceLuma, 0.001), 0.0, 1.0);
            float lighten = clamp((floor - luma) / max(referenceLuma - luma, 0.001), 0.0, 1.0);
            float3 guarded = mix(linear, reference, mix(lighten, darken, darkStatus) * coverage);
            return half4(fromLinearSrgb(guarded) * sampled.a, sampled.a);
        }
    """
    }

    fun create(start: Float, end: Float, darkStatus: Boolean, tone: Color): RenderEffect {
        shader.apply {
            setFloatUniform("bandStart", start)
            setFloatUniform("bandEnd", end.coerceAtLeast(start + 1f))
            setFloatUniform("darkStatus", if (darkStatus) 1f else 0f)
            setFloatUniform("contrastTone", tone.red, tone.green, tone.blue)
        }
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}