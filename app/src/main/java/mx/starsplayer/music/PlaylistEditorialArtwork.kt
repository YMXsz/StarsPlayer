package mx.starsplayer.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlin.math.*

/** Designed artwork uses one immutable, reusable raster per category instead of
 * loading a collage, or recording complex paths during every animation frame. */
private val editorialMotifs = object : LruCache<Pair<PlaylistCoverTemplate, Boolean>, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: Pair<PlaylistCoverTemplate, Boolean>, value: Bitmap) = value.allocationByteCount
}
private val curatedMotifs = object : LruCache<HomeMixStyle, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: HomeMixStyle, value: Bitmap) = value.allocationByteCount
}

private fun mix(a: Int, b: Int, f: Float) = ColorUtils.blendARGB(a, b, f)
private fun tint(c: Int, alpha: Int) = (c and 0x00ffffff) or (alpha shl 24)
private val ivory = 0xfffaf1de.toInt()

private class CoverPainter(val canvas: Canvas, val palette: PlaylistPagePalette) {
    val light = mix(palette.right.toArgb(), ivory, .62f)
    val bright = mix(palette.right.toArgb(), ivory, .25f)
    val mid = palette.right.toArgb()
    val shadow = palette.bottom.toArgb()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    fun fill(path: Path, a: Int, b: Int, x: Float = 6f, y: Float = 12f, xx: Float = 85f, yy: Float = 92f) {
        paint.style = Paint.Style.FILL; paint.alpha = 255
        paint.shader = LinearGradient(x, y, xx, yy, a, b, Shader.TileMode.CLAMP)
        canvas.drawPath(path, paint); paint.shader = null
    }
    fun path(a: Int, b: Int, block: Path.() -> Unit) = fill(Path().apply(block), a, b)
    fun disc(x: Float, y: Float, r: Float, a: Int, b: Int) {
        paint.style = Paint.Style.FILL; paint.alpha = 255
        paint.shader = RadialGradient(x-r*.3f,y-r*.4f,r*1.5f,a,b,Shader.TileMode.CLAMP)
        canvas.drawCircle(x,y,r,paint); paint.shader = null
    }
    fun solid(x: Float, y: Float, r: Float, color: Int) {
        paint.style = Paint.Style.FILL; paint.color = color
        canvas.drawCircle(x,y,r,paint)
    }
    fun ring(x: Float, y: Float, r: Float, color: Int, width: Float = .7f) {
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth=width
        canvas.drawCircle(x,y,r,paint)
    }
    fun line(x: Float,y: Float,xx: Float,yy: Float,color: Int,width: Float=1f) {
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth=width
        canvas.drawLine(x,y,xx,yy,paint)
    }
    fun rounded(l:Float,t:Float,r:Float,b:Float,rad:Float,a:Int,color:Int=a) {
        paint.style=Paint.Style.FILL; paint.alpha=255
        paint.shader=LinearGradient(l,t,r,b,a,color,Shader.TileMode.CLAMP)
        canvas.drawRoundRect(l,t,r,b,rad,rad,paint); paint.shader=null
    }
    fun curve(path: Path, a: Int, b: Int, width: Float) {
        paint.style=Paint.Style.STROKE; paint.strokeWidth=width; paint.alpha=255
        paint.shader = LinearGradient(5f,15f,95f,75f,a,b,Shader.TileMode.CLAMP)
        canvas.drawPath(path,paint); paint.shader=null
    }
    fun ribbons() {
        val wave=Path().apply { moveTo(-25f, 69f); cubicTo(12f,5f,41f,9f,68f,29f); cubicTo(101f,54f,73f,69f,121f,30f) }
        curve(wave,tint(shadow,160),tint(shadow,0),32f)
        curve(wave,mid,shadow,25f)
        curve(wave,light,mid,19f)
        curve(wave,tint(ivory,190),bright,6f)
        val second=Path().apply { moveTo(-25f,96f); cubicTo(13f,47f,34f,80f,65f,59f); cubicTo(91f,49f,103f,39f,120f,44f) }
        curve(second,shadow,mid,18f); curve(second,bright,light,13f)
    }
    fun record(x: Float,y: Float,r: Float) {
        disc(x+1.6f,y+3f,r,tint(shadow,160),tint(shadow,0))
        disc(x,y,r,mix(mid,shadow,.56f),shadow)
        for (i in 0..15) ring(x,y,r*(.43f+i*.036f),tint(light,if(i%5==0) 82 else 29),.36f)
        val sheen=Path().apply { moveTo(x,y); arcTo(RectF(x-r,y-r,x+r,y+r),205f,37f,false); close() }
        fill(sheen,tint(light,105),tint(bright,8),x-r,y-r,x+r,y+r)
        val sheen2=Path().apply { moveTo(x,y); arcTo(RectF(x-r,y-r,x+r,y+r),25f,37f,false); close() }
        fill(sheen2,tint(light,12),tint(light,70),x-r,y-r,x+r,y+r)
        disc(x,y,r*.32f,light,mid)
        ring(x,y,r*.25f,tint(ivory,90),.5f); solid(x,y,r*.055f,shadow)
    }
    fun mountains(cinematic: Boolean = false) {
        disc(73f,34f,23f,tint(light,235),tint(bright,55))
        path(tint(mid,230),tint(shadow,15)) { moveTo(-8f,62f); lineTo(10f,35f); lineTo(28f,49f); lineTo(45f,26f); lineTo(64f,53f); lineTo(82f,32f); lineTo(110f,69f); lineTo(110f,99f); lineTo(-8f,99f); close() }
        path(bright,tint(shadow,115)) { moveTo(-8f,76f); lineTo(22f,52f); lineTo(38f,69f); lineTo(56f,43f); lineTo(72f,66f); lineTo(92f,50f); lineTo(110f,68f); lineTo(110f,105f); lineTo(-8f,105f); close() }
        path(mid,shadow) { moveTo(-8f,86f); cubicTo(14f,57f,30f,89f,52f,75f); cubicTo(83f,53f,97f,84f,115f,70f); lineTo(115f,107f); lineTo(-10f,107f); close() }
        if(cinematic) {
            for (i in 0..8) { rounded(5f+i*11f,7f,11f+i*11f,10.5f,1f,tint(light,160)); rounded(5f+i*11f,89f,11f+i*11f,92.5f,1f,tint(light,120)) }
            line(0f,13f,100f,13f,tint(shadow,180),1.6f)
        } else {
            val trail=Path().apply { moveTo(53f,100f); cubicTo(93f,84f,38f,76f,62f,62f) }
            curve(trail,tint(light,100),light,1.6f)
            for(i in 0..8) solid((i*21%87+5).toFloat(),(i*13%34+5).toFloat(),if(i%3==0).65f else .28f,tint(ivory,175))
        }
    }
    fun waves() {
        for(i in 0..5) {
            val y=19f+i*13f
            val wave=Path().apply { moveTo(-10f,y); cubicTo(19f,y-28f,43f,y+29f,72f,y-7f); cubicTo(93f,y-28f,108f,y+2f,116f,y+6f) }
            curve(wave,mix(light,mid,i/6f),mix(mid,shadow,i/6f),11f)
            curve(wave,tint(ivory,95),tint(light,0),.7f)
        }
    }
}


/** Transparent editorial plate, drawn at 100 design units high. Large shapes
 * extend off the page like record-sleeve artwork, rather than isolated icons.
 * The same plate is composed over the palette on a tile, banner or detail. */
private class EditorialPoster(private val canvas: Canvas, palette: PlaylistPagePalette) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val ink = palette.bottom.toArgb()
    val base = palette.left.toArgb()
    val tone = palette.right.toArgb()
    val vivid = mix(tone, ivory, .15f)
    val paper = mix(tone, ivory, .76f)
    val soft = mix(tone, ivory, .42f)
    val dim = mix(base, ink, .34f)
    fun plate(color: Int, block: Path.() -> Unit) {
        p.color = color; p.style = Paint.Style.FILL
        canvas.drawPath(Path().apply(block), p)
    }
    fun stroke(color: Int, width: Float, block: Path.() -> Unit) {
        p.color = color; p.style = Paint.Style.STROKE; p.strokeWidth = width
        canvas.drawPath(Path().apply(block), p)
    }
    fun circle(x: Float, y: Float, r: Float, color: Int) {
        p.color = color; p.style = Paint.Style.FILL
        canvas.drawCircle(x, y, r, p)
    }
    fun ring(x: Float, y: Float, r: Float, color: Int, width: Float) {
        p.color = color; p.style = Paint.Style.STROKE; p.strokeWidth = width
        canvas.drawCircle(x, y, r, p)
    }
    fun box(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 0f) {
        p.color = color; p.style = Paint.Style.FILL
        canvas.drawRoundRect(l,t,r,b,radius,radius,p)
    }
    fun polygon(color: Int, vararg points: Float) = plate(color) {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        close()
    }
    /** Oversized, offset sound grooves. No tiny instrument illustrations. */
    fun grooves(x: Float, y: Float, r: Float, color: Int) {
        circle(x,y,r,tint(dim,225))
        for (i in 0..7) ring(x,y,r-i*r*.092f,color,if (i%3==0) 1.25f else .6f)
        circle(x,y,r*.265f,soft)
        circle(x,y,r*.058f,ink)
    }
    fun overprint(canvasLeft: Float = -24f, canvasRight: Float = 124f) {
        // Print texture is one static pass, not a per-frame filter. Only tiny
        // low-contrast marks, well above the readable description area.
        val random = java.util.Random(4721L)
        for (i in 0 until 1100) {
            val x = canvasLeft + random.nextFloat() * (canvasRight-canvasLeft)
            val y = random.nextFloat() * 87f
            circle(x,y,.09f + random.nextFloat()*.12f,
                if (i%3==0) tint(paper,34) else tint(ink,31))
        }
    }
    fun stems(color: Int) {
        stroke(color,1.35f) { moveTo(17f,99f); cubicTo(60f,62f,24f,35f,77f,6f) }
        for (j in 0..5) {
            val y = 15f+j*13f
            val x = 64f-j*6f
            plate(if (j%2==0) soft else vivid) {
                moveTo(x,y+13f)
                cubicTo(x-22f,y+11f,x-27f,y-7f,x-20f,y-10f)
                cubicTo(x-3f,y-7f,x+1f,y+3f,x,y+13f); close()
            }
            plate(if(j%2==0) vivid else paper) {
                moveTo(x,y+13f)
                cubicTo(x+3f,y-5f,x+20f,y-8f,x+24f,y-3f)
                cubicTo(x+25f,y+7f,x+12f,y+13f,x,y+13f); close()
            }
        }
    }
    fun ribbons() {
        for (j in 0..4) {
            val y = 21f+j*14f
            stroke(if(j%2==0) soft else vivid,9f) {
                moveTo(-45f,y+12f); cubicTo(-8f,y+31f,10f,y-34f,47f,y-12f)
                cubicTo(88f,y+16f,91f,y+33f,145f,y-22f)
            }
        }
    }
    fun keyboard() {
        canvas.save(); canvas.rotate(-24f,50f,50f)
        for(i in -1..7) {
            val x = i*15f+1f
            box(x,-20f,x+13.8f,89f,if(i%2==0) paper else soft,1.2f)
        }
        for(i in listOf(-1,0,2,3,4,6,7)) {
            val x = i*15f+10.3f
            box(x,-20f,x+9f,47f,ink,1.15f)
        }
        canvas.restore()
    }
    fun spectrum() {
        for(i in 0..12) {
            val x = -5f+i*9f
            val h = listOf(18f,26f,39f,61f,74f,45f,28f,56f,73f,48f,30f,20f,13f)[i]
            box(x,46f-h/2,x+5.8f,46f+h/2,if(i%3==1) paper else vivid,2.9f)
        }
    }
    fun paint(template: PlaylistCoverTemplate) {
        when(template) {
            PlaylistCoverTemplate.Game -> {
                // Luminous portal in a stylized fantasy-game landscape.
                ring(50f,36f,31f,tint(soft,180),.65f)
                ring(50f,36f,27f,soft,1.3f)
                polygon(dim,-30f,73f,0f,41f,21f,62f,39f,29f,60f,62f,78f,23f,132f,71f,132f,100f,-30f,100f)
                polygon(tone,-30f,65f,0f,47f,30f,74f,51f,54f,77f,73f,101f,43f,140f,69f,140f,100f,-30f,100f)
                polygon(ink,-30f,94f,24f,71f,43f,79f,55f,65f,80f,86f,141f,66f,142f,100f,-30f,100f)
                polygon(tint(soft,165),42f,100f,49f,79f,55f,75f,54f,86f,64f,100f)
                polygon(paper,50f,20f,58f,35f,50f,52f,42f,35f)
                polygon(vivid,50f,20f,50f,35f,58f,35f)
            }
            PlaylistCoverTemplate.Cinema -> {
                // The language of a cinema projector: framing and one beam.
                polygon(dim,-30f,0f,96f,0f,22f,88f,-30f,88f)
                polygon(vivid,128f,-6f,128f,55f,8f,71f,8f,50f)
                polygon(soft,128f,10f,128f,43f,8f,67f,8f,54f)
                polygon(tint(paper,190),128f,16f,128f,35f,8f,61f)
                box(-25f,49f,12f,72f,ink,2f)
                box(3f,52f,15f,69f,tone,1f)
                stroke(tint(paper,125),.9f) { moveTo(-14f,42f); lineTo(29f,5f); lineTo(85f,5f) }
            }
            PlaylistCoverTemplate.Anime -> {
                // Graphic Japanese sky, crescent moon and drifting petals.
                circle(70f,29f,22f,paper)
                circle(78f,22f,20f,tone)
                plate(tint(ink,185)) { moveTo(-30f,86f); cubicTo(3f,49f,19f,57f,42f,79f)
                    cubicTo(72f,104f,92f,45f,140f,70f); lineTo(140f,100f); lineTo(-30f,100f); close() }
                for (j in 0..7) {
                    val x = -3f+j*15f
                    val y = 12f+(j*19%50)
                    plate(if(j%3==0) paper else soft) {
                        moveTo(x,y); cubicTo(x-7f,y-11f,x+8f,y-12f,x+8f,y-5f)
                        cubicTo(x+7f,y-1f,x+3f,y+1f,x,y); close()
                    }
                }
                stroke(tint(paper,130),.8f) { moveTo(-20f,52f); cubicTo(4f,44f,27f,46f,42f,54f) }
            }
            PlaylistCoverTemplate.Chinese -> {
                // Ink-wash style silhouette with off-centre cinnabar sun and
                // quiet, asymmetric landscape, not a generic music icon.
                circle(70f,28f,18f,0xfff4be82.toInt())
                plate(tint(soft,145)) { moveTo(-28f,65f); lineTo(4f,29f); lineTo(10f,41f); lineTo(22f,17f); lineTo(35f,58f)
                    lineTo(51f,41f); lineTo(65f,62f); lineTo(92f,31f); lineTo(125f,62f); lineTo(140f,91f); lineTo(-28f,91f); close() }
                plate(tone) { moveTo(-32f,81f); cubicTo(-5f,83f,9f,27f,31f,39f)
                    cubicTo(47f,50f,47f,74f,60f,66f); cubicTo(76f,41f,96f,53f,140f,82f)
                    lineTo(140f,100f); lineTo(-32f,100f); close() }
                plate(ink) { moveTo(-30f,84f); cubicTo(0f,64f,23f,90f,47f,84f)
                    cubicTo(83f,73f,88f,98f,142f,76f); lineTo(142f,100f); lineTo(-30f,100f); close() }
                stroke(tint(paper,160),.65f) { moveTo(35f,91f); cubicTo(62f,87f,54f,79f,100f,83f) }
            }
            PlaylistCoverTemplate.Mandopop -> {
                // Bright overlapping soundprint, a generous retro pop sleeve.
                circle(64f,39f,43f,vivid)
                circle(35f,72f,41f,ink)
                for(i in 0..6) ring(35f,72f,36f-i*4.4f,if(i%2==0) soft else tint(vivid,170),1.5f)
                circle(35f,72f,10f,paper)
                circle(35f,72f,2.4f,ink)
                plate(tint(paper,165)) { moveTo(55f,-5f); cubicTo(33f,18f,49f,26f,90f,32f)
                    lineTo(120f,23f); lineTo(120f,-5f); close() }
            }
            PlaylistCoverTemplate.Electronic -> {
                canvas.save(); canvas.rotate(-29f,50f,50f)
                for (i in -3..12) {
                    val x = i*12f
                    val h = 25f + 65f * abs(sin(i*.7f))
                    box(x,47f-h/2,x+6f,47f+h/2,if(i%3==0) paper else vivid,3f)
                }
                canvas.restore()
                stroke(tint(soft,120),.55f) { moveTo(-30f,84f); lineTo(125f,8f) }
            }
            PlaylistCoverTemplate.Rock -> {
                polygon(vivid,-30f,15f,37f,-8f,127f,88f,58f,110f)
                polygon(ink,-30f,8f,-4f,-6f,53f,44f,35f,49f,93f,109f,49f,109f,-6f,61f,13f,51f)
                polygon(paper,57f,-5f,83f,-5f,53f,36f,70f,36f,34f,84f,41f,46f,21f,46f)
                polygon(tint(ink,180),91f,-5f,145f,-5f,145f,70f)
            }
            PlaylistCoverTemplate.Jazz -> {
                // Mid-century jazz LP: brass, rhythm, asymmetrical forms.
                circle(21f,65f,35f,dim)
                circle(21f,65f,23f,tone)
                plate(soft) { moveTo(66f,1f); cubicTo(47f,21f,89f,38f,69f,59f)
                    cubicTo(47f,82f,11f,56f,23f,33f); lineTo(34f,40f)
                    cubicTo(28f,53f,51f,61f,59f,46f); cubicTo(68f,31f,37f,19f,53f,1f); close() }
                plate(paper) { moveTo(63f,55f); cubicTo(78f,58f,94f,45f,102f,27f)
                    lineTo(117f,47f); cubicTo(100f,66f,78f,75f,56f,71f); close() }
                circle(21f,65f,4.5f,paper)
            }
            PlaylistCoverTemplate.Classical -> {
                // A sweeping string section evokes a concert poster.
                for (i in 0..7) stroke(if(i%3==0) paper else soft,if(i%3==0) 1.8f else .9f) {
                    moveTo(-28f,7f+i*4.5f); cubicTo(39f,10f+i*5f,1f,89f+i*2f,130f,57f+i*4.5f)
                }
                plate(vivid) { moveTo(72f,-8f); cubicTo(93f,7f,98f,20f,87f,30f)
                    cubicTo(71f,48f,34f,32f,41f,55f); cubicTo(48f,80f,87f,77f,106f,104f)
                    lineTo(127f,104f); cubicTo(95f,70f,75f,66f,71f,55f)
                    cubicTo(66f,44f,102f,55f,113f,30f); cubicTo(118f,9f,104f,-7f,103f,-8f); close() }
            }
            PlaylistCoverTemplate.Folk -> stems(paper)
            PlaylistCoverTemplate.HipHop -> {
                // Block print and cropped grooves, reminiscent of sleeve art.
                polygon(vivid,-30f,64f,105f,-8f,140f,-8f,140f,15f,13f,89f,-30f,89f)
                grooves(67f,45f,39f,tint(soft,215))
                polygon(paper,-24f,84f,139f,69f,139f,74f,-24f,90f)
                polygon(ink,-30f,103f,130f,77f,140f,103f)
            }
            PlaylistCoverTemplate.Love -> {
                // Two large interlocking curves; a heart in the negative space.
                plate(vivid) { moveTo(48f,88f); cubicTo(0f,60f,-14f,22f,19f,12f)
                    cubicTo(34f,7f,46f,19f,50f,32f); cubicTo(60f,8f,89f,5f,98f,28f)
                    cubicTo(110f,56f,76f,77f,48f,88f); close() }
                plate(soft) { moveTo(48f,88f); cubicTo(30f,59f,28f,31f,50f,32f)
                    cubicTo(60f,8f,89f,5f,98f,28f); cubicTo(110f,56f,76f,77f,48f,88f); close() }
                stroke(tint(paper,150),1.5f) { moveTo(-20f,65f); cubicTo(10f,89f,35f,101f,53f,87f) }
            }
            PlaylistCoverTemplate.Autumn -> {
                // Oversized editorial maple leaf, crisp cut paper.
                polygon(vivid,49f,8f,58f,29f,74f,20f,73f,42f,96f,37f,89f,58f,107f,72f,67f,81f,55f,91f,43f,80f,4f,70f,21f,57f,14f,35f,37f,42f,34f,21f,45f,31f)
                polygon(soft,49f,8f,58f,29f,74f,20f,73f,42f,96f,37f,89f,58f,107f,72f,67f,81f,55f,91f)
                stroke(ink,1.15f) { moveTo(49f,20f); lineTo(54f,82f); lineTo(50f,100f) }
                stroke(tint(ink,120),.8f) { moveTo(54f,70f); lineTo(24f,47f); moveTo(54f,69f); lineTo(85f,48f) }
            }
            PlaylistCoverTemplate.Winter -> {
                circle(74f,20f,10f,paper)
                polygon(soft,-30f,86f,18f,29f,28f,46f,56f,12f,101f,63f,140f,34f,140f,100f,-30f,100f)
                polygon(tone,-30f,97f,18f,29f,10f,51f,30f,52f,56f,12f,44f,43f,63f,34f,102f,81f,140f,65f,140f,100f,-30f,100f)
                polygon(ink,-32f,98f,25f,80f,51f,89f,80f,74f,141f,96f,141f,100f,-32f,100f)
                for(i in 0..23) circle((i*29%145-23).toFloat(),(i*17%66).toFloat(),if(i%4==0) .6f else .25f,tint(paper,200))
            }
            PlaylistCoverTemplate.Instrumental -> {
                // A series of calm, tactile sound contours.
                plate(tint(tone,190)) { moveTo(-32f,22f); cubicTo(14f,-7f,46f,70f,79f,28f)
                    cubicTo(102f,3f,118f,6f,142f,12f); lineTo(142f,92f); cubicTo(103f,71f,83f,107f,53f,82f)
                    cubicTo(15f,52f,-7f,62f,-32f,72f); close() }
                for(i in 0..9) stroke(if(i%3==0) paper else tint(soft,155),.65f+i*.07f) {
                    val y=12f+i*8f
                    moveTo(-32f,y); cubicTo(13f,y-20f,34f,y+29f,70f,y+8f)
                    cubicTo(99f,y-11f,118f,y-8f,141f,y)
                }
            }
            PlaylistCoverTemplate.Vinyl -> grooves(60f,44f,53f,soft)
            PlaylistCoverTemplate.Tape -> {
                canvas.save(); canvas.rotate(-12f,50f,50f)
                box(-12f,14f,113f,82f,vivid,5f)
                box(-5f,33f,106f,61f,ink,3f)
                circle(26f,47f,12f,soft); circle(74f,47f,12f,soft)
                circle(26f,47f,5f,ink); circle(74f,47f,5f,ink)
                polygon(paper,25f,82f,75f,82f,66f,68f,34f,68f)
                canvas.restore()
            }
            PlaylistCoverTemplate.Keys -> keyboard()
            PlaylistCoverTemplate.Headphones -> {
                stroke(soft,10f) { moveTo(15f,65f); lineTo(15f,45f); cubicTo(15f,-4f,85f,-4f,85f,45f); lineTo(85f,65f) }
                box(3f,43f,29f,86f,vivid,8f); box(71f,43f,97f,86f,vivid,8f)
                box(25f,51f,36f,77f,ink,5f); box(64f,51f,75f,77f,ink,5f)
            }
            PlaylistCoverTemplate.Spectrum -> spectrum()
            PlaylistCoverTemplate.Speaker -> {
                box(3f,-17f,63f,116f,vivid,8f)
                circle(34f,23f,17f,ink); circle(34f,23f,7f,soft)
                circle(34f,71f,25f,ink); ring(34f,71f,20f,tone,1.5f); circle(34f,71f,8f,soft)
                for(i in 0..2) stroke(soft,1.7f) { moveTo(67f+i*8f,34f-i*5f); cubicTo(83f+i*9f,45f,83f+i*9f,62f,67f+i*8f,75f+i*5f) }
            }
            PlaylistCoverTemplate.Wave -> ribbons()
            PlaylistCoverTemplate.Turntable -> {
                grooves(29f,57f,47f,soft)
                circle(89f,16f,8f,vivid)
                stroke(paper,4f) { moveTo(89f,16f); lineTo(80f,69f); lineTo(60f,81f) }
                box(55f,78f,65f,86f,soft,1f)
            }
            PlaylistCoverTemplate.Mixer -> {
                for(i in 0..4) {
                    val x=10f+i*20f
                    val y=20f+(i*19%55)
                    stroke(tint(soft,160),1.55f) { moveTo(x,-20f); lineTo(x,100f) }
                    box(x-7f,y-8f,x+7f,y+8f,if(i%2==0) paper else vivid,2.5f)
                    stroke(ink,.8f) { moveTo(x-4f,y); lineTo(x+4f,y) }
                }
            }
            PlaylistCoverTemplate.Disc -> {
                circle(52f,49f,46f,soft)
                for(i in 0..4) ring(52f,49f,42f-i*7f,if(i%2==0) tone else paper,1.1f)
                polygon(tint(vivid,165),52f,49f,17f,-12f,87f,-12f)
                polygon(tint(vivid,165),52f,49f,17f,110f,87f,110f)
                circle(52f,49f,12f,ink); circle(52f,49f,4f,paper)
            }
            PlaylistCoverTemplate.Generic -> {
                // Neutral, universal music graphics: abstract repeated
                // acoustical rings and a single continuous sweeping band.
                for(i in 0..6) ring(74f,47f,15f+i*9f,if(i%2==0) tint(soft,180) else vivid,2.2f)
                plate(paper) { moveTo(-38f,6f); cubicTo(8f,-3f,9f,70f,59f,82f)
                    cubicTo(89f,89f,112f,69f,145f,48f); lineTo(145f,65f)
                    cubicTo(105f,102f,62f,108f,31f,84f); cubicTo(3f,63f,-16f,19f,-38f,24f); close() }
            }
        }
        overprint()
    }
}

internal fun playlistEditorialMotif(template: PlaylistCoverTemplate, wide: Boolean = false): Bitmap {
    val key = template to wide
    editorialMotifs.get(key)?.let { return it }
    // Dedicated landscape composition: the same design is centred in a
    // wider reveal, without stretching a square or floating a small icon.
    val height = 384
    val width = if (wide) 576 else height
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image).apply { scale(3.84f, 3.84f); if (wide) translate(25f, 0f) }
    EditorialPoster(canvas, template.palette).paint(template)
    image.prepareToDraw()
    editorialMotifs.put(key, image)
    return image
}

/** Editorial, layered record-sleeve composition for the personal mixes. The
 * translucent full-bleed artwork can move independently of its stable type. */
internal fun homeCuratedEditorialMotif(style: HomeMixStyle): Bitmap {
    curatedMotifs.get(style)?.let { return it }
    val image=Bitmap.createBitmap(448,448,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(image).apply { scale(4.48f,4.48f) }
    with(CoverPainter(canvas, homeCuratedPalette(style))) {
        canvas.save(); canvas.rotate(-22f,50f,50f)
        ribbons()
        canvas.restore()
        record(76f,28f,43f)
        canvas.save(); canvas.rotate(17f,50f,50f)
        val band=Path().apply { moveTo(-11f,59f); cubicTo(18f,38f,47f,86f,112f,50f) }
        curve(band,tint(shadow,220),tint(mid,100),28f)
        curve(band,mid,style.accent.toArgb(),22f)
        curve(band,light,style.light.toArgb(),17f)
        curve(band,tint(ivory,165),tint(ivory,10),2f)
        canvas.restore()
        record(8f,88f,30f)
    }
    image.prepareToDraw(); curatedMotifs.put(style,image)
    return image
}