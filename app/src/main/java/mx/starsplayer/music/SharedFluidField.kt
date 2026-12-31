package mx.starsplayer.music

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.roundToInt

// A shader-style inverse mapping: squared radial falloff keeps the first
// derivative continuous at each twist's perimeter. The two broad, oppositely
// rotating regions bend the artwork without introducing hard seams.
internal fun fluidTwistAngle(distance: Float, radius: Float, angle: Float): Float {
    val influence = (1f - distance / radius).coerceIn(0f, 1f)
    return angle * influence * influence
}

internal fun sharedFluidMaterialColor(color: Int, base: Int, lyricAmount: Float): Int {
    val r = (color ushr 16 and 255).toFloat()
    val g = (color ushr 8 and 255).toFloat()
    val b = (color and 255).toFloat()
    val l = .2126f*r + .7152f*g + .0722f*b
    // Compress brightness without collapsing the artwork's independent hues.
    // In particular white is a moving gray region, not a brown/red tint.
    val light = 34f + .49f*l
    val amount = .46f + .49f*lyricAmount.coerceIn(0f,1f)
    val baseLight = .2126f*(base ushr 16 and 255) + .7152f*(base ushr 8 and 255) + .0722f*(base and 255)
    val baseTone = baseLight.coerceAtMost(138f)
    val baseChroma = if (baseLight > 138f) .86f else 1f
    fun channel(c: Float, shift: Int): Int {
        val local = (light + .53f*(c-l)).coerceIn(22f, 190f)
        val ground = baseTone + ((base ushr shift and 255) - baseLight)*baseChroma
        return (ground + (local-ground)*amount).roundToInt().coerceIn(0,255)
    }
    return lyricifyRgb(channel(r,16), channel(g,8), channel(b,0))
}

/** Resolve at most three meaningful color families, rather than exposing
 * every small piece of artwork. Region support and color distance are both
 * evaluated in the rendered material's color space.
 */
internal fun sharedFluidPalette(source: IntArray, base: Int): IntArray {
    fun distance(a: Int, b: Int): Int {
        val dr = (a ushr 16 and 255)-(b ushr 16 and 255)
        val dg = (a ushr 8 and 255)-(b ushr 8 and 255)
        val db = (a and 255)-(b and 255)
        return dr*dr+dg*dg+db*db
    }
    val counts = IntArray(512)
    val red = IntArray(512)
    val green = IntArray(512)
    val blue = IntArray(512)
    for (c in source) {
        val r = c ushr 16 and 255
        val g = c ushr 8 and 255
        val b = c and 255
        val bin = (r ushr 5)*64+(g ushr 5)*8+(b ushr 5)
        counts[bin]++
        red[bin] += r; green[bin] += g; blue[bin] += b
    }
    val colors = IntArray(512) { i ->
        if (counts[i] == 0) base else lyricifyRgb(red[i]/counts[i], green[i]/counts[i], blue[i]/counts[i])
    }
    val mapped = IntArray(512) { sharedFluidMaterialColor(colors[it], base, 1f) }
    val palette = mutableListOf(base)
    val rendered = mutableListOf(sharedFluidMaterialColor(base,base,1f))
    repeat(2) {
        var best = -1
        var bestScore = 0.0
        for (i in colors.indices) {
            if (counts[i] == 0) continue
            val separation = rendered.minOf { distance(it, mapped[i]) }
            if (separation < 32*32) continue
            var support = 0
            for (j in colors.indices) {
                if (counts[j] > 0 && distance(mapped[i],mapped[j]) <= 28*28) support += counts[j]
            }
            if (support < source.size*.07f) continue
            val score = support * sqrt(separation.toDouble()).coerceAtMost(115.0)
            if (score > bestScore) { bestScore=score; best=i }
        }
        if (best >= 0) {
            // Consolidate near shades into one coherent region.
            var r=0; var g=0; var b=0; var n=0
            for (j in colors.indices) if (counts[j]>0 && distance(mapped[best],mapped[j]) <= 24*24) {
                r+=red[j]; g+=green[j]; b+=blue[j]; n+=counts[j]
            }
            val c=lyricifyRgb(r/n,g/n,b/n)
            palette.add(c)
            rendered.add(sharedFluidMaterialColor(c,base,1f))
        }
    }
    // Monochrome covers still have light and dark areas, but no invented hue.
    if (palette.size==1) {
        fun shade(f: Float) = lyricifyRgb(
            ((base ushr 16 and 255)*f).roundToInt(),
            ((base ushr 8 and 255)*f).roundToInt(),
            ((base and 255)*f).roundToInt())
        palette.add(shade(.55f))
    }
    return palette.toIntArray()
}

