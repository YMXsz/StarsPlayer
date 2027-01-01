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
    val hasCorruptedArtist get() = hasCorruptedArtistMetadata(artist) || hasCorruptedArtistMetadata(albumArtist)

    fun encode(): String = listOf(title, album, artist, albumArtist).joinToString("|", transform = ::encodeCatalogTag)

    // Fill only fields not returned by the first source. A song title cannot
    // stand in for an artist, and a sort alias cannot replace a real artist.
    fun fillMissing(other: CatalogTextTags?): CatalogTextTags = CatalogTextTags(
        title ?: other?.title, album ?: other?.album,
        preferDecodableArtist(artist, other?.artist),
        preferDecodableArtist(albumArtist, other?.albumArtist),
    )

    /** Keep valid primary artist tokens, even if a sibling token failed decoding. */
    fun withoutCorruptedArtists(authoritative: Boolean = false): CatalogTextTags = copy(
        artist = if (hasCorruptedArtistMetadata(artist)) artist?.let(::splitArtists)
            ?.let { if (it.isNotEmpty() || authoritative) it.joinToString("\u0000") else null } else artist,
        albumArtist = knownArtistMetadata(albumArtist),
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

private fun preferDecodableArtist(primary: String?, alternative: String?): String? =
    if (primary == null || hasCorruptedArtistMetadata(primary) &&
        knownArtistMetadata(alternative) != null) alternative else primary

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
    val corruptedArtist: Boolean = false,
) {
    // Missing indexed artists also require direct inspection, even when the
    // provider's title looks plausible and its file timestamps match.
    val missingTitle get() = knownMusicMetadata(indexed.title) == null
    val missingArtist get() = indexed.artists.none { knownArtistMetadata(it) != null }
    val hasCorruptedArtist get() = corruptedArtist || indexed.artists.any(::hasCorruptedArtistMetadata) ||
        hasCorruptedArtistMetadata(indexed.albumArtist)
    val possibleFolderAlbum get() = isPossibleFolderAlbum(indexed.album, stamp.path)
    val needsImmediateRead: Boolean get() = stamp.indexedFileChanged || ambiguousTitle || ambiguousAlbum ||
        missingTitle || missingArtist || hasCorruptedArtist || possibleFolderAlbum

    fun display(tags: CatalogTextTags?, labels: MissingMusicLabels): DeviceSong {
        // An explicit embedded title/album wins over even a non-empty MediaStore value.
        // A successful read without a tag only suppresses the ambiguous index fallback,
        // preserving existing behavior for unsupported or genuinely untitled files.
        val title = tags?.title?.trim()?.takeIf(String::isNotBlank)
            ?: if (tags != null && ambiguousTitle) "" else indexed.title
        val album = tags?.album?.trim()?.takeIf(String::isNotBlank)
            ?: if (tags?.album != null || tags != null && ambiguousAlbum && !possibleFolderAlbum) "" else indexed.album
        val artists = tags?.artist?.let(::splitArtists) ?: cleanArtistNames(indexed.artists)
        val albumArtist = knownArtistMetadata(tags?.albumArtist) ?: knownArtistMetadata(indexed.albumArtist).orEmpty()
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

    private fun fingerprint(row: PendingCatalogMetadata): String? = row.stamp.fingerprint(version)?.let {
        // Revalidate only rows at risk of an invented folder album; ordinary
        // cached records retain their existing fingerprint and startup cost.
        it + "artist-primary-v1:" + if (row.possibleFolderAlbum) "folder-album-v1:" else ""
    }

    fun cached(row: PendingCatalogMetadata): CatalogTextTags? {
        val fingerprint = fingerprint(row) ?: return null
        val old = cached[row.indexed.id.toString()] as? String ?: return null
        if (!old.startsWith(fingerprint)) return null
        return CatalogTextTags.decode(old.removePrefix(fingerprint))?.takeUnless { it.hasCorruptedArtist }
    }

    fun read(row: PendingCatalogMetadata): CatalogTextTags? {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, row.indexed.id)
        // Open bounded metadata headers before Android's synthesized artist
        // field. An explicit empty primary artist is authoritative evidence.
        fun readFromPath(): CatalogTextTags? = row.stamp.path?.let {
            runCatching { File(it).inputStream().use { file -> readEmbeddedCatalogTags(file.channel) } }.getOrNull()
        }
        fun readFromUri(): CatalogTextTags? = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.let {
                ParcelFileDescriptor.AutoCloseInputStream(it).use { file -> readEmbeddedCatalogTags(file.channel) }
            }
        }.getOrNull()
        val direct = readFromPath()?.withoutCorruptedArtists(authoritative = true)
        val sourceTags = (if (direct == null || direct.artist == null) {
            val alternate = readFromUri()?.withoutCorruptedArtists(authoritative = true)
            direct?.fillMissing(alternate) ?: alternate
        } else direct)?.takeIf { it.hasTags || it.artist != null || it.album != null }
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
        val needRetriever = sourceTags == null || sourceTags.artist == null ||
            sourceTags.title == null || sourceTags.album == null
        val pathTags = if (needRetriever) row.stamp.path?.let { runCatching { readTags(true) }.getOrNull() } else null
        fun needsFallback(tags: CatalogTextTags?) = tags == null ||
            tags.title == null || isPossibleFilenameTitle(tags.title, row.filename) ||
            tags.hasCorruptedArtist ||
            (row.possibleFolderAlbum && (tags.album == null || isPossibleFolderAlbum(tags.album, row.stamp.path))) ||
            (tags.artist == null && row.missingArtist) ||
            (tags.album == null && (row.ambiguousAlbum || knownMusicMetadata(row.indexed.album) == null))
        val uriTags = if (needRetriever && needsFallback(pathTags)) runCatching { readTags(false) }.getOrNull() else null
        val retrieverTags = pathTags?.fillMissing(uriTags)?.let { merged ->
            // A plausible filename title from one vendor endpoint must not
            // hide an explicit non-filename title returned by the other.
            if (isPossibleFilenameTitle(merged.title, row.filename) &&
                uriTags?.title != null && !isPossibleFilenameTitle(uriTags.title, row.filename))
                merged.copy(title = uriTags.title)
            else merged
        } ?: uriTags
        val tags = (sourceTags?.fillMissing(retrieverTags)
            ?: retrieverTags ?: return null).withoutCorruptedArtists()
        fingerprint(row)?.let { fingerprint ->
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
