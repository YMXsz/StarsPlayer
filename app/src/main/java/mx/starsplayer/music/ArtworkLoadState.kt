package mx.starsplayer.music

import android.graphics.Bitmap

internal const val SharedListThumbnailSize = 176

internal fun listArtworkDecodeSize(requested: Int): Int =
    if (requested in 1..SharedListThumbnailSize) SharedListThumbnailSize else requested

/** Pending and confirmed missing are deliberately different visual states. */
internal sealed interface ArtworkLoad {
    val bitmap: Bitmap? get() = null
    data object Loading : ArtworkLoad
    data object Missing : ArtworkLoad
    data class Ready(override val bitmap: Bitmap) : ArtworkLoad
}

internal fun initialArtworkLoad(requested: Boolean, cached: Bitmap?): ArtworkLoad =
    if (cached != null) ArtworkLoad.Ready(cached) else if (requested) ArtworkLoad.Loading else ArtworkLoad.Missing