/** Smooth large regions with one spatially coherent field. No independent
 * rotating crop edges: each color owns a single broad moving area.
 */
internal fun sharedFluidRegionWeight(dx: Float, dy: Float, primary: Boolean): Float {
    val d = .11f + dx*dx + dy*dy
    return (if (primary) 1.50f else 1f)/(d*d*d)
}
// Use the full existing, bounded accent travel to move the visible color regions.
internal fun sharedFluidPulseTravel(imageScale: Float): Float =
    ((imageScale - 1f) * .45f).coerceIn(0f, .081f)

private const val Columns = 24
private const val Rows = 32
private const val LoopSeconds = 120f
internal const val SharedFluidLoopSeconds = LoopSeconds

internal data class SharedFluidCover(val texture: Bitmap, val base: Int, val rawTexture: Bitmap? = null)

/** One low-resolution moving material; no full-screen bitmap readbacks.
 * Geometry is a regular display lattice with inverse-warped UV coordinates.
 * Android's Canvas interpolates the UVs on the GPU, including on API 31-32.
 */
internal class SharedFluidRenderer {
    private var vertical = true
    private var first: Material? = null
    private var second: Material? = null
    private val vertices = FloatArray((Columns+1)*(Rows+1)*2)
    private val uv = FloatArray(vertices.size)
    private val triangles = ShortArray(Columns*Rows*6)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private var shade: LinearGradient? = null
    private var lastW = -1f
    private var lastH = -1f
    private var lastPhase = Float.NaN
    private var lastPulse = Float.NaN
    private var phase = 0f
    private var pulse = 1f
    private var amount = 0f

    init {
        var n = 0
        for(y in 0 until Rows) for(x in 0 until Columns) {
            val a = y*(Columns+1)+x
            val b = a+1
            val c = a+Columns+1
            val d = c+1
            triangles[n++] = a.toShort(); triangles[n++] = b.toShort(); triangles[n++] = c.toShort()
            triangles[n++] = b.toShort(); triangles[n++] = d.toShort(); triangles[n++] = c.toShort()
        }
    }

    fun update(width: Float, height: Float, seconds: Float, imageScale: Float, lyricAmount: Float) {
        val portrait = width <= height
        if (portrait != vertical) {
            vertical = portrait
            first = null; second = null
        }
        phase = seconds
        pulse = imageScale
        amount = lyricAmount
        if (width == lastW && height == lastH && seconds == lastPhase && imageScale == lastPulse) return
        if (width != lastW || height != lastH) {
            shade = LinearGradient(0f,0f,0f,height, intArrayOf(0x00000000,0x00000000,0x46000000),
                floatArrayOf(0f,.35f,1f), Shader.TileMode.CLAMP)
            bounds.set(0f,0f,width,height)
        }
        lastW=width; lastH=height; lastPhase=seconds; lastPulse=imageScale
        val tw = if (portrait) 40f else 72f
        val th = if (portrait) 72f else 40f
        val t = seconds * (2f*PI.toFloat()/LoopSeconds)
        val upper = -1.75f + .18f*sin(t*2f)
        val lower = 1.50f + .16f*cos(t*2f)
        // Fixed broad twist locations with small continuous breathing. Color
        // moves independently through them rather than moving the whole mesh.
        for (y in 0..Rows) for (x in 0..Columns) {
            val i = (y*(Columns+1)+x)*2
            val nx = x.toFloat()/Columns
            val ny = y.toFloat()/Rows
            vertices[i]=nx*width; vertices[i+1]=ny*height
            var u=nx
            var v=ny
            for(k in 0..1) {
                val cx=if(k==0) .35f else .67f
                val cy=if(k==0) .29f else .68f
                val dx=u-cx
                val dy=v-cy
                val a=fluidTwistAngle(sqrt(dx*dx+dy*dy), if(k==0) .61f else .57f, if(k==0) upper else lower)
                val s=sin(a); val c=cos(a)
                u=cx+c*dx-s*dy; v=cy+s*dx+c*dy
            }
            // The mesh and its smooth twist stay intact. Move the actual color
            // material instead of zooming an almost featureless texture.
            uv[i]=u.coerceIn(0f,1f)*(tw-1f)+.5f
            uv[i+1]=v.coerceIn(0f,1f)*(th-1f)+.5f
        }
    }

    private fun material(cover: SharedFluidCover): Material {
        first?.let { if (it.cover === cover) return it }
        second?.let { if (it.cover === cover) return it }
        val slot=second ?: Material(vertical)
        second=first; first=slot
        return slot
    }

    fun draw(canvas: Canvas, cover: SharedFluidCover?, alpha: Float) {
        if(cover == null || alpha <= .001f) return
        val field=material(cover)
        field.update(cover,phase,pulse,amount)
        paint.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
        paint.shader=field.shader
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, vertices.size, vertices,0,uv,0,
            null,0,triangles,0,triangles.size,paint)
        paint.shader=null
        paint.alpha=255
    }

    fun drawShade(canvas: Canvas) {
        paint.shader=shade
        canvas.drawRect(bounds,paint)
        paint.shader=null
    }

    private class Material(portrait: Boolean) {
        private val w=if(portrait) 40 else 72
        private val h=if(portrait) 72 else 40
        private val result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val shader=BitmapShader(result,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        private val pixels=IntArray(w*h)
        private var palette=IntArray(0)
        private val tones=IntArray(3)
        private val cx=FloatArray(3)
        private val cy=FloatArray(3)
        private var lastTime=Float.NaN
        private var lastPulse=Float.NaN
        private var lastAmount=Float.NaN
        var cover: SharedFluidCover?=null
            private set

        fun update(next: SharedFluidCover, seconds: Float, imageScale: Float, amount: Float) {
            if (cover===next && lastTime==seconds && lastPulse==imageScale && lastAmount==amount) return
            if (cover !== next) {
                val texture = next.texture
                val source=IntArray(texture.width*texture.height)
                texture.getPixels(source,0,texture.width,0,0,texture.width,texture.height)
                palette=sharedFluidPalette(source,next.base)
            }
            cover=next; lastTime=seconds; lastPulse=imageScale; lastAmount=amount
            val t=seconds*2f*PI.toFloat()/LoopSeconds
            val n=palette.size
            val travel=sharedFluidPulseTravel(imageScale)
            val direction=t*3f+.34f
            val shiftX=.80f*travel*cos(direction)
            val shiftY=.80f*travel*sin(direction)
            // Slowly orbit the same broad areas through all screen positions.
            // A full orbit has no top/bottom lock or discontinuous wrap.
            for (k in 0 until n) {
                val phase=t*3f + 2f*PI.toFloat()*k/n + .34f
                val spread=(if(k==0) .49f else .45f)+.20f*travel
                cx[k]=.5f+spread*cos(phase)+.045f*sin(t*2f+k)+shiftX
                cy[k]=.5f+spread*sin(phase)+.035f*cos(t*2f+k)+shiftY
                tones[k]=sharedFluidMaterialColor(palette[k],next.base,amount)
            }
            for (y in 0 until h) for (x in 0 until w) {
                val u=x.toFloat()/(w-1)
                val v=y.toFloat()/(h-1)
                var r=0f; var g=0f; var b=0f; var sum=0f
                for (k in 0 until n) {
                    val weight=sharedFluidRegionWeight(u-cx[k],v-cy[k],k==0)
                    val c=tones[k]
                    r+=(c ushr 16 and 255)*weight
                    g+=(c ushr 8 and 255)*weight
                    b+=(c and 255)*weight
                    sum+=weight
                }
                pixels[y*w+x]=lyricifyRgb((r/sum).roundToInt(),(g/sum).roundToInt(),(b/sum).roundToInt())
            }
            result.setPixels(pixels,0,w,0,0,w,h)
        }
    }
}
