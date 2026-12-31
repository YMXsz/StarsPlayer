package mx.starsplayer.music

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

// The crossfade silhouettes are traced from the actual 943×2048 settings
// reference (IMG_0732.png, crop x84..138 / y855..910). Extracted the two
// antialiased strokes separately; only the area hidden by the bright stroke
// uses the reflected counterpart. Keep their original 38.77 × 29.93 aspect.
private const val CrossfadeWidth = 38.77f
private const val CrossfadeHeight = 29.93f
private val crossfadePrimary by lazy {
    PathParser().parsePathString("M4.799,29.731 L2.431,29.927 L1.431,29.511 L0.431,28.468 L0.000,27.731 L0.026,26.731 L0.431,26.142 L1.431,25.171 L4.431,24.743 L6.431,24.249 L10.431,21.981 L13.492,18.731 L15.829,15.731 L16.742,13.731 L18.431,11.606 L18.913,10.731 L19.431,10.378 L23.297,5.731 L24.431,4.659 L27.431,2.340 L29.431,1.235 L31.431,0.407 L33.431,0.123 L36.431,0.010 L37.431,0.213 L37.989,0.731 L38.722,1.731 L38.758,2.731 L38.167,3.731 L37.431,4.460 L36.431,4.927 L32.431,5.358 L30.431,6.295 L27.431,8.553 L23.115,13.731 L22.089,15.731 L19.976,18.731 L18.431,20.285 L15.723,23.731 L14.431,24.961 L10.431,27.877 L7.431,29.220 L4.799,29.731 Z").toPath()
}
private val crossfadeSecondary by lazy {
    PathParser().parsePathString("M36.752,29.731 L36.431,29.891 L34.431,29.827 L31.431,29.231 L28.431,27.920 L25.431,25.920 L23.431,24.102 L20.759,20.731 L17.820,17.731 L17.020,16.731 L16.063,14.731 L14.809,12.731 L11.431,8.709 L8.431,6.339 L6.431,5.382 L2.431,4.947 L1.431,4.514 L0.431,3.502 L-0.010,2.731 L0.033,1.731 L0.431,1.157 L1.431,0.200 L2.431,0.005 L6.431,0.261 L7.431,0.434 L9.431,1.282 L12.431,3.098 L15.451,5.731 L17.931,8.731 L18.431,9.618 L21.150,12.731 L21.889,13.731 L22.886,15.731 L23.840,16.731 L25.234,18.731 L28.431,22.047 L31.431,23.891 L32.431,24.280 L34.431,24.791 L37.431,25.216 L37.995,25.731 L38.739,26.731 L38.759,27.731 L38.165,28.731 L37.431,29.443 L36.752,29.731 Z").toPath()
}

/** Shared icon geometry for the queue and the song transition settings. */
@Composable
internal fun SongTransitionGlyph(
    style: SongTransitionStyle,
    modifier: Modifier,
    tint: Color,
    secondaryAlpha: Float = .45f,
) {
    Canvas(modifier) {
        val muted = tint.copy(alpha=tint.alpha*secondaryAlpha)
        if(style == SongTransitionStyle.Automatic) {
            val radius = size.height/2
            val outline = size.height*.144f
            drawCircle(muted,radius-outline/2,Offset(radius,center.y),style=Stroke(outline))
            val inner=radius*.4f
            drawCircle(tint,(radius+inner)/2,Offset(size.width-radius,center.y),style=Stroke(radius-inner))
        } else {
            val scale = minOf(size.width/CrossfadeWidth,size.height/CrossfadeHeight)
            withTransform({
                translate((size.width-CrossfadeWidth*scale)/2,(size.height-CrossfadeHeight*scale)/2)
                scale(scale,scale,Offset.Zero)
            }) {
                drawPath(crossfadeSecondary,muted)
                drawPath(crossfadePrimary,tint)
            }
        }
    }
}