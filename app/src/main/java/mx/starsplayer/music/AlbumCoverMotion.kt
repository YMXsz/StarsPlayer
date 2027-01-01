package mx.starsplayer.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.UUID

private const val AlbumCardPrefix = "albumCard/"
private const val HomeLibraryAlbumPrefix = "homeLibraryAlbum/"
internal fun homeLibraryAlbumRoute(route: String) = HomeLibraryAlbumPrefix + route
internal fun isHomeLibraryAlbumRoute(route: String) = albumWrappedRoute(route).startsWith(HomeLibraryAlbumPrefix)

internal fun isAlbumRoute(route: String): Boolean = albumContentRoute(route).startsWith("hubAlbum:")

internal fun albumCardRoute(route: String, instance: String): String =
    if (route.startsWith("hubAlbum:") || route.startsWith(HomeLibraryAlbumPrefix) || route.startsWith("localPlaylist/")) "$AlbumCardPrefix$instance/$route" else route

private fun albumWrappedRoute(route: String): String =
    if (route.startsWith(AlbumCardPrefix)) route.removePrefix(AlbumCardPrefix).substringAfter('/') else route
internal fun albumContentRoute(route: String): String = albumWrappedRoute(route).removePrefix(HomeLibraryAlbumPrefix)

/** One movable artwork node. The selected slot, the travelling layer and the
 * final detail slot are three possible parents, never three image copies. */
internal class AlbumArtworkLink(
    val slot: String,
    private val fallback: (@Composable (Modifier) -> Unit)? = null,
) {
    var slotBounds by mutableStateOf<Rect?>(null)
    var recommendationPhase: androidx.compose.runtime.MutableFloatState? = null
    private var ownerRoute by mutableStateOf<String?>(null)
    var returnedToSource by mutableStateOf(false)
        private set
    var thumbnailBitmap by mutableStateOf<Bitmap?>(null)
    var generatedPlaylist by mutableStateOf(false)
    var detailBitmap by mutableStateOf<Bitmap?>(null)
    var detailDark by mutableStateOf(false)
    var sourceDark by mutableStateOf(false)

    val belongsToSource: Boolean get() = ownerRoute == null
    fun belongsTo(route: String): Boolean = ownerRoute == route
    fun claim(route: String): Boolean {
        if (ownerRoute == route) return false
        ownerRoute = route
        returnedToSource = false
        return true
    }
    fun release(route: String): Boolean {
        if (ownerRoute != route) return false
        ownerRoute = null
        returnedToSource = true
        return true
    }

    private val movableArtwork = movableContentOf<Modifier, Bitmap?> { modifier, sourceBitmap ->
        val bitmap = detailBitmap ?: sourceBitmap ?: thumbnailBitmap
        val image = remember(bitmap) { bitmap?.asImageBitmap() }
        if (image != null) Image(image, null, modifier, contentScale = ContentScale.Crop)
        else if (fallback != null) fallback(modifier)
        else Image(painterResource(R.drawable.artwork_placeholder), null, modifier, contentScale = ContentScale.Crop)
    }

    @Composable
    fun content(modifier: Modifier, sourceBitmap: Bitmap?) {
        // A static placeholder has no bitmap/loading state worth migrating across
        // three parents. Exactly one owner still paints it at the same flight bounds.
        // Real and generated artwork retain the original movable image node.
        if (fallback != null && detailBitmap == null && sourceBitmap == null && thumbnailBitmap == null) {
            fallback(modifier)
        } else {
            movableArtwork(modifier, sourceBitmap)
        }
    }
}

internal class AlbumSceneCoordinates {
    var layout: LayoutCoordinates? = null
}

internal val LocalAlbumSceneCoordinates = compositionLocalOf<AlbumSceneCoordinates?> { null }

/** Measure source slots without the navigation scene's temporary transform. */
@Composable
internal fun AlbumArtworkScene(
    statusMaskRoute: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scene = remember { AlbumSceneCoordinates() }
    Box(modifier.fillMaxSize().onGloballyPositioned { scene.layout = it }) {
        CompositionLocalProvider(
            LocalAlbumSceneCoordinates provides scene,
            LocalStatusBarMaskRoute provides statusMaskRoute,
            content = content,
        )
    }
}

