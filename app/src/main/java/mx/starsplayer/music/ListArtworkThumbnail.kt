package mx.starsplayer.music

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

@Composable
internal fun ArtworkImage(bitmap: Bitmap?, description: String?, modifier: Modifier) {
    if (bitmap != null) {
        Image(remember(bitmap) { bitmap.asImageBitmap() }, description, modifier, contentScale = ContentScale.Crop)
    } else {
        Image(painterResource(R.drawable.artwork_placeholder), description, modifier)
    }
}

private val defaultMissingArtwork: @Composable BoxScope.() -> Unit = {
    ArtworkImage(null, null, Modifier.fillMaxSize())
}

/** The outline stays put while the decoded bitmap fades in. Confirmed misses use the caller's existing placeholder. */
@Composable
internal fun ListArtworkThumbnail(
    uri: Uri?,
    modifier: Modifier,
    corner: Dp,
    pixels: Int = SharedListThumbnailSize,
    darkOutline: Boolean = listArtworkOnDarkSurface(),
    missingBackground: Color = Color.Unspecified,
    gridSong: DeviceSong? = null,
    missing: @Composable BoxScope.() -> Unit = defaultMissingArtwork,
) {
    val context = LocalContext.current
    val loader = rememberListArtwork(context, uri, pixels)
    val artwork by loader
    var gridTarget by remember(gridSong?.id) { mutableIntStateOf(0) }
    val original by rememberGridAlbumArtwork(context, gridSong, gridTarget)
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val measured = if (gridSong == null) modifier else modifier.onSizeChanged {
        gridTarget = gridArtworkDecodeSize(minOf(it.width, it.height))
    }
    val frame = measured.clip(shape).listArtworkOutline(shape, darkOutline)
    Box(
        if (artwork == ArtworkLoad.Missing && missingBackground != Color.Unspecified) frame.background(missingBackground) else frame,
        contentAlignment = Alignment.Center,
    ) {
        val sharp = preferGridArtwork(original, artwork.bitmap, gridTarget)
        if (sharp != null) ArtworkImage(sharp, null, Modifier.fillMaxSize().then(if (original == null) loader.fade else Modifier))
        else if (artwork == ArtworkLoad.Missing) missing()
    }
}

@Composable
internal fun SongThumbnail(
    albumId: Long,
    modifier: Modifier,
    corner: Dp,
    darkOutline: Boolean = listArtworkOnDarkSurface(),
    missingBackground: Color = Color.Unspecified,
    gridSong: DeviceSong? = null,
    missing: @Composable BoxScope.() -> Unit = defaultMissingArtwork,
) {
    val uri = remember(albumId) { albumArtworkUri(albumId) }
    ListArtworkThumbnail(uri, modifier, corner, darkOutline = darkOutline, missingBackground = missingBackground, gridSong = gridSong, missing = missing)
}

@Composable
internal fun SongThumbnail(
    song: DeviceSong,
    modifier: Modifier,
    corner: Dp,
    darkOutline: Boolean = listArtworkOnDarkSurface(),
    missingBackground: Color = Color.Unspecified,
    gridSong: DeviceSong? = null,
    missing: @Composable BoxScope.() -> Unit = defaultMissingArtwork,
) {
    val uri = remember(song.id, song.albumId, song.albumTitleMissing, song.dateAdded, song.artworkStamp) { songArtworkUri(song) }
    ListArtworkThumbnail(uri, modifier, corner, darkOutline = darkOutline, missingBackground = missingBackground,
        gridSong = gridSong, missing = missing)
}
