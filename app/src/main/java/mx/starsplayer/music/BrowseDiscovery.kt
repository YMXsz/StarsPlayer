package mx.starsplayer.music

import java.util.Locale
import java.security.MessageDigest
import java.util.Base64

internal const val BrowseUpdateLimit = 15

internal enum class DiscoveryKind { Album, SmartPlaylist, LocalPlaylist }

internal data class DiscoveryEntry(
    val route: String,
    val title: String,
    val titleRes: Int? = null,
    val subtitle: String = "",
    val kind: DiscoveryKind,
    val tracks: List<DeviceSong>,
    val sourceTime: Long,
    val artistRoute: String? = null,
    val cover: String? = null,
    val created: Long = 0L,
    val updatedAt: Long = sourceTime,
    val isNew: Boolean = true,
    val artworkTemplate: PlaylistCoverTemplate? = null,
)

internal data class DiscoveryLedgerEntry(val signature: String, val updatedAt: Long, val isNew: Boolean)
internal data class BrowseDiscovery(val latest: List<DiscoveryEntry>, val ledger: Map<String, DiscoveryLedgerEntry>) {
    companion object { val Empty = BrowseDiscovery(emptyList(), emptyMap()) }
}

// MediaStore DATE_ADDED is seconds; imported library timestamps are milliseconds.
internal fun discoveryTrackTime(song: DeviceSong, libraryAdded: Map<Long, Long>): Long {
    val mediaTime = if (song.dateAdded in 1..9_999_999_999L) song.dateAdded * 1000 else song.dateAdded.coerceAtLeast(0)
    return maxOf(mediaTime, libraryAdded[song.id] ?: 0L)
}

private fun discoverySignature(entry: DiscoveryEntry): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fun part(value: String) { digest.update(value.toByteArray(Charsets.UTF_8)); digest.update(0.toByte()) }
    part(entry.title); part(entry.subtitle); part(entry.cover.orEmpty()); part(entry.artistRoute.orEmpty())
    val tracks = if (entry.kind == DiscoveryKind.LocalPlaylist) entry.tracks else entry.tracks.sortedBy(DeviceSong::id)
    tracks.forEach { song ->
        part(song.id.toString())
        if (entry.kind == DiscoveryKind.Album) {
            part(song.title); part(song.artist); part(song.album); part(song.albumArtist); part(song.year.toString())
        }
    }
    return digest.digest().take(12).joinToString("") { "%02x".format(it) }
}
internal fun encodeDiscoveryLedger(entries: Map<String, DiscoveryLedgerEntry>): String = entries.toSortedMap().entries.joinToString("\n") { (key, value) ->
    Base64.getUrlEncoder().withoutPadding().encodeToString(key.toByteArray(Charsets.UTF_8)) + "\t" +
        value.signature + "\t" + value.updatedAt + "\t" + if (value.isNew) "1" else "0"
}
internal fun decodeDiscoveryLedger(raw: String?): Map<String, DiscoveryLedgerEntry> = raw.orEmpty().lineSequence().mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 4) null else runCatching {
        String(Base64.getUrlDecoder().decode(p[0]), Charsets.UTF_8) to DiscoveryLedgerEntry(p[1], p[2].toLong(), p[3] == "1")
    }.getOrNull()
}.toMap()

internal fun buildBrowseDiscovery(catalog: HubCatalog, libraryAdded: Map<Long, Long>,
    previous: Map<String, DiscoveryLedgerEntry>, now: Long): BrowseDiscovery {
    val albums = catalog.albums.filterNot { it.cover.albumTitleMissing }.map { album ->
        val artistName = knownMusicMetadata(album.cover.albumArtist) ?: album.tracks.flatMap(DeviceSong::artists).distinct().singleOrNull()
        val artistRoute = artistName?.let { "hubArtist:" + it.lowercase(Locale.ROOT) }?.takeIf { it in catalog.groups }
        DiscoveryEntry(album.route, album.title, subtitle = album.subtitle, kind = DiscoveryKind.Album, tracks = album.tracks,
            sourceTime = album.tracks.maxOf { discoveryTrackTime(it, libraryAdded) }, artistRoute = artistRoute)
    }
    val ledger = LinkedHashMap<String, DiscoveryLedgerEntry>()
    // Only album entries survive migration; old generated/local playlist ledger keys are dropped.
    val hadAlbums = previous.keys.any { it.startsWith("hubAlbum:") }
    val entries = albums.map { entry ->
        val signature = discoverySignature(entry)
        val old = previous[entry.route]
        val hint = entry.sourceTime.coerceIn(0, now)
        val state = when {
            old == null -> DiscoveryLedgerEntry(signature,
                if (hadAlbums) now else hint, true)
            old.signature != signature -> DiscoveryLedgerEntry(signature, now, false)
            hint > old.updatedAt -> DiscoveryLedgerEntry(signature, hint, false)
            else -> old
        }
        ledger[entry.route] = state
        entry.copy(updatedAt = state.updatedAt, isNew = state.isNew)
    }
    val latest = entries.sortedWith(compareByDescending<DiscoveryEntry> { it.updatedAt }.thenByDescending { it.sourceTime }
        .thenBy { it.kind.ordinal }.thenBy { it.route }).take(BrowseUpdateLimit)
    return BrowseDiscovery(latest, ledger)
}
