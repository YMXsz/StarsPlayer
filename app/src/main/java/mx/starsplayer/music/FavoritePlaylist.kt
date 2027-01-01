package mx.starsplayer.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon

internal const val FavoriteSongsPlaylistRoute = "favoriteSongsPlaylist"
internal fun isFavoriteSongsPlaylistRoute(route: String) = albumContentRoute(route) == FavoriteSongsPlaylistRoute

/** The system playlist has no independent song store; it survives removing the last favorite. */
internal data class FavoritePlaylistTimes(val created: Long = 0L, val updated: Long = 0L) {
    fun changed(hasSongs: Boolean, now: Long): FavoritePlaylistTimes =
        if (created == 0L && !hasSongs) this
        else FavoritePlaylistTimes(if (created == 0L) now else created, now)

    companion object {
        fun restore(created: Long, updated: Long, hasSongs: Boolean, now: Long): FavoritePlaylistTimes =
            if (created > 0) FavoritePlaylistTimes(created, updated.coerceAtLeast(created))
            else if (hasSongs) FavoritePlaylistTimes(now, now) else FavoritePlaylistTimes()
    }
}

internal fun favoritePlaylistGround(dark: Boolean) =
    if (dark) Color(0xff202124) else Color(0xffeceef0)

@Composable
internal fun FavoritePlaylistCover(modifier: Modifier, tile: Boolean) {
    val dark = GlasmioTheme.colors.isDark
    val shape = RoundedCornerShape(6.dp)
    val cover = if (tile) modifier.clip(shape).background(favoritePlaylistGround(dark))
        .listArtworkOutline(shape, listArtworkOnDarkSurface()) else modifier
    BoxWithConstraints(cover, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        // Keep the existing SF star silhouette, but tint its alpha in the display's
        // wide-gamut color space instead of letting the symbol's sRGB renderer clip red.
        val packedColor = remember(tile) {
            android.graphics.Color.pack(
                if (tile) .91f else 1f, if (tile) .20f else .075f, if (tile) .26f else .23f, 1f,
                android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.DISPLAY_P3))
        }
        val placement = if (tile) Modifier else Modifier.offset(y = -side * .15f)
        SfIcon("star.fill", null, modifier = placement.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        }.drawWithContent {
            drawContent()
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawColor(packedColor, android.graphics.BlendMode.SRC_IN)
            }
        }, size = side * if (tile) .58f else .72f, tint = Color.White)
    }
}

/** Measured against the unobstructed Apple Music recording at 30 fps.
 * The fill changes at rest size immediately, then performs a single damped bounce.
 * Removing a favorite changes the outline immediately, without a second bounce. */
internal object FavoriteStarMotion {
    const val LiftStartMillis = 70
    const val PeakScale = 1.23f
    const val PeakMillis = 220
    const val PeakEndMillis = 250
    const val ReboundScale = .88f
    const val ReboundMillis = 445
    const val SelectTotalMillis = 700

    private val smooth = CubicBezierEasing(.42f, 0f, .58f, 1f)
    fun selectionSpec() = keyframes<Float> {
        durationMillis = SelectTotalMillis
        1f at 0
        1f at LiftStartMillis using smooth
        PeakScale at PeakMillis
        PeakScale at PeakEndMillis using smooth
        ReboundScale at ReboundMillis using smooth
        1f at SelectTotalMillis
    }
}

/** The hit target and tint stay unchanged; only the glyph scales. Switching songs
 * or restoring a previously liked track never replays the selection feedback. */
@Composable
internal fun AnimatedFavoriteStar(identity: Any?, liked: Boolean, description: String, tint: Color, size: Dp) {
    val scale = remember(identity) { Animatable(1f) }
    var previousLiked by remember(identity) { mutableStateOf(liked) }

    LaunchedEffect(identity, liked) {
        val changed = previousLiked != liked
        previousLiked = liked
        scale.snapTo(1f)
        if (changed && liked) {
            scale.animateTo(1f, FavoriteStarMotion.selectionSpec())
        }
    }
    androidx.compose.foundation.layout.Box(Modifier.size(size).graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }, contentAlignment = Alignment.Center) {
        // Keep both AMLL glyphs ready so the fill/outline changes without
        // a blank frame on first selection, and only the selected glyph is drawn.
        AmllPlaybackIcon("star", description.takeUnless { liked }, tint = tint, size = size, weight = FontWeight.Bold,
            modifier = Modifier.drawWithContent { if (!liked) drawContent() })
        AmllPlaybackIcon("star.fill", description.takeIf { liked }, tint = tint, size = size, weight = FontWeight.Bold,
            modifier = Modifier.drawWithContent { if (liked) drawContent() })
    }
}
internal fun favoritePlaylistDividerColor(dark: Boolean) = if (dark) Color(0xff45464a) else Color(0xffc7c9cc)