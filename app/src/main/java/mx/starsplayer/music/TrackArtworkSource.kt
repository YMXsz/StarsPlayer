package mx.starsplayer.music

import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.InputStream

internal data class TrackArtworkIdentity(
    val songId: Long, val fallbackAlbumId: Long?, val dateAdded: Long, val stamp: String,
)

internal fun trackArtworkIdentity(song: DeviceSong): TrackArtworkIdentity =
    TrackArtworkIdentity(song.id, song.albumId.takeIf { it > 0 && !song.albumTitleMissing },
        song.dateAdded, song.artworkStamp)

internal const val TrackArtworkAuthority = "starsplayer.artwork"

internal fun songArtworkUri(song: DeviceSong): Uri? {
    val identity = trackArtworkIdentity(song)
    if (identity.songId <= 0L) return identity.fallbackAlbumId?.let(::albumArtworkUri)
    return Uri.Builder().scheme("stars").authority(TrackArtworkAuthority)
        .appendPath(identity.songId.toString())
        .appendQueryParameter("album", identity.fallbackAlbumId?.toString().orEmpty())
        .appendQueryParameter("added", identity.dateAdded.toString())
        .appendQueryParameter("stamp", identity.stamp)
        .build()
}

internal fun Uri.trackArtworkId(): Long? =
    if (authority == TrackArtworkAuthority) lastPathSegment?.toLongOrNull()?.takeIf { it > 0 } else null

internal fun Uri.trackArtworkFallbackAlbumId(): Long? =
    if (authority == TrackArtworkAuthority) getQueryParameter("album")?.toLongOrNull()?.takeIf { it > 0 } else null

/** Recognized FLAC, including a confirmed absence of a picture. A null result
 * means use the standard Android metadata retriever for another/invalid format. */
internal data class FlacArtwork(val picture: ByteArray?)

private fun DataInputStream.skipMetadata(length: Int) {
    var remaining = length
    while (remaining > 0) {
        val skipped = skipBytes(remaining)
        if (skipped > 0) remaining -= skipped
        else { readByte(); remaining-- }
    }
}

private fun parseFlacPicture(bytes: ByteArray): Pair<Int, ByteArray>? = runCatching {
    DataInputStream(ByteArrayInputStream(bytes)).use { picture ->
        val kind = picture.readInt()
        val mimeLength = picture.readInt()
        if (mimeLength < 0 || mimeLength > picture.available()) return@use null
        val mime = ByteArray(mimeLength).also(picture::readFully).toString(Charsets.US_ASCII)
        if (mime == "-->") return@use null
        val descriptionLength = picture.readInt()
        if (descriptionLength < 0 || descriptionLength > picture.available()) return@use null
        picture.skipMetadata(descriptionLength)
        // Advisory dimensions can be zero; the JPEG/PNG itself supplies bounds.
        picture.skipMetadata(16)
        val length = picture.readInt()
        if (length <= 0 || length > picture.available()) return@use null
        kind to ByteArray(length).also(picture::readFully)
    }
}.getOrNull()

/** Read FLAC metadata only, without opening a codec or decoding audio frames.
 * Each block is limited by FLAC's 24-bit metadata length. Prefer front cover. */
internal fun readFlacArtwork(input: InputStream): FlacArtwork? = runCatching {
    val data = DataInputStream(input)
    val signature = ByteArray(4).also(data::readFully)
    if (!signature.contentEquals(byteArrayOf(0x66, 0x4c, 0x61, 0x43))) return@runCatching null
    var secondary: ByteArray? = null
    do {
        val header = data.readUnsignedByte()
        val length = (data.readUnsignedByte() shl 16) or
            (data.readUnsignedByte() shl 8) or data.readUnsignedByte()
        if ((header and 0x7f) == 6) {
            val block = ByteArray(length).also(data::readFully)
            parseFlacPicture(block)?.let { (kind, image) ->
                if (kind == 3) return@runCatching FlacArtwork(image)
                if (secondary == null) secondary = image
            }
        } else data.skipMetadata(length)
    } while ((header and 0x80) == 0)
    FlacArtwork(secondary)
}.getOrNull()
