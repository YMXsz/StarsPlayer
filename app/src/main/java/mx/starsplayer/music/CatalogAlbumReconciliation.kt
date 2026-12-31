package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.security.MessageDigest
import java.util.Locale

internal data class CatalogAlbumEvidence(
    val title: String?,
    val albumArtist: String?,
    val releaseId: Long?,
)

private fun normalizedAlbumTag(value: String?) =
    knownMusicMetadata(value)?.lowercase(Locale.ROOT)

private data class AlbumCandidate(val title: String, val artist: String, val year: Int)
private fun albumCandidate(song: DeviceSong): AlbumCandidate? {
    if (song.albumTitleMissing || song.albumId <= 0 || song.albumTrack <= 0 || song.year <= 0) return null
    return AlbumCandidate(normalizedAlbumTag(song.album) ?: return null,
        normalizedAlbumTag(song.albumArtist) ?: return null, song.year)
}

private fun trackSlot(raw: Int): Pair<Int, Int> =
    (if (raw >= 1000) raw / 1000 else 1) to (raw % 1000)

/**
 * Provider rows may split a release when its metadata has been edited. The real
 * release tag, or exact art+directory+continuous track numbers, must confirm a
 * merge. No title suffix stripping, guessed artist, or changes to track identity.
 */
internal fun reconcileCatalogAlbumIds(
    songs: List<DeviceSong>,
    evidence: (DeviceSong) -> CatalogAlbumEvidence?,
    directory: (DeviceSong) -> String?,
    coverDigest: (DeviceSong) -> String?,
): List<DeviceSong> {
    val byProvider = songs.groupBy(DeviceSong::albumId)
    val replacements = HashMap<Long, DeviceSong>()
    val candidates = songs.mapNotNull { song -> albumCandidate(song)?.let { it to song } }
        .groupBy({ it.first }, { it.second })
    for ((key, tracks) in candidates) {
        val providerGroups = tracks.groupBy(DeviceSong::albumId).values.filter { group ->
            // Never reuse a physical provider ID that also names another album.
            group.size == byProvider[group.first().albumId]?.size
        }
        if (providerGroups.size < 2) continue
        val verified = providerGroups.mapNotNull { group ->
            val values = group.map { evidence(it) ?: return@mapNotNull null }
            if (values.any { normalizedAlbumTag(it.title) != key.title ||
                    normalizedAlbumTag(it.albumArtist) != key.artist }) return@mapNotNull null
            val releases = values.map(CatalogAlbumEvidence::releaseId).distinct()
            if (releases.size != 1) return@mapNotNull null
            releases.single() to group
        }
        fun merge(groups: List<List<DeviceSong>>, requireContinuous: Boolean) {
            if (groups.size < 2) return
            val all = groups.flatten()
            val slots = all.map { trackSlot(it.albumTrack) }
            if (slots.any { it.second == 0 } || slots.distinct().size != slots.size) return
            if (requireContinuous && slots.groupBy({ it.first }, { it.second }).values.any {
                    it.sorted() != (1..it.size).toList() }) return
            // Keep the established larger album row; ties are deterministic.
            val canonicalGroup = groups.sortedWith(compareByDescending<List<DeviceSong>> { it.size }
                .thenBy { it.first().albumId }).first()
            val canonicalId = canonicalGroup.first().albumId
            val artworkTrack = canonicalGroup.minWith(compareBy<DeviceSong> { it.albumTrack }.thenBy { it.id }).id
            val aliases = groups.map { it.first().albumId }.toSet()
            all.forEach { song ->
                replacements[song.id] = song.copy(albumId = canonicalId,
                    albumRouteAliases = aliases, albumArtworkTrackId = artworkTrack)
            }
        }
        verified.filter { it.first != null }.groupBy({ it.first }, { it.second }).values.forEach {
            merge(it, requireContinuous = false)
        }
        // With no asserted release ID, require the same exact directory and
        // embedded cover digest. Only representative files in duplicate groups
        // need their picture read; ordinary albums never pay this cost.
        val unnumbered = verified.filter { it.first == null }.mapNotNull { (_, group) ->
            val directories = group.map(directory).distinct()
            val folder = directories.singleOrNull() ?: return@mapNotNull null
            folder to group
        }.groupBy({ it.first }, { it.second })
        for (groups in unnumbered.values) {
            if (groups.size < 2) continue
            groups.mapNotNull { group ->
                val representative = group.minWith(compareBy<DeviceSong> { it.albumTrack }.thenBy { it.id })
                coverDigest(representative)?.let { it to group }
            }.groupBy({ it.first }, { it.second }).values.forEach { merge(it, requireContinuous = true) }
        }
    }
    return if (replacements.isEmpty()) songs else songs.map { replacements[it.id] ?: it }
}

internal fun catalogAlbumRouteAliases(songs: List<DeviceSong>): Map<String, String> = buildMap {
    for (song in songs) for (alias in song.albumRouteAliases) {
        val old = "hubAlbum:album:$alias"
        val canonical = song.hubAlbumRoute()
        if (old != canonical) put(old, canonical)
    }
}

/** Read/cache only duplicate-release candidates, using the same file-stamp
 * invalidation as the display tag cache. All work happens on the catalog IO pass. */
internal class CatalogAlbumReconciler(private val context: Context) {
    private val stamps = HashMap<Long, CatalogMetadataStamp>()
    private val tags = HashMap<Long, CatalogAlbumEvidence?>()
    private val covers = HashMap<Long, String?>()
    private val preferences = context.getSharedPreferences("catalog_album_identity_v1", Context.MODE_PRIVATE)
    private val editor = preferences.edit()
    private val version = runCatching { MediaStore.getVersion(context) }.getOrDefault("")

    fun register(id: Long, stamp: CatalogMetadataStamp) { stamps[id] = stamp }
    private fun fingerprint(id: Long) = stamps[id]?.fingerprint(version)
    private fun uri(id: Long) = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    private fun identity(song: DeviceSong): CatalogAlbumEvidence? = tags.getOrPut(song.id) {
        val prefix = fingerprint(song.id)
        val key = "identity:" + song.id
        val cached = prefix?.let { preferences.getString(key, null)?.takeIf { value -> value.startsWith(it) } }
            ?.removePrefix(prefix.orEmpty())?.let { CatalogTextTags.decode(it) }
        if (cached != null) return@getOrPut CatalogAlbumEvidence(cached.title, cached.album, cached.artist?.toLongOrNull())
        val path = stamps[song.id]?.path
        val fromFile = path?.let {
            runCatching { File(it).inputStream().use { file -> readEmbeddedAlbumEvidence(file.channel) } }.getOrNull()
        }?.takeIf { knownMusicMetadata(it.title) != null && knownMusicMetadata(it.albumArtist) != null }
        val result = fromFile ?: runCatching {
            context.contentResolver.openFileDescriptor(uri(song.id), "r")?.let {
                ParcelFileDescriptor.AutoCloseInputStream(it).use { file -> readEmbeddedAlbumEvidence(file.channel) }
            }
        }.getOrNull()?.takeIf { knownMusicMetadata(it.title) != null && knownMusicMetadata(it.albumArtist) != null }
        if (prefix != null && result != null) editor.putString(key, prefix +
            CatalogTextTags(result.title, result.albumArtist, result.releaseId?.toString()).encode())
        result
    }

    private fun digest(song: DeviceSong): String? = covers.getOrPut(song.id) {
        val prefix = fingerprint(song.id)
        val key = "cover:" + song.id
        prefix?.let { preferences.getString(key, null)?.takeIf { value -> value.startsWith(it) } }
            ?.removePrefix(prefix.orEmpty())?.let { return@getOrPut it }
        fun hash(usePath: Boolean): String? = runCatching {
            MediaMetadataRetriever().use {
                if (usePath) it.setDataSource(checkNotNull(stamps[song.id]?.path))
                else it.setDataSource(context, uri(song.id))
                it.embeddedPicture?.takeIf { bytes -> bytes.size in 1..(24 * 1024 * 1024) }?.let { bytes ->
                    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { b -> "%02x".format(b) }
                }
            }
        }.getOrNull()
        val result = if (stamps[song.id]?.path != null) hash(true) ?: hash(false) else hash(false)
        if (prefix != null && result != null) editor.putString(key, prefix + result)
        result
    }

    fun reconcile(songs: List<DeviceSong>): List<DeviceSong> {
        val result = reconcileCatalogAlbumIds(songs, ::identity,
            { song -> stamps[song.id]?.path?.let { File(it).parent } }, ::digest)
        editor.apply()
        return result
    }
}
