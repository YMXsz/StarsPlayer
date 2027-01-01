package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.util.Base64

/** The provider generation alone cannot identify edits that the media scanner hasn't seen yet. */
internal data class CatalogMetadataStamp(
    val providerModified: Long,
    val providerSize: Long,
    val generation: Long,
    val path: String?,
    val fileModified: Long,
    val fileSize: Long,
) {
    val indexedFileChanged: Boolean
        get() = (fileModified > 0L && providerModified > 0L &&
            fileModified / 1000L != providerModified) ||
            (fileSize > 0L && providerSize > 0L && fileSize != providerSize)

    fun fingerprint(version: String): String? {
        if (version.isBlank() || !(providerModified > 0L && providerSize > 0L && generation > 0L ||
                fileModified > 0L && fileSize > 0L)) return null
        return listOf(version, providerModified, providerSize, generation, fileModified, fileSize, encodeCatalogTag(path)).joinToString(":") + ":"
    }

    companion object {
        fun read(path: String?, modified: Long, size: Long, generation: Long): CatalogMetadataStamp {
            val file = path?.let(::File)
            val stat = file?.let {
                runCatching { it.lastModified() to it.length() }.getOrNull()
            }
            return CatalogMetadataStamp(modified, size, generation, path, stat?.first ?: 0L, stat?.second ?: 0L)
        }
    }
}

internal data class CatalogTextTags(
    val title: String?,
    val album: String?,
    val artist: String? = null,
    val albumArtist: String? = null,
) {
    val hasTags get() = listOf(title, album, artist, albumArtist).any { !it.isNullOrBlank() }

    fun encode(): String = listOf(title, album, artist, albumArtist).joinToString("|", transform = ::encodeCatalogTag)

    // Fill only fields not returned by the first source. A song title cannot
    // stand in for an artist, and a sort alias cannot replace a real artist.
    fun fillMissing(other: CatalogTextTags?): CatalogTextTags = CatalogTextTags(
        title ?: other?.title, album ?: other?.album, artist ?: other?.artist,
        albumArtist ?: other?.albumArtist,
    )


    companion object {
        fun decode(value: String): CatalogTextTags? = runCatching {
            val parts = value.split('|')
            if (parts.size != 4) null else
            CatalogTextTags(decodeCatalogTag(parts[0]), decodeCatalogTag(parts[1]),
                decodeCatalogTag(parts[2]), decodeCatalogTag(parts[3]))
        }.getOrNull()
    }
}

private fun encodeCatalogTag(value: String?): String =
    value?.let { Base64.getEncoder().encodeToString(it.toByteArray(Charsets.UTF_8)) } ?: "~"

private fun decodeCatalogTag(value: String): String? =
    if (value == "~") null else String(Base64.getDecoder().decode(value), Charsets.UTF_8)

internal data class PendingCatalogMetadata(
    val indexed: DeviceSong,
    val filename: String?,
    val stamp: CatalogMetadataStamp,
    val ambiguousTitle: Boolean,
    val ambiguousAlbum: Boolean,
) {
    // Missing indexed artists also require direct inspection, even when the
    // provider's title looks plausible and its file timestamps match.
    val missingTitle get() = knownMusicMetadata(indexed.title) == null
    val missingArtist get() = indexed.artists.none { knownMusicMetadata(it) != null }
    val needsImmediateRead: Boolean get() = stamp.indexedFileChanged || ambiguousTitle || ambiguousAlbum ||
        missingTitle || missingArtist

    fun display(tags: CatalogTextTags?, labels: MissingMusicLabels): DeviceSong {
        // An explicit embedded title/album wins over even a non-empty MediaStore value.
        // A successful read without a tag only suppresses the ambiguous index fallback,
        // preserving existing behavior for unsupported or genuinely untitled files.
        val title = tags?.title?.trim()?.takeIf(String::isNotBlank)
            ?: if (tags != null && ambiguousTitle) "" else indexed.title
        val album = tags?.album?.trim()?.takeIf(String::isNotBlank)
            ?: if (tags != null && ambiguousAlbum) "" else indexed.album
        val artists = tags?.artist?.let(::splitArtists)?.takeIf { it.isNotEmpty() } ?: indexed.artists
        val albumArtist = tags?.albumArtist?.trim()?.takeIf(String::isNotBlank) ?: indexed.albumArtist
        return indexed.copy(title = title, album = album, artists = artists, albumArtist = albumArtist,
            isCompilation = indexed.isCompilation || isCompilationAlbumArtist(albumArtist)).withDisplayMetadata(labels)
    }
}

