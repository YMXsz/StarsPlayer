package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// MediaStore albumart URIs often expose only a 600px JPEG regardless of the
// embedded picture size. Keep this bounded cache separate from list textures:
// the large cover should never be treated as a ready list thumbnail.
private data class LargeArtworkKey(val songId: Long, val target: Int, val revision: Int)
private val largeArtworkIo = Dispatchers.IO.limitedParallelism(1)
private val largeArtworkCache = object : LruCache<LargeArtworkKey, Bitmap>(20 * 1024 * 1024) {
    override fun sizeOf(key: LargeArtworkKey, value: Bitmap): Int = value.allocationByteCount
}

private fun loadLargeArtwork(context: Context, key: LargeArtworkKey): Bitmap? {
    largeArtworkCache.get(key)?.let { return it }
    return decodeEmbeddedArtwork(context, key.songId, key.target)?.also { largeArtworkCache.put(key, it) }
}

/** Idle warm uses the exact native variant consumed by AlbumDetail and existing 20MiB LRU. */
internal suspend fun prepareLargeAlbumArtwork(context: Context, songId: Long, visiblePixels: Int, revision: Int) {
    if (songId <= 0L || visiblePixels <= 0) return
    val request = LargeArtworkKey(songId, largeArtworkDecodeSize(visiblePixels), revision)
    if (largeArtworkCache.get(request) != null) return
    withContext(largeArtworkIo) {
        loadLargeArtwork(context.applicationContext, request)?.prepareToDraw()
    }
}

/** Shared native-size decode path, deliberately independent of the 600px system JPEG. */
internal fun decodeEmbeddedArtwork(context: Context, songId: Long, target: Int): Bitmap? {
    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
    val flac = runCatching {
        context.contentResolver.openInputStream(uri)?.buffered()?.use(::readFlacArtwork)
    }.getOrNull()
    val bytes = if (flac != null) flac.picture else runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        }
    }.getOrNull()
    bytes ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Decode the original to the actual display budget off the main thread.
    val (width, height) = largeArtworkDimensions(bounds.outWidth, bounds.outHeight, target)
    val image = if (Build.VERSION.SDK_INT >= 28) runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
        }
    }.getOrNull() else null
    val bitmap = image ?: runCatching {
        val options = BitmapFactory.Options().apply {
            inSampleSize = artworkSampleSize(bounds.outWidth, bounds.outHeight, minOf(width, height))
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
        if (decoded.width == width && decoded.height == height) decoded else
            Bitmap.createScaledBitmap(decoded, width, height, true).also { if (it !== decoded) decoded.recycle() }
    }.getOrNull()
    bitmap?.let {
        // The caller owns the size-specific cache.
        if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) Log.d("StarsArtwork", "Original cover ${bounds.outWidth}x${bounds.outHeight} -> ${it.width}x${it.height}")
    }
    return bitmap
}

/** A source-cover hit is keyed by the real track and media revision, never by the
 * provider thumbnail. On a cold preload, wait until startup is quiet; opening
 * the cover cancels the delay. Only a real expanded image observes the result. */
@Composable
internal fun rememberLargeAlbumArtwork(
    context: Context, songId: Long?, visiblePixels: Int, revision: Int,
    loadNow: Boolean, preload: Boolean = false,
): State<Bitmap?> {
    val request = songId?.takeIf { it > 0 }?.let { LargeArtworkKey(it, largeArtworkDecodeSize(visiblePixels), revision) }
    return key(request) {
        if (request == null) remember { mutableStateOf<Bitmap?>(null) }
        else produceState(largeArtworkCache.get(request), request, loadNow, preload) {
            if (value != null || (!loadNow && !preload)) return@produceState
            if (!loadNow) delay(500)
            value = withContext(largeArtworkIo) {
                loadLargeArtwork(context.applicationContext, request)?.also { it.prepareToDraw() }
            }
        }
    }
}

/** Correct source identity always beats a larger provider thumbnail. */
internal fun preferLargeArtwork(original: Bitmap?, fallback: Bitmap?): Bitmap? =
    original ?: fallback
