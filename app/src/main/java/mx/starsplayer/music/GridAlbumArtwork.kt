package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private data class GridArtworkKey(val songId: Long, val dateAdded: Long, val target: Int, val stamp: String = "")
private val gridArtworkIo = Dispatchers.IO.limitedParallelism(1)
private val gridDiskIo = Dispatchers.IO.limitedParallelism(1)
private val gridArtworkCache = object : LruCache<GridArtworkKey, Bitmap>(28 * 1024 * 1024) {
    override fun sizeOf(key: GridArtworkKey, value: Bitmap): Int = value.allocationByteCount
}
// Negative results are bounded; a missing embedded cover can use the old
// provider thumbnail without starting a native decode on every scroll pass.
private val gridArtworkMisses = LruCache<GridArtworkKey, Long>(128)
private const val GridArtworkDiskBudget = 64L * 1024L * 1024L
private var gridWrites = 0

private fun gridCacheFile(context: Context, request: GridArtworkKey): File? = runCatching {
    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, request.songId)
    val stamp = context.contentResolver.query(uri,
        arrayOf(MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE),
        null, null, null)?.use { row ->
        if (row.moveToFirst()) "${row.getLong(0)}_${row.getLong(1)}" else null
    } ?: return null
    val directory = File(context.cacheDir, "grid-cover-v1")
    if (!directory.isDirectory && !directory.mkdirs()) return null
    File(directory, "v2_${request.songId}_${request.dateAdded}_${request.target}_${request.stamp}_$stamp.webp")
}.getOrNull()

// Only the application's generated cache files are touched. The single worker
// owns disk writes independently of the visible decoder, so fast scroll never starts concurrent encodes.
private fun saveGridArtwork(file: File, bitmap: Bitmap) {
    runCatching {
        val temporary = File(file.parentFile, file.name + ".tmp")
        try {
            val stored = temporary.outputStream().use {
                bitmap.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS
                    else Bitmap.CompressFormat.PNG, 70, it)
            }
            if (stored) temporary.renameTo(file)
        } finally {
            temporary.delete()
        }
        if (++gridWrites % 4 == 1) {
            val files = file.parentFile?.listFiles { item -> item.isFile && item.name.endsWith(".webp") }
                ?.sortedBy { it.lastModified() }.orEmpty()
            var bytes = files.sumOf { it.length() }
            for (candidate in files) {
                if (bytes <= GridArtworkDiskBudget) break
                val length = candidate.length()
                if (candidate.delete()) bytes -= length
            }
        }
    }
}

private fun loadGridArtwork(context: Context, request: GridArtworkKey): Bitmap? {
    gridArtworkCache.get(request)?.let { return it }
    val now = android.os.SystemClock.elapsedRealtime()
    if ((gridArtworkMisses.get(request) ?: 0L) > now) return null
    val file = gridCacheFile(context, request)
    val cached = file?.takeIf { it.isFile }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
    if (cached != null) {
        file?.setLastModified(System.currentTimeMillis())
        gridArtworkCache.put(request, cached)
        return cached
    }
    val bitmap = decodeEmbeddedArtwork(context, request.songId, request.target)
    if (bitmap == null) {
        gridArtworkMisses.put(request, now + 15_000L)
        return null
    }
    gridArtworkCache.put(request, bitmap)
    return bitmap
}

/** Speculative root-entry warm: exact cache key, no new disk write or extra LRU. */
internal suspend fun prepareGridEntryArtwork(context: Context, songId: Long, dateAdded: Long, target: Int, stamp: String = "") {
    if (songId <= 0L || target <= 0) return
    val request = GridArtworkKey(songId, dateAdded, target, stamp)
    if (gridArtworkCache.get(request) != null) return
    withContext(gridArtworkIo) {
        ensureActive()
        loadGridArtwork(context.applicationContext, request)?.prepareToDraw()
    }
}

/** Start only after a cell has a real measured pixel size. In-flight work is
 * cancelled on disposal; the existing lower-resolution preview remains visible.
 * The finished screen-sized original persists in its own small LRU and lossless
 * on-disk cache, without promoting the list's cheap thumbnail cache. */
@Composable
internal fun rememberGridAlbumArtwork(
    context: Context, song: DeviceSong?, target: Int,
): State<Bitmap?> {
    val localCover = LocalCoverIndexState.current.forAlbum(song)?.image?.uri
    val replacement = rememberArtwork(context, localCover, target.coerceAtLeast(32))
    val request = song?.takeIf { it.id > 0 && target > 0 }?.let { GridArtworkKey(it.id, it.dateAdded, target, it.artworkStamp) }
    return key(request, localCover) {
        if (replacement.value != null) replacement
        else if (request == null) remember { mutableStateOf<Bitmap?>(null) }
        else produceState(gridArtworkCache.get(request), request) {
            if (value != null) return@produceState
            // A fast fling can dispose cells before any expensive file read.
            delay(90)
            val bitmap = withContext(gridArtworkIo) {
                ensureActive()
                loadGridArtwork(context.applicationContext, request)?.also { it.prepareToDraw() }
            } ?: return@produceState
            value = bitmap
            // Publish first; disk compression belongs off the UI thread and
            // is unnecessary if a cached file already exists.
            withContext(gridDiskIo) {
                gridCacheFile(context.applicationContext, request)?.takeUnless { it.isFile }
                    ?.let { saveGridArtwork(it, bitmap) }
            }
        }
    }
}

// A screen-sized original is preferable even if the pre-existing provider
// thumbnail was decoded to a slightly larger generic bucket.
internal fun preferGridArtwork(original: Bitmap?, preview: Bitmap?, target: Int): Bitmap? =
    if (original != null && minOf(original.width, original.height) >= target) original
    else preferLargeArtwork(original, preview)