internal class AlbumOrigin(
    private val route: String,
    private val corner: Dp,
    private val motion: AlbumCardMotion?,
    private val artwork: AlbumArtworkLink,
) {
    private var thumbnail: LayoutCoordinates? = null

    fun open(action: (String) -> Unit) {
        val coords = thumbnail?.takeIf(LayoutCoordinates::isAttached)
        if (coords == null || motion == null) {
            action(route)
            return
        }
        val p = coords.localToWindow(Offset.Zero)
        val destination = albumCardRoute(route, UUID.randomUUID().toString())
        val end = coords.localToWindow(Offset(coords.size.width.toFloat(), coords.size.height.toFloat()))
        if (destination != route) motion.arm(destination, Rect(p, end), corner, artwork)
        action(destination)
    }

    /** Recommendations have a rectangular, live card origin instead of a square image. */
    @Composable
    fun recommendationAnchor(modifier: Modifier): Modifier {
        val scene = LocalAlbumSceneCoordinates.current
        return modifier.onGloballyPositioned { slot ->
            thumbnail = slot
            scene?.layout?.takeIf { it.isAttached && slot.isAttached }?.let { root ->
                val start = root.localPositionOf(slot, Offset.Zero)
                val end = root.localPositionOf(slot, Offset(slot.size.width.toFloat(), slot.size.height.toFloat()))
                if (start.x.isFinite() && start.y.isFinite() && end.x > start.x && end.y > start.y)
                    artwork.slotBounds = Rect(start, end)
            }
        }
    }

    fun recommendationPhase(style: HomeMixStyle): androidx.compose.runtime.MutableFloatState =
        artwork.recommendationPhase ?: androidx.compose.runtime.mutableFloatStateOf(style.ordinal * .51f)
            .also { artwork.recommendationPhase = it }

    val recommendationInDetail: Boolean get() = artwork.belongsTo(route)

    fun openRecommendation(action: () -> Unit) {
        val coords = thumbnail?.takeIf(LayoutCoordinates::isAttached)
        if (coords != null && motion != null) {
            val start = coords.localToWindow(Offset.Zero)
            val end = coords.localToWindow(Offset(coords.size.width.toFloat(), coords.size.height.toFloat()))
            motion.discardOrigin(route)
            motion.arm(route, Rect(start, end), corner, artwork)
        }
        action()
    }

    @Composable
    fun Artwork(song: DeviceSong, modifier: Modifier, pixels: Int) {
        val uri = remember(song.id, song.albumId, song.artworkStamp) { songArtworkUri(song) }
        Artwork(uri, modifier, pixels, sourceSong = song.takeIf { pixels >= 256 })
    }

    @Composable
    fun Artwork(uri: android.net.Uri?, modifier: Modifier, pixels: Int, generated: Bitmap? = null, sourceSong: DeviceSong? = null) {
        val context = LocalContext.current
        val loader = rememberListArtwork(context, uri, pixels)
        val load by loader
        var gridTarget by remember(sourceSong?.id) { mutableIntStateOf(0) }
        val original by rememberGridAlbumArtwork(context, sourceSong, gridTarget)
        val bitmap = generated ?: preferGridArtwork(original, load.bitmap, gridTarget)
        val dark = listArtworkOnDarkSurface()
        val shape = remember(corner) { RoundedCornerShape(corner) }
        SideEffect {
            if (artwork.generatedPlaylist != (generated != null)) {
                artwork.thumbnailBitmap = null
                artwork.detailBitmap = null
            }
            artwork.generatedPlaylist = generated != null
            if (bitmap != null) artwork.thumbnailBitmap = bitmap
            artwork.sourceDark = dark
        }
        val scene = LocalAlbumSceneCoordinates.current
        Box(modifier.onGloballyPositioned { slot ->
            if (sourceSong != null) gridTarget = gridArtworkDecodeSize(minOf(slot.size.width, slot.size.height))
            thumbnail = slot
            scene?.layout?.takeIf { it.isAttached && slot.isAttached }?.let { root ->
                val start = root.localPositionOf(slot, Offset.Zero)
                val end = root.localPositionOf(slot, Offset(slot.size.width.toFloat(), slot.size.height.toFloat()))
                val bounds = Rect(start, end)
                if (start.x.isFinite() && start.y.isFinite() && bounds.width > 0f && bounds.height > 0f) {
                    artwork.slotBounds = bounds
                }
            }
        }.clip(shape)) {
            if (artwork.belongsToSource) {
                val framed = Modifier.matchParentSize().listArtworkOutline(shape, dark)
                val retained = artwork.detailBitmap ?: artwork.thumbnailBitmap
                if (load == ArtworkLoad.Loading && retained == null && bitmap == null) Box(framed)
                // The image has just arrived from the detail scene; a loader
                // reattachment is not a new image and must not fade its pixels in.
                else artwork.content(if (bitmap != null && original == null && generated == null && !artwork.returnedToSource)
                    framed.then(loader.fade) else framed, bitmap)
            }
        }
    }
}

@Composable
internal fun rememberAlbumOrigin(
    route: String,
    corner: Dp = 6.dp,
    fallback: (@Composable (Modifier) -> Unit)? = null,
): AlbumOrigin {
    val motion = LocalAlbumCardMotion.current
    val slot = rememberSaveable(route) { UUID.randomUUID().toString() }
    val artwork = remember(slot, motion) { motion?.artworkForSlot(slot) ?: AlbumArtworkLink(slot, fallback) }
    return remember(route, corner, motion, artwork) { AlbumOrigin(route, corner, motion, artwork) }
}