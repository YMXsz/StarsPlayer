package mx.starsplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ArtworkMatte(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Analyse only a bounded square sample. Trim symmetric, nearly uniform black
 * mattes on exactly one axis, with unmistakable picture content at the edge.
 * Black backgrounds, asymmetric darkness, frame borders and ambiguous art
 * remain unmodified. This is independent of the video material. */
internal fun findArtworkMatte(pixels: IntArray, side: Int): ArtworkMatte? {
    if (side < 32 || pixels.size != side * side) return null
    fun dark(pixel: Int): Boolean {
        val r = pixel ushr 16 and 255
        val g = pixel ushr 8 and 255
        val b = pixel and 255
        return (pixel ushr 24) >= 252 && maxOf(r, g, b) <= 5 && maxOf(r, g, b) - minOf(r, g, b) <= 3
    }
    fun line(horizontal: Boolean, depth: Int, far: Boolean, predicate: (Int) -> Boolean): Int {
        val pos = if (far) side - 1 - depth else depth
        return (0 until side).count { cross -> predicate(pixels[if (horizontal) pos * side + cross else cross * side + pos]) }
    }
    fun depth(horizontal: Boolean, far: Boolean): Int {
        for (d in 0..(side / 4)) {
            if (line(horizontal, d, far, ::dark) < side - 1) {
                if (d == 0) return 0
                // Require a sharp boundary and content immediately inside the band.
                if (line(horizontal, d, far) { pixel ->
                        (pixel ushr 24) >= 250 && maxOf(pixel ushr 16 and 255, pixel ushr 8 and 255, pixel and 255) >= 38
                    } >= side / 3) return d
                return -1
            }
        }
        return -1
    }
    val top = depth(true, false); val bottom = depth(true, true)
    val left = depth(false, false); val right = depth(false, true)
    val min = maxOf(2, side / 32)
    return when {
        left == 0 && right == 0 && top >= min && bottom >= min && abs(top - bottom) <= 1 ->
            ArtworkMatte(0, top, side, side - bottom)
        top == 0 && bottom == 0 && left >= min && right >= min && abs(left - right) <= 1 ->
            ArtworkMatte(left, 0, side - right, side)
        else -> null
    }
}

private fun trimArtworkMatte(bitmap: Bitmap): Bitmap {
    if (bitmap.width != bitmap.height || bitmap.width < 128 || bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE)
        return bitmap
    val side = 64
    val sample = Bitmap.createScaledBitmap(bitmap, side, side, true)
    val pixels = IntArray(side * side)
    sample.getPixels(pixels, 0, side, 0, 0, side, side)
    if (sample !== bitmap) sample.recycle()
    val matte = findArtworkMatte(pixels, side) ?: return bitmap
    // Do not cut any possibly mixed seam or dark pixels from legitimate artwork.
    val ratio = bitmap.width.toFloat() / side
    val x = ((matte.left - 1).coerceAtLeast(0) * ratio).roundToInt()
    val y = ((matte.top - 1).coerceAtLeast(0) * ratio).roundToInt()
    val r = ((matte.right + 1).coerceAtMost(side) * ratio).roundToInt()
    val b = ((matte.bottom + 1).coerceAtMost(side) * ratio).roundToInt()
    if (x == 0 && y == 0 && r == bitmap.width && b == bitmap.height) return bitmap
    return Bitmap.createBitmap(bitmap, x, y, r - x, b - y)
}

// The cache is weak-keyed and bounded: never retain a second copy of every
// cover or analyse it on a Compose draw/animation frame.
private val matteCache = java.util.WeakHashMap<Bitmap, java.lang.ref.WeakReference<Bitmap>>()
@Composable
internal fun rememberShapePreservingArtwork(bitmap: Bitmap?): State<Bitmap?> = key(bitmap) {
    produceState(bitmap, bitmap) {
        if (bitmap != null) value = withContext(Dispatchers.Default) {
            synchronized(matteCache) { matteCache[bitmap]?.get() } ?: runCatching { trimArtworkMatte(bitmap) }
                .getOrDefault(bitmap).also { cropped ->
                    synchronized(matteCache) { matteCache[bitmap] = java.lang.ref.WeakReference(cropped) }
                }
        }
    }
}

internal fun artworkAspect(bitmap: Bitmap?): Float = bitmap?.let { image ->
    if (image.width > 0 && image.height > 0) image.width.toFloat() / image.height else 1f
} ?: 1f

internal data class ArtworkFit(val width: Int, val height: Int)
internal fun fitArtworkRectangle(width: Int, height: Int, aspect: Float): ArtworkFit {
    if (width <= 0 || height <= 0 || !aspect.isFinite() || aspect <= 0f)
        return ArtworkFit(width.coerceAtLeast(0), height.coerceAtLeast(0))
    val w = minOf(width.toFloat(), height * aspect)
    val h = minOf(height.toFloat(), width / aspect)
    return ArtworkFit(w.roundToInt().coerceIn(1, width), h.roundToInt().coerceIn(1, height))
}

/** Keep the existing square motion/layout slot; only the actual visible
 * artwork card is fitted and centred inside it. Grid thumbnails stay square. */
internal fun Modifier.fitArtworkCard(aspect: () -> Float): Modifier = layout { measurable, constraints ->
    val fitted = fitArtworkRectangle(constraints.maxWidth, constraints.maxHeight, aspect())
    val child = measurable.measure(Constraints.fixed(fitted.width, fitted.height))
    layout(constraints.maxWidth, constraints.maxHeight) {
        child.placeRelative((constraints.maxWidth - child.width) / 2, (constraints.maxHeight - child.height) / 2)
    }
}

internal data class LocalArtworkVisual(
    val poster: Bitmap? = null,
    val movie: CoverFile? = null,
    val movieAspect: Float? = null,
)
private data class CoverMoviePreview(val poster: Bitmap?, val aspect: Float?)
private data class ArtworkVisualSources(
    val still: Bitmap? = null,
    val motion: CoverMoviePreview? = null,
    val movie: CoverFile? = null,
)
internal enum class ArtworkPosterSource { Still, VideoFirstFrame, None }
internal data class ArtworkVisualPolicy(val poster: ArtworkPosterSource, val playMotion: Boolean)

/** Prefer a matched still when animation is disabled. Only a readable movie
 * with a valid aspect and available poster may take over the editorial slot. */
internal fun artworkVisualPolicy(
    dynamicEnabled: Boolean, hasStill: Boolean, hasMovie: Boolean,
    hasVideoFirstFrame: Boolean, hasMovieAspect: Boolean,
): ArtworkVisualPolicy {
    val play = dynamicEnabled && hasMovie && hasVideoFirstFrame && hasMovieAspect
    val poster = when {
        play -> ArtworkPosterSource.VideoFirstFrame
        hasStill -> ArtworkPosterSource.Still
        hasVideoFirstFrame -> ArtworkPosterSource.VideoFirstFrame
        else -> ArtworkPosterSource.None
    }
    return ArtworkVisualPolicy(poster, play)
}

@Composable
internal fun rememberLocalArtworkVisual(
    context: Context, files: LocalCoverFiles?, visiblePixels: Int, enabled: Boolean,
    dynamicEnabled: Boolean = LocalDynamicArtworkEnabled.current,
): State<LocalArtworkVisual> {
    // Read both candidate posters once per media identity; switching the setting
    // does not reinitialize the bitmap or decode another video frame.
    val sources = key(files, visiblePixels) {
        produceState(ArtworkVisualSources(), files, visiblePixels, enabled) {
            if (!enabled || files == null || value.still != null || value.motion != null) return@produceState
            value = withContext(Dispatchers.IO) {
                val still = files.image?.let { loadArtwork(context.applicationContext, it.uri, visiblePixels) }
                val motion = files.video?.let { moviePreview(context, it.uri, visiblePixels, still) }
                still?.prepareToDraw()
                motion?.poster?.takeUnless { it === still }?.prepareToDraw()
                ArtworkVisualSources(still, motion, files.video)
            }
        }
    }
    return remember(sources, dynamicEnabled) {
        derivedStateOf {
            val raw = sources.value
            val policy = artworkVisualPolicy(dynamicEnabled, raw.still != null, raw.movie != null,
                raw.motion?.poster != null, raw.motion?.aspect != null)
            val poster = when (policy.poster) {
                ArtworkPosterSource.Still -> raw.still
                ArtworkPosterSource.VideoFirstFrame -> raw.motion?.poster
                ArtworkPosterSource.None -> null
            }
            LocalArtworkVisual(poster, raw.movie.takeIf { policy.playMotion },
                raw.motion?.aspect.takeIf { policy.playMotion })
        }
    }
}
internal fun rotatedVideoAspect(width: Int, height: Int, rotation: Int): Float? {
    if (width <= 0 || height <= 0) return null
    val quarterTurn = abs(rotation) % 180 == 90
    return if (quarterTurn) height.toFloat() / width else width.toFloat() / height
}

private fun moviePreview(context: Context, uri: Uri, target: Int, still: Bitmap?): CoverMoviePreview? = runCatching {
    MediaMetadataRetriever().use { retriever ->
        retriever.setDataSource(context, uri)
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val aspect = rotatedVideoAspect(width, height, rotation)
        if (still != null && aspect != null && abs(artworkAspect(still) / aspect - 1f) <= .06f)
            return@use CoverMoviePreview(still, aspect)
        val fitted = aspect?.let { fitArtworkRectangle(target, target, it) }
        val frame = if (fitted == null) null else runCatching {
            retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, fitted.width, fitted.height)
        }.getOrNull()
        CoverMoviePreview(frame, aspect ?: frame?.let(::artworkAspect))
    }
}.getOrNull()
/** Dedicated, silent, looping video renderer. Its ExoPlayer never owns audio
 * focus, audio tracks or the music service, and exists only while its surface
 * is visible in a resumed Activity. The static poster beneath it is not removed. */
@OptIn(UnstableApi::class)
private class LocalMotionArtworkView(context: Context, private val topAligned: Boolean) : TextureView(context) {
    private var videoAspect = 0f
    // Media3 supplies a rotated video size; the display matrix only performs
    // centre/top crop, never distortion. It also works when a still and movie
    // have different aspect ratios.
    private fun updateCrop() {
        if (videoAspect <= 0f || width <= 0 || height <= 0) return
        val viewAspect = width.toFloat() / height
        val sx = maxOf(1f, videoAspect / viewAspect)
        val sy = maxOf(1f, viewAspect / videoAspect)
        setTransform(Matrix().apply {
            setScale(sx, sy, width / 2f, if (topAligned) 0f else height / 2f)
        })
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateCrop()
    }
    private var decoder: ExoPlayer? = null
    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = 0f
    }

    fun open(uri: Uri) {
        if (decoder != null) return
        val player = runCatching {
            ExoPlayer.Builder(context.applicationContext).build().apply {
                setAudioAttributes(AudioAttributes.DEFAULT, false)
                setHandleAudioBecomingNoisy(false)
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }.getOrNull() ?: return
        decoder = player
        runCatching {
            player.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (decoder !== player || videoSize.width <= 0 || videoSize.height <= 0) return
                    videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    updateCrop()
                }
                override fun onRenderedFirstFrame() {
                    if (decoder !== player) return
                    animate().cancel()
                    animate().alpha(1f).setDuration(160L).start()
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (decoder === player) close()
                }
            })
            player.setVideoTextureView(this)
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
        }.onFailure { close() }
    }

    fun close() {
        animate().cancel()
        alpha = 0f
        val player = decoder
        decoder = null
        runCatching { player?.clearVideoTextureView(this) }
        runCatching { player?.release() }
    }
}

// The poster is always resolved separately; disabling motion immediately disposes the player.
internal val LocalDynamicArtworkEnabled = compositionLocalOf { true }

@Composable
internal fun LocalMotionArtwork(movie: CoverFile?, enabled: Boolean, modifier: Modifier = Modifier, topAligned: Boolean = false) {
    if (!enabled || movie == null || !LocalDynamicArtworkEnabled.current) return
    val owner = LocalLifecycleOwner.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (resumed) key(movie.uri, topAligned) {
        AndroidView(
            factory = { context -> LocalMotionArtworkView(context, topAligned).also { it.open(movie.uri) } },
            modifier = modifier,
            onRelease = { it.close() },
        )
    }
}