/** Cache only display tags, not artwork or audio. A read failure is never cached. */
internal class CatalogMetadataTagCache(private val context: Context) {
    private val preferences = context.getSharedPreferences("catalog_display_tags_v2", Context.MODE_PRIVATE)
    private val cached = preferences.all
    private val editor = preferences.edit()
    private val version = runCatching { MediaStore.getVersion(context) }.getOrDefault("")

    fun cached(row: PendingCatalogMetadata): CatalogTextTags? {
        val fingerprint = row.stamp.fingerprint(version) ?: return null
        val old = cached[row.indexed.id.toString()] as? String ?: return null
        if (!old.startsWith(fingerprint)) return null
        return CatalogTextTags.decode(old.removePrefix(fingerprint))
    }

    fun read(row: PendingCatalogMetadata): CatalogTextTags? {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, row.indexed.id)
        fun readTags(usePath: Boolean): CatalogTextTags = MediaMetadataRetriever().use { retriever ->
            if (usePath) retriever.setDataSource(checkNotNull(row.stamp.path))
            else retriever.setDataSource(context, uri)
            CatalogTextTags(
                knownMusicMetadata(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)),
                knownMusicMetadata(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)),
                knownMusicMetadata(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)),
                knownMusicMetadata(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)),
            )
        }
        // Path and URI can behave differently under vendor media services. An
        // open that succeeds but returns incomplete tags is not a reliable final
        // answer. Prefer the actual embedded fields over MediaStore placeholders.
        val pathTags = row.stamp.path?.let { runCatching { readTags(true) }.getOrNull() }
        fun needsFallback(tags: CatalogTextTags?) = tags == null ||
            tags.title == null || isPossibleFilenameTitle(tags.title, row.filename) ||
            (tags.artist == null && row.missingArtist) ||
            (tags.album == null && (row.ambiguousAlbum || knownMusicMetadata(row.indexed.album) == null))
        val uriTags = if (needsFallback(pathTags)) runCatching { readTags(false) }.getOrNull() else null
        val retrieverTags = pathTags?.fillMissing(uriTags)?.let { merged ->
            // A plausible filename title from one vendor endpoint must not
            // hide an explicit non-filename title returned by the other.
            if (isPossibleFilenameTitle(merged.title, row.filename) &&
                uriTags?.title != null && !isPossibleFilenameTitle(uriTags.title, row.filename))
                merged.copy(title = uriTags.title)
            else merged
        } ?: uriTags
        val sourceTags = if (needsFallback(retrieverTags)) {
            // The same header-only parser used for song credits can read
            // FLAC/Vorbis, ID3, MP4 and WAV tags directly without the decoder.
            fun readFromPath(): CatalogTextTags? = row.stamp.path?.let {
                runCatching { File(it).inputStream().use { file -> readEmbeddedCatalogTags(file.channel) } }.getOrNull()
            }
            fun readFromUri(): CatalogTextTags? = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.let {
                    ParcelFileDescriptor.AutoCloseInputStream(it).use { file -> readEmbeddedCatalogTags(file.channel) }
                }
            }.getOrNull()
            val direct = readFromPath()
            if (direct == null) readFromUri()
            else if (needsFallback(direct)) direct.fillMissing(readFromUri()) else direct
        } else null
        val tags = sourceTags?.takeIf(CatalogTextTags::hasTags)?.fillMissing(retrieverTags)
            ?: retrieverTags ?: return null
        row.stamp.fingerprint(version)?.let { fingerprint ->
            editor.putString(row.indexed.id.toString(), fingerprint + tags.encode())
        }
        return tags
    }

    fun finish(ids: Set<Long>) {
        cached.keys.forEach { key -> if (key.toLongOrNull() !in ids) editor.remove(key) }
        editor.apply()
    }
}

/** A reliable provider row may still need optional header validation. Keep its
 * already resolved display tags when only an embedded compilation check is due. */
internal data class PendingCatalogVerification(
    val row: PendingCatalogMetadata,
    val displayTags: Boolean,
    val compilation: CatalogCompilationRequest?,
) {
    fun apply(initial: DeviceSong, tags: CatalogTextTags?, embeddedCompilation: Boolean?,
        labels: MissingMusicLabels): DeviceSong {
        val displayed = if (displayTags && tags != null) row.display(tags, labels) else initial
        return if (embeddedCompilation == true && !displayed.isCompilation)
            displayed.copy(isCompilation = true) else displayed
    }
}

internal data class CatalogMetadataSnapshot(
    val songs: List<DeviceSong>,
    val pending: List<PendingCatalogVerification>,
    val tags: CatalogMetadataTagCache,
    val albums: CatalogAlbumReconciler,
    val compilations: CompilationTagCache,
)
