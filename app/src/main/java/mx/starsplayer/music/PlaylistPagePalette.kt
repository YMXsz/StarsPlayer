package mx.starsplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The same cached palette supplies the playlist page, toolbar and system-bar contrast. */
internal data class PlaylistPagePalette(val left: Color, val right: Color, val bottom: Color)
private val fallbackPlaylistPalette = PlaylistPagePalette(Color(0xffc9bca4), Color(0xff99837a), Color(0xff40352f))
private data class PlaylistPaletteKey(val artwork: List<Long>, val cover: Uri?)
private val playlistPaletteCache = LruCache<PlaylistPaletteKey, PlaylistPagePalette>(48)
// The source card and chrome can request the same palette while navigating.
// Recheck the cache inside a bounded stripe so they share one extraction.
private val playlistPaletteWorkers = Array(16) { Mutex() }

internal fun playlistArtworkIds(ids: List<Long>): List<Long> = ids.take(4)

private fun playlistTone(argb: Int, light: Float, minimumSaturation: Float, maximumSaturation: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    hsl[1] = hsl[1].coerceIn(minimumSaturation, maximumSaturation)
    hsl[2] = light
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun resolvePlaylistPalette(context: Context, key: PlaylistPaletteKey): PlaylistPagePalette {
    // The first four song positions count, not four unique albums.
    val uris = if (key.cover != null) listOf(key.cover) else key.artwork.mapNotNull(::albumArtworkUri)
    val samples = uris.distinct().associateWith { uri ->
        (cachedAlbumArt(uri) ?: loadArtwork(context, uri, 144))?.let { bitmap -> albumPalette(sampleAlbumPixels(bitmap, 32), 32) }
    }
    val colors = uris.mapNotNull(samples::get)
    if (colors.isEmpty()) return fallbackPlaylistPalette
    // Four source positions feed the two broad color fields, while the oldest
    // song supplies the deep foundation. Later additions cannot change these.
    val first = colors.first()
    val latest = colors.last()
    val left = colors.getOrNull(2)?.let { ColorUtils.blendARGB(latest[0], it[0], .18f) } ?: latest[0]
    val right = colors.getOrNull(1)?.let { ColorUtils.blendARGB(first[1], it[1], .18f) } ?: first[1]
    val lower = first[4]
    val customBottom = key.cover?.let { uri ->
        (cachedAlbumArt(uri) ?: loadArtwork(context, uri, 144))?.let(::artistCoverSurface)
    }
    return PlaylistPagePalette(
        playlistTone(left, .70f, .12f, .72f),
        playlistTone(right, .58f, .20f, .82f),
        customBottom ?: playlistTone(lower, .13f, .26f, .90f),
    )
}

/** Share the same work and cache with visible playlist entry and idle prefetch. */
internal suspend fun preparePlaylistPagePalette(context: Context, albumIds: List<Long>, cover: Uri?): PlaylistPagePalette? {
    val key = PlaylistPaletteKey(playlistArtworkIds(albumIds), cover)
    if (key.artwork.isEmpty()) return null
    return playlistPaletteCache.get(key) ?: withContext(Dispatchers.IO) {
        val worker = playlistPaletteWorkers[(key.hashCode() and Int.MAX_VALUE) % playlistPaletteWorkers.size]
        worker.withLock {
            playlistPaletteCache.get(key) ?: resolvePlaylistPalette(context.applicationContext, key).also {
                if (key.cover == null) generatedPlaylistGradient(it).prepareToDraw()
                playlistPaletteCache.put(key, it)
            }
        }
    }
}

@Composable
internal fun rememberPlaylistPagePalette(
    context: Context, albumIds: List<Long>, cover: Uri?, allowFallback: Boolean = true,
): PlaylistPagePalette? {
    val key = remember(albumIds, cover) { PlaylistPaletteKey(playlistArtworkIds(albumIds), cover) }
    if (key.artwork.isEmpty()) return null
    val initial = remember(key) { playlistPaletteCache.get(key) }
    val palette = remember(key) { mutableStateOf(initial) }
    LaunchedEffect(key) {
        palette.value = preparePlaylistPagePalette(context, key.artwork, key.cover)
    }
    return palette.value ?: fallbackPlaylistPalette.takeIf { allowFallback }
}

// A single small generated artwork is shared with the same movable cover node
// used for real artwork. No gray placeholder can enter an occupied playlist.
private data class GeneratedPlaylistKey(val name: String, val palette: PlaylistPagePalette)
private val generatedPlaylistCache = object : LruCache<GeneratedPlaylistKey, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: GeneratedPlaylistKey, value: Bitmap): Int = value.allocationByteCount
}

private fun drawPlaylistGradient(canvas: Canvas, palette: PlaylistPagePalette, side: Int) {
    val s = side.toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, s,
        intArrayOf(palette.left.toArgb(), palette.left.toArgb(), palette.bottom.toArgb()),
        floatArrayOf(0f, .34f, 1f), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, s, s, paint)
    paint.shader = RadialGradient(s, 0f, s * 1.10f,
        intArrayOf(palette.right.toArgb(), palette.right.copy(alpha = .6f).toArgb(), android.graphics.Color.TRANSPARENT),
        floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, s, s, paint)
    paint.shader = LinearGradient(0f, 0f, 0f, s,
        intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, palette.bottom.toArgb()),
        floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, s, s, paint)
    // The clamped last texel is the exact lower-page color, not a partially
    // blended sample one half-pixel before the gradient end.
    paint.shader = null
    paint.color = palette.bottom.toArgb()
    canvas.drawRect(0f, s - 1f, s, s, paint)
}

private val playlistGradientCache = object : LruCache<PlaylistPagePalette, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: PlaylistPagePalette, value: Bitmap): Int = value.allocationByteCount
}

internal fun generatedPlaylistGradient(palette: PlaylistPagePalette): Bitmap {
    playlistGradientCache.get(palette)?.let { return it }
    val side = 512
    return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
        drawPlaylistGradient(Canvas(it), palette, side)
        playlistGradientCache.put(palette, it)
    }
}

/** Reusable designed covers; their palette and artwork never depend on songs. */
internal enum class PlaylistCoverTemplate(val palette: PlaylistPagePalette) {
    Vinyl(PlaylistPagePalette(Color(0xff303b79), Color(0xff556fc4), Color(0xff121e48))),
    Tape(PlaylistPagePalette(Color(0xff84334d), Color(0xffc35a76), Color(0xff39182c))),
    Keys(PlaylistPagePalette(Color(0xff11635e), Color(0xff268e82), Color(0xff10342f))),
    Headphones(PlaylistPagePalette(Color(0xff633c84), Color(0xff9369b6), Color(0xff2e1b49))),
    Spectrum(PlaylistPagePalette(Color(0xff97502c), Color(0xffbb7646), Color(0xff432114))),
    Speaker(PlaylistPagePalette(Color(0xff315570), Color(0xff5c8ea1), Color(0xff172d3d))),
    Wave(PlaylistPagePalette(Color(0xff355d45), Color(0xff6d9b67), Color(0xff192f25))),
    Turntable(PlaylistPagePalette(Color(0xff75414b), Color(0xffb16f55), Color(0xff381f30))),
    Mixer(PlaylistPagePalette(Color(0xff3a4072), Color(0xff826db6), Color(0xff242341))),
    Disc(PlaylistPagePalette(Color(0xff275a82), Color(0xff3b92aa), Color(0xff1b354d))),
    Game(PlaylistPagePalette(Color(0xff18285e), Color(0xff4957b8), Color(0xff101630))),
    Anime(PlaylistPagePalette(Color(0xff763f91), Color(0xffe48da5), Color(0xff35194e))),
    Cinema(PlaylistPagePalette(Color(0xff603322), Color(0xffbc8059), Color(0xff291a24))),
    Chinese(PlaylistPagePalette(Color(0xff714039), Color(0xffba7756), Color(0xff3d2024))),
    Mandopop(PlaylistPagePalette(Color(0xff932d54), Color(0xffdc6688), Color(0xff431c36))),
    Electronic(PlaylistPagePalette(Color(0xff223a76), Color(0xff237ebe), Color(0xff111937))),
    Rock(PlaylistPagePalette(Color(0xff6a263a), Color(0xffb44838), Color(0xff271824))),
    Jazz(PlaylistPagePalette(Color(0xff314665), Color(0xff767aaa), Color(0xff171b34))),
    Classical(PlaylistPagePalette(Color(0xff675532), Color(0xffb79968), Color(0xff312920))),
    Folk(PlaylistPagePalette(Color(0xff4b674e), Color(0xffa6a66a), Color(0xff273729))),
    HipHop(PlaylistPagePalette(Color(0xff4e344c), Color(0xff9c566e), Color(0xff241927))),
    Love(PlaylistPagePalette(Color(0xffa23963), Color(0xffdd8b9a), Color(0xff4a203a))),
    Autumn(PlaylistPagePalette(Color(0xff926138), Color(0xffd49146), Color(0xff3c2518))),
    Winter(PlaylistPagePalette(Color(0xff31536d), Color(0xff9eb8d9), Color(0xff14283f))),
    Instrumental(PlaylistPagePalette(Color(0xff305a69), Color(0xff78acb5), Color(0xff17313b))),
    Generic(PlaylistPagePalette(Color(0xff4b4767), Color(0xff8291b7), Color(0xff25253d))),
}

private fun semanticPlaylistTemplate(text: String): PlaylistCoverTemplate? {
    val value = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT)
    fun asciiWord(c: Char) = c in 'a'..'z' || c in '0'..'9'
    fun has(vararg terms: String) = terms.any { term ->
        if (term.any { it.code >= 128 }) value.contains(term)
        else {
            // A literal keyword with ASCII word boundaries: avoid compiling a
            // new regex for every keyword of every track in a large playlist.
            var index = value.indexOf(term)
            var matched = false
            while (index >= 0) {
                val end = index + term.length
                if ((index == 0 || !asciiWord(value[index - 1])) &&
                    (end == value.length || !asciiWord(value[end]))) {
                    matched = true
                    break
                }
                index = value.indexOf(term, index + 1)
            }
            matched
        }
    }
    return when {
        has("game", "游戏", "遊戲", "电玩", "電玩", "冒险", "冒險", "幻想", "fantasy") -> PlaylistCoverTemplate.Game
        has("anime", "anison", "动漫", "動漫", "动画", "動畫", "二次元") -> PlaylistCoverTemplate.Anime
        has("soundtrack", "screen", "原声", "原聲", "配乐", "配樂", "电影", "電影", "影视", "影視", "film", "cinema", "ost") -> PlaylistCoverTemplate.Cinema
        has("chinese-style", "chinoiserie", "古风", "古風", "国风", "國風", "中国风", "中國風") -> PlaylistCoverTemplate.Chinese
        has("mandopop", "c-pop", "mandarin", "chinese pop", "华语", "華語", "国语", "國語", "粤语", "粵語", "流行", "pop") -> PlaylistCoverTemplate.Mandopop
        has("electronic", "electronica", "edm", "dance", "电子", "電子", "舞曲") -> PlaylistCoverTemplate.Electronic
        has("rock", "metal", "摇滚", "搖滾", "金属", "金屬") -> PlaylistCoverTemplate.Rock
        has("jazz", "blues", "爵士", "蓝调", "藍調") -> PlaylistCoverTemplate.Jazz
        has("classical", "orchestral", "古典", "交响", "交響", "管弦") -> PlaylistCoverTemplate.Classical
        has("hiphop", "hip hop", "hip-hop", "rap", "嘻哈", "说唱", "說唱") -> PlaylistCoverTemplate.HipHop
        has("folk", "民谣", "民謠", "民歌", "country", "乡村", "鄉村", "acoustic") -> PlaylistCoverTemplate.Folk
        has("love", "romantic", "情歌", "恋爱", "戀愛", "爱情", "愛情") -> PlaylistCoverTemplate.Love
        has("autumn", "fall", "秋日", "秋天", "秋季") -> PlaylistCoverTemplate.Autumn
        has("winter", "冬日", "冬天", "冬季", "雪") -> PlaylistCoverTemplate.Winter
        has("instrumental", "ambient", "piano", "纯音乐", "純音樂", "轻音乐", "輕音樂", "钢琴", "鋼琴", "冥想", "放松", "放鬆") -> PlaylistCoverTemplate.Instrumental
        else -> null
    }
}

/** The category supplied by Browse, then title, then a majority of known genres.
 * No arbitrary hash selection and no inference from individual song titles. */
internal fun playlistCoverTemplate(
    route: String, title: String = "", genres: List<String> = emptyList(), source: String? = null,
): PlaylistCoverTemplate {
    val normalized = albumContentRoute(route).removePrefix("browseLocal:")
    val category = (source ?: normalized).takeIf { it.startsWith("browseSmart:") }?.removePrefix("browseSmart:")
    category?.let { semanticPlaylistTemplate(it)?.let { template -> return template } }
    semanticPlaylistTemplate(title.ifBlank { playlistNameForRoute(normalized).orEmpty() })?.let { return it }
    val counts = mutableMapOf<PlaylistCoverTemplate, Int>()
    // Match each distinct raw genre once, retaining the original frequency.
    genres.groupingBy { it }.eachCount().forEach { (genre, frequency) ->
        splitHubGenreTags(genre).mapNotNull(::semanticPlaylistTemplate).forEach { template ->
            counts[template] = (counts[template] ?: 0) + frequency
        }
    }
    return counts.entries.sortedWith(compareByDescending<Map.Entry<PlaylistCoverTemplate, Int>> { it.value }.thenBy { it.key.ordinal })
        .firstOrNull()?.key ?: PlaylistCoverTemplate.Generic
}

internal fun playlistTemplatePalette(route: String): PlaylistPagePalette = playlistCoverTemplate(route).palette

private val motifCache = object : LruCache<Pair<PlaylistCoverTemplate, Int>, Bitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: Pair<PlaylistCoverTemplate, Int>, value: Bitmap): Int = value.allocationByteCount
}

/** Shared music illustrations. One dominant graphic; no song covers or title text. */
internal fun playlistMusicMotif(template: PlaylistCoverTemplate, ink: Color = Color(0xfff7f1e4)): Bitmap {
    val key = template to ink.toArgb()
    motifCache.get(key)?.let { return it }
    val image = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    canvas.scale(3.84f, 3.84f)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.toArgb()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    fun line(x: Float, y: Float, xx: Float, yy: Float, width: Float = 1.8f, alpha: Int = 230) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width; p.alpha = alpha
        canvas.drawLine(x, y, xx, yy, p)
    }
    fun circle(x: Float, y: Float, r: Float, width: Float = 0f, alpha: Int = 230) {
        p.style = if (width > 0f) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth = width; p.alpha = alpha
        canvas.drawCircle(x, y, r, p)
    }
    fun rect(l: Float, t: Float, r: Float, b: Float, radius: Float, width: Float = 0f, alpha: Int = 230) {
        p.style = if (width > 0f) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth = width; p.alpha = alpha
        canvas.drawRoundRect(l,t,r,b,radius,radius,p)
    }
    fun arc(l: Float,t: Float,r: Float,b: Float,start: Float,sweep: Float,width: Float,alpha: Int = 230) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width; p.alpha = alpha
        canvas.drawArc(l,t,r,b,start,sweep,false,p)
    }
    when (template) {
        PlaylistCoverTemplate.Vinyl -> {
            circle(50f,50f,31f,1.7f)
            for (r in listOf(28f,25f,22f,19f,16f)) circle(50f,50f,r,.55f,115)
            arc(22f,22f,78f,78f,204f,61f,2.7f)
            arc(22f,22f,78f,78f,24f,51f,2.7f,140)
            circle(50f,50f,12f,0f,210)
            circle(50f,50f,5f,1.15f,110)
            circle(50f,50f,1.6f,0f,255)
            line(45f,54f,55f,54f,.8f,135)
        }
        PlaylistCoverTemplate.Tape -> {
            rect(16f,28f,84f,72f,7f,2.1f)
            rect(22f,34f,78f,55f,3f,1.2f,155)
            for (x in listOf(34f,66f)) {
                circle(x,44.5f,7f,1.8f); circle(x,44.5f,2.2f)
                for (i in 0..2) {
                    val a = i*2.0943951f
                    line(x+4f*kotlin.math.cos(a),44.5f+4f*kotlin.math.sin(a),x+6f*kotlin.math.cos(a),44.5f+6f*kotlin.math.sin(a),.9f,170)
                }
            }
            line(34f,51.5f,66f,51.5f,1.3f,150)
            rect(31f,61f,69f,69f,2f,1f,145)
            circle(21f,66f,1.1f); circle(79f,66f,1.1f)
        }
        PlaylistCoverTemplate.Keys -> {
            rect(18f,24f,82f,76f,5f,2f)
            for (i in 0..6) {
                val x = 21f + i*8.3f
                rect(x,28f,x+7.3f,72f,1.1f,0f,175)
            }
            for (i in listOf(0,1,3,4,5)) {
                val x = 26.5f+i*8.3f
                rect(x,27f,x+5f,53f,1.2f,0f,255)
            }
        }
        PlaylistCoverTemplate.Headphones -> {
            arc(23f,18f,77f,77f,180f,180f,5f)
            arc(29f,24f,71f,70f,190f,160f,1.2f,120)
            line(23f,46f,23f,63f,3.2f); line(77f,46f,77f,63f,3.2f)
            rect(17f,48f,33f,74f,6f,2.2f); rect(67f,48f,83f,74f,6f,2.2f)
            rect(22f,52f,28f,70f,2.6f,0f,170); rect(72f,52f,78f,70f,2.6f,0f,170)
            arc(58f,59f,79f,82f,0f,96f,1.3f,160)
        }
        PlaylistCoverTemplate.Spectrum -> {
            val heights = listOf(10f,21f,35f,49f,60f,40f,26f,15f,8f)
            heights.forEachIndexed { i, ht ->
                val x = 18f + i*8f
                rect(x,50f-ht/2,x+4.7f,50f+ht/2,2.3f,0f,if(i%2==0)225 else 155)
            }
            line(20f,87f,80f,87f,.6f,100)
        }
        PlaylistCoverTemplate.Speaker -> {
            rect(30f,14f,70f,86f,7f,2f)
            circle(50f,35f,10f,1.8f); circle(50f,35f,4f,0f,190)
            circle(50f,64f,15f,1.8f); circle(50f,64f,11f,.9f,130); circle(50f,64f,5f,0f,180)
            arc(12f,32f,36f,68f,112f,136f,1.5f,155)
            arc(64f,32f,88f,68f,-68f,136f,1.5f,155)
        }
        PlaylistCoverTemplate.Wave -> {
            for (j in 0..2) {
                val wave = android.graphics.Path()
                wave.moveTo(8f, 50f+j*6f-6f)
                for (i in 1..84) {
                    val x=8f+i
                    val envelope = kotlin.math.sin(i/84f*3.14159f)
                    val y=50f+j*6f-6f+envelope*kotlin.math.sin(i*.18f+j*.9f)*(25f-j*4f)
                    wave.lineTo(x,y)
                }
                p.style = Paint.Style.STROKE; p.strokeWidth = if(j==1) 2.4f else 1.1f; p.alpha = if(j==1) 245 else 130
                canvas.drawPath(wave,p)
            }
        }
        PlaylistCoverTemplate.Turntable -> {
            rect(14f,21f,86f,79f,5f,1.7f)
            circle(43f,49f,23f,1.7f); circle(43f,49f,20f,.65f,120); circle(43f,49f,16f,.65f,150)
            circle(43f,49f,8f,0f,180); circle(43f,49f,1.4f)
            circle(76f,31f,4f,1.5f); line(76f,35f,71f,59f,2.5f); line(71f,59f,61f,65f,2.5f)
            rect(19f,71f,29f,74f,1.2f,0f,150)
        }
        PlaylistCoverTemplate.Mixer -> {
            rect(19f,18f,81f,82f,5f,1.7f)
            for (i in 0..3) {
                val x=29f+i*14f
                val y=listOf(43f,59f,35f,51f)[i]
                circle(x,27f,2.8f,1.2f,145)
                line(x,37f,x,73f,1.4f,120)
                rect(x-4.5f,y-3f,x+4.5f,y+3f,1.5f,0f,230)
            }
        }
        PlaylistCoverTemplate.Disc -> {
            circle(50f,50f,31f,2f)
            circle(50f,50f,11f,1.2f,165); circle(50f,50f,5f,2f)
            for (offset in listOf(0f,180f)) {
                arc(22f,22f,78f,78f,35f+offset,62f,7f,100)
                arc(28f,28f,72f,72f,40f+offset,54f,3f,160)
                arc(35f,35f,65f,65f,45f+offset,44f,1.2f,220)
            }
        }
        else -> Unit
    }
    image.prepareToDraw()
    motifCache.put(key,image)
    return image
}

internal fun generatedPlaylistMotif(palette: PlaylistPagePalette, wide: Boolean = false): Bitmap =
    playlistEditorialMotif(PlaylistCoverTemplate.entries.firstOrNull { it.palette == palette } ?: PlaylistCoverTemplate.Generic, wide)

internal fun generatedPlaylistArtwork(palette: PlaylistPagePalette): Bitmap {
    val key = GeneratedPlaylistKey("", palette)
    generatedPlaylistCache.get(key)?.let { return it }
    val side = 384
    val image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    drawPlaylistGradient(canvas, palette, side)
    canvas.drawBitmap(generatedPlaylistMotif(palette), 0f, 0f, null)
    image.prepareToDraw()
    generatedPlaylistCache.put(key, image)
    return image
}