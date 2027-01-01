package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal const val LibraryGridArtworkSize = 448
internal const val BrowseEntryArtworkSize = 512

private val AlbumArtworkBase = Uri.parse("content://media/external/audio/albumart")
private val artworkIo = Dispatchers.IO.limitedParallelism(3)
private val handledSizes = intArrayOf(128, 144, 160, 176, 256, 360, 384, 410, 448, 512, 704, 768)
private const val InitialArtworkRetryMs = 450L
private const val ConfirmedArtworkRetryMs = 15_000L
private const val ArtworkRetryGraceMs = 2_000L
private const val ArtworkCacheMb = 24
private const val ThumbnailCacheMb = 8

internal object ListArtworkTarget {
    fun canDisplay(width: Int, height: Int, target: Int): Boolean =
        minOf(width, height) <= target && maxOf(width, height) <= target * 2
}

internal data class ArtworkMiss(val retryAfterMs: Long, val confirmed: Boolean) {
    companion object {
        fun afterFailure(previous: ArtworkMiss?, now: Long, hasImmediateRetry: Boolean): ArtworkMiss {
            val confirmed = !hasImmediateRetry || (previous != null && !previous.confirmed &&
                now - previous.retryAfterMs <= ArtworkRetryGraceMs)
            val delayMs = if (confirmed && hasImmediateRetry) ConfirmedArtworkRetryMs else InitialArtworkRetryMs
            return ArtworkMiss(now + delayMs, confirmed)
        }
    }
}

internal fun albumArtworkUri(id: Long): Uri? =
    if (id > 0) ContentUris.withAppendedId(AlbumArtworkBase, id) else null

private data class ArtworkKey(val uri: Uri, val size: Int)
private fun bitmapCache(mb: Int) = object : LruCache<ArtworkKey, Bitmap>(mb * 1024 * 1024) {
    override fun sizeOf(key: ArtworkKey, value: Bitmap): Int = value.allocationByteCount
}
private val thumbnailCache = bitmapCache(ThumbnailCacheMb)
private val artworkCache = bitmapCache(ArtworkCacheMb - ThumbnailCacheMb)
private fun cacheFor(size: Int) = if (size <= SharedListThumbnailSize) thumbnailCache else artworkCache
private fun cachedArtwork(uri: Uri, size: Int) = cacheFor(size).get(ArtworkKey(uri, size))
private val missingArt = LruCache<Uri, ArtworkMiss>(1024)
private val decoding = Array(32) { Any() }

internal fun cachedAlbumArt(uri: Uri): Bitmap? {
    for (i in handledSizes.indices.reversed()) cachedArtwork(uri, handledSizes[i])?.let { return it }
    return null
}

private fun readyArtwork(uri: Uri, requested: Int): Bitmap? {
    cachedArtwork(uri, requested)?.let { return it }
    for (size in handledSizes) {
        if (size > requested) cachedArtwork(uri, size)?.let { return it }
    }
    return null
}

private fun listArtworkPreview(uri: Uri, limit: Int, allowSmaller: Boolean): Bitmap? {
    cachedArtwork(uri, limit)?.let { return it }
    for (index in handledSizes.indices.reversed()) {
        val size = handledSizes[index]
        if (!allowSmaller && size < limit) continue
        val image = cachedArtwork(uri, size) ?: continue
        if (ListArtworkTarget.canDisplay(image.width, image.height, limit)) return image
    }
    return null
}

internal fun hasFullArtistCoverInCache(uri: Uri): Boolean = readyArtwork(uri, 768) != null

internal suspend fun prepareFullArtistCover(context: Context, uri: Uri) {
    if (!hasFullArtistCoverInCache(uri)) withContext(artworkIo) {
        loadArtwork(context.applicationContext, uri, 768)?.prepareToDraw()
    }
}

@Composable
internal fun rememberArtwork(context: Context, uri: Uri?, requestedSize: Int): State<Bitmap?> {
    val result = rememberArtworkLoad(context, uri, requestedSize)
    return remember(result) { derivedStateOf { result.value.bitmap } }
}

@Stable
internal class ListArtworkLoad(
    load: State<ArtworkLoad>,
    private val reveal: State<Float>?,
) : State<ArtworkLoad> by load {
    val fade: Modifier = reveal?.let { progress -> Modifier.graphicsLayer { alpha = progress.value } } ?: Modifier
}

@Composable
internal fun rememberListArtwork(
    context: Context,
    uri: Uri?,
    requestedSize: Int,
    allowSmallerPreview: Boolean = true,
    fadeMissing: Boolean = false,
): ListArtworkLoad {
    val covers = LocalCoverIndexState.current
    val replacementUri = when {
        uri?.authority == TrackArtworkAuthority -> uri.trackArtworkId()?.let { covers.track[it]?.image?.uri }
            ?: uri.trackArtworkFallbackAlbumId()?.let { covers.album[it]?.image?.uri }
        uri?.authority == "media" && uri.pathSegments.contains("albumart") ->
            uri.lastPathSegment?.toLongOrNull()?.let { covers.album[it]?.image?.uri }
        else -> null
    }
    val original = rememberArtworkLoad(context, uri, listArtworkDecodeSize(requestedSize), allowSmallerPreview, fitListTarget = true)
    val load = if (replacementUri == null) original else {
        val replacement = rememberArtworkLoad(context, replacementUri, listArtworkDecodeSize(requestedSize), allowSmallerPreview, fitListTarget = true)
        remember(replacement, original) { derivedStateOf { if (replacement.value is ArtworkLoad.Ready) replacement.value else original.value } }
    }
    val cold = remember(load) { load.value == ArtworkLoad.Loading }
    // Cache hits don't replay the animation when a Lazy row is recreated. The alpha
    // of a cold image updates only its layer, not the surrounding list or its border.
    val reveal = if (cold) key(load) {
        animateFloatAsState(if (load.value is ArtworkLoad.Ready || (fadeMissing && load.value == ArtworkLoad.Missing)) 1f else 0f,
            tween(150), label = "list artwork reveal")
    } else null
    return remember(load, reveal) { ListArtworkLoad(load, reveal) }
}

@Composable
private fun rememberArtworkLoad(
    context: Context, uri: Uri?, requestedSize: Int, allowSmallerPreview: Boolean = true,
    fitListTarget: Boolean = false,
): State<ArtworkLoad> = key(uri, requestedSize, allowSmallerPreview, fitListTarget) {
    // An exact list-cache hit or absent URI is final. Only provisional
    // previews and misses need a producer, retry or first-paint registration.
    val complete = remember {
        when {
            uri == null -> ArtworkLoad.Missing
            fitListTarget -> cachedArtwork(uri, requestedSize)?.let { ArtworkLoad.Ready(it) }
            else -> null
        }
    }
    if (complete != null) {
        remember(complete) { mutableStateOf<ArtworkLoad>(complete) }
    } else {
        resolveArtworkLoad(context, checkNotNull(uri), requestedSize, allowSmallerPreview, fitListTarget)
    }
}

@Composable
private fun resolveArtworkLoad(
    context: Context, uri: Uri, requestedSize: Int, allowSmallerPreview: Boolean,
    fitListTarget: Boolean,
): State<ArtworkLoad> {
    val initial = remember(uri, requestedSize) {
        initialArtworkLoad(true,
            if (fitListTarget) listArtworkPreview(uri, requestedSize, allowSmallerPreview)
            else readyArtwork(uri, requestedSize) ?: if (allowSmallerPreview) cachedAlbumArt(uri) else null,
        )
    }
    val handoff = LocalMediaCatalogFirstPaint.current
    val unresolved = remember { mutableStateOf(initial == ArtworkLoad.Loading) }
    if (handoff != null && unresolved.value) {
        DisposableEffect(handoff) {
            handoff.pendingArtwork.intValue++
            onDispose { handoff.pendingArtwork.intValue-- }
        }
    }
    return produceState(initial, uri, requestedSize) {
        try {
            val ready = if (fitListTarget) cachedArtwork(uri, requestedSize) else readyArtwork(uri, requestedSize)
            if (ready != null) value = ArtworkLoad.Ready(ready)
            else {
                suspend fun decode() = withContext(artworkIo) {
                    loadArtwork(context.applicationContext, uri, requestedSize, fitListTarget)
                }
                var decoded = decode()
                if (decoded == null && uri.authority == AlbumArtworkBase.authority && value == ArtworkLoad.Loading) {
                    // The provider can publish the track before its cover. Keep the quick
                    // second attempt; suppress repeated I/O for an already confirmed miss.
                    val miss = missingArt.get(uri)
                    if (miss != null && !miss.confirmed) {
                        delay((miss.retryAfterMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 50)
                        decoded = decode()
                    }
                }
                if (decoded != null) value = ArtworkLoad.Ready(decoded)
                else if (value == ArtworkLoad.Loading) value = ArtworkLoad.Missing
            }
        } finally {
            unresolved.value = false
        }
    }
}

/** Decode the exact detail size and request asynchronous RenderThread upload
 * before likely navigation, without retaining a second bitmap. */
internal suspend fun prepareAlbumDetailArtwork(context: Context, song: DeviceSong) {
    val uri = songArtworkUri(song) ?: return
    withContext(artworkIo) {
        (readyArtwork(uri, 768) ?: loadArtwork(context.applicationContext, uri, 768))?.prepareToDraw()
    }
}

@Composable
internal fun WarmLibraryArtwork(groups: List<HubGroup>, enabled: Boolean, limit: Int = 8) {
    val context = LocalContext.current.applicationContext
    val uris = remember(groups, limit) {
        groups.asSequence().mapNotNull { songArtworkUri(it.cover) }.distinct().take(limit).toList()
    }
    LaunchedEffect(context, enabled, uris) {
        if (!enabled || uris.isEmpty()) return@LaunchedEffect
        // Prefetch one at a time. A foreground card may join the same decode or use another worker.
        for (uri in uris) {
            ensureActive()
            if (cachedArtwork(uri, LibraryGridArtworkSize) == null) withContext(artworkIo) {
                loadArtwork(context, uri, LibraryGridArtworkSize, fitListTarget = true)
            }
        }
    }
}

internal const val SearchGenreArtworkSize = 384
// A viewport (portrait or landscape) plus several extra rows. All common
// catalogs fit; unusually large catalogs keep every slot but resolve distant
// covers by complete rows using the same bounded shared artwork cache.
private const val SearchGenreEntrySlots = 24

internal data class PreparedSearchGenreArt(
    val slots: List<SearchGenreSlot>,
    val covers: Map<Long, Bitmap?>,
)

internal suspend fun prepareSearchGenreCovers(
    context: Context, slots: List<SearchGenreSlot>,
    existing: Map<Long, Bitmap?> = emptyMap(),
    warmEntryTextures: Boolean = false,
): Map<Long, Bitmap?> = withContext(artworkIo) {
    val pending = slots.map(SearchGenreSlot::albumId).filter { it > 0L && it !in existing }.distinct()
    buildMap {
        putAll(existing)
        for ((index, id) in pending.withIndex()) {
            ensureActive()
            val uri = albumArtworkUri(id)
            val bitmap = uri?.let { cachedArtwork(it, SearchGenreArtworkSize)
                ?: loadArtwork(context.applicationContext, it, SearchGenreArtworkSize, fitListTarget = true) }
            put(id, bitmap)
            // Bitmap decoding alone does not upload a texture. Bound the asynchronous
            // RenderThread uploads to one likely visible screen, spaced across frames.
            // Distant rows and scrolling keep their existing lazy loading behavior.
            if (warmEntryTextures && index < 12 && bitmap != null) {
                bitmap.prepareToDraw()
                delay(24)
            }
        }
    }
}

internal suspend fun prepareSearchGenreArt(
    context: Context, slots: List<SearchGenreSlot>,
): PreparedSearchGenreArt = PreparedSearchGenreArt(slots,
    prepareSearchGenreCovers(context, slots.take(SearchGenreEntrySlots), warmEntryTextures = true))
/** Warm the exact list variant and its texture using the existing bounded cache. */
internal suspend fun prepareListEntryArtwork(context: Context, uri: Uri, size: Int): Boolean = withContext(artworkIo) {
    val bitmap = cachedArtwork(uri, size) ?: loadArtwork(context.applicationContext, uri, size, fitListTarget = true)
    bitmap?.prepareToDraw()
    bitmap != null
}

internal fun loadArtwork(context: Context, uri: Uri, requestedSize: Int, fitListTarget: Boolean = false): Bitmap? {
    fun ready() = if (fitListTarget) cachedArtwork(uri, requestedSize) else readyArtwork(uri, requestedSize)
    ready()?.let { return it }
    // One decode per album at a time, even if prefetch and both library views ask together.
    val stripe = decoding[(uri.hashCode() and Int.MAX_VALUE) % decoding.size]
    return synchronized(stripe) {
        ready()?.let { return@synchronized it }
        if (fitListTarget) {
            // Reuse an already decoded larger image as input, not as the list texture.
            // Resize on a worker, and keep only the target variant in the list cache.
            readyArtwork(uri, requestedSize)?.let { source ->
                return@synchronized resizeArtwork(source, requestedSize).also {
                    cacheFor(requestedSize).put(ArtworkKey(uri, requestedSize), it)
                }
            }
        }
        val priorMiss = missingArt.get(uri)
        if (priorMiss != null && priorMiss.retryAfterMs > SystemClock.elapsedRealtime()) return@synchronized null
        val trackId = uri.trackArtworkId()
        if (trackId != null) {
            val embedded = decodeEmbeddedArtwork(context, trackId, requestedSize)
            val bitmap = embedded ?: uri.trackArtworkFallbackAlbumId()?.let(::albumArtworkUri)?.let {
                loadArtwork(context, it, requestedSize, fitListTarget)
            }
            if (bitmap != null) {
                val result = if (fitListTarget) resizeArtwork(bitmap, requestedSize) else bitmap
                cacheFor(requestedSize).put(ArtworkKey(uri, requestedSize), result)
                missingArt.remove(uri)
                return@synchronized result
            }
            missingArt.put(uri, ArtworkMiss.afterFailure(priorMiss, SystemClock.elapsedRealtime(), false))
            return@synchronized null
        }
        var sourceAbsent = false
        val thumbnail = if ((fitListTarget || requestedSize == SharedListThumbnailSize) && Build.VERSION.SDK_INT >= 28) {
            // Decode directly to the shared thumbnail instead of opening the provider twice
            // for bounds and pixels, then allocating a second bitmap for downscaling.
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val width = info.size.width
                    val height = info.size.height
                    val ratio = minOf(requestedSize.toFloat() / minOf(width, height),
                        requestedSize * 2f / maxOf(width, height))
                    if (ratio < 1f) decoder.setTargetSize((width * ratio).roundToInt().coerceAtLeast(1),
                        (height * ratio).roundToInt().coerceAtLeast(1))
                }
            } catch (failure: Exception) {
                // A missing provider entry is not a reason to try a second decoder.
                sourceAbsent = failure is java.io.FileNotFoundException || failure.cause is java.io.FileNotFoundException
                null
            }
        } else null
        val artwork = thumbnail ?: if (sourceAbsent) null else runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val options = BitmapFactory.Options().apply {
                inSampleSize = artworkSampleSize(bounds.outWidth, bounds.outHeight, requestedSize)
            }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@runCatching null
            resizeArtwork(bitmap, requestedSize)
        }.getOrNull()
        if (artwork == null) missingArt.put(uri, ArtworkMiss.afterFailure(priorMiss, SystemClock.elapsedRealtime(),
            hasImmediateRetry = uri.authority == AlbumArtworkBase.authority))
        else {
            cacheFor(requestedSize).put(ArtworkKey(uri, requestedSize), artwork)
            missingArt.remove(uri)
        }
        artwork
    }
}

private fun resizeArtwork(bitmap: Bitmap, target: Int): Bitmap {
    if (ListArtworkTarget.canDisplay(bitmap.width, bitmap.height, target)) return bitmap
    val ratio = minOf(target.toFloat() / minOf(bitmap.width, bitmap.height),
        target * 2f / maxOf(bitmap.width, bitmap.height))
    return Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
        (bitmap.height * ratio).roundToInt().coerceAtLeast(1), true)
}
