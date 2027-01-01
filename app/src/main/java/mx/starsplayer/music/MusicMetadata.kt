package mx.starsplayer.music

import java.util.Locale

internal data class MissingMusicLabels(
    val song: String = "Unknown Song",
    val artist: String = "Unknown Artist",
    val album: String = "Unknown Album",
)

internal fun knownMusicMetadata(value: String?): String? =
    value?.trim()?.takeUnless { it.isEmpty() || it.equals("<unknown>", ignoreCase = true) }

/** U+FFFD is produced by a failed text decode, not an artist identity. */
internal fun hasCorruptedArtistMetadata(value: String?): Boolean = value?.contains('\uFFFD') == true

internal fun knownArtistMetadata(value: String?): String? =
    knownMusicMetadata(value)?.takeUnless(::hasCorruptedArtistMetadata)

internal fun cleanArtistNames(artists: List<String>): List<String> =
    artists.mapNotNull(::knownArtistMetadata).distinctBy { it.lowercase(Locale.ROOT) }

internal fun isPossibleFilenameTitle(title: String?, filename: String?): Boolean =
    title != null && filename != null &&
        (title.equals(filename, ignoreCase = true) || title.equals(filename.substringBeforeLast('.'), ignoreCase = true))

/** Some media scanners use the audio file's parent folder as an absent ALBUM. */
internal fun isPossibleFolderAlbum(album: String?, path: String?): Boolean {
    val folder = path?.replace('\\', '/')?.substringBeforeLast('/', "")?.substringAfterLast('/')
    return !folder.isNullOrBlank() && album?.trim()?.equals(folder, ignoreCase = true) == true
}

internal fun DeviceSong.withDisplayMetadata(labels: MissingMusicLabels): DeviceSong {
    val knownTitle = title.trim().takeIf(String::isNotEmpty)
    val knownAlbum = album.trim().takeIf(String::isNotEmpty)
    return copy(
        title = knownTitle ?: labels.song,
        // Title and artist are independent tags; a missing title cannot erase real artists.
        artists = cleanArtistNames(artists),
        album = knownAlbum ?: labels.album,
        albumId = if (knownAlbum == null) 0L else albumId,
        albumArtist = knownArtistMetadata(albumArtist).orEmpty(),
        missingLabels = labels,
        albumTitleMissing = knownAlbum == null,
    )
}

internal fun albumDisplayArtist(tracks: List<DeviceSong>): String {
    val cover = tracks.first()
    if (cover.albumTitleMissing) return cover.missingLabels.artist
    return tracks.firstNotNullOfOrNull { knownArtistMetadata(it.albumArtist) }
        ?: tracks.firstOrNull { it.title.isNotBlank() && it.artists.any { tag -> knownArtistMetadata(tag) != null } }?.artist
        ?: cover.missingLabels.artist
}

/**
 * Title credits only supplement the artist index; the title, displayed artist tag and
 * album identity remain exactly as supplied. Never infer an artist from an ordinary
 * parenthesized version or soundtrack title.
 */
private val bracketedGuestCredit = Regex(
    """[（(\[【]\s*(?:feat(?:uring)?\.?|ft\.?)(?:\s+|(?<=\.))([^）)\]】]+)[）)\]】]|[（(\[【]\s*(?:合作艺人|合作藝人|合唱|客串)\s*[:：]\s*([^）)\]】]+)[）)\]】]""",
    RegexOption.IGNORE_CASE,
)
private val suffixGuestCredit = Regex(
    """\s+(?:feat\.|ft\.|featuring\s+)(\s*[^（(\[【）)\]】]+)(?=\s*[（(\[【]|$)""",
    RegexOption.IGNORE_CASE,
)
private val guestSeparators = Regex("""\s*(?:&|、|，|,|;|；|/|×)\s*|\s+[xX]\s+""")

internal fun titleGuestArtists(title: String): List<String> = buildList {
    if (title.isBlank()) return@buildList
    for (match in bracketedGuestCredit.findAll(title)) {
        if (match.range.first == 0) continue // A whole title is not a credit.
        val names = match.groupValues[1].ifEmpty { match.groupValues[2] }
        names.split(guestSeparators).mapNotNullTo(this, ::knownArtistMetadata)
    }
    // Ignore bracketed spans: the suffix matcher must not consume their version labels.
    val outside = bracketedGuestCredit.replace(title, "")
    for (match in suffixGuestCredit.findAll(outside)) {
        if (outside.substring(0, match.range.first).isBlank()) continue
        match.groupValues[1].split(guestSeparators).mapNotNullTo(this, ::knownArtistMetadata)
    }
}.distinctBy { it.lowercase(Locale.ROOT) }

@Suppress("UNUSED_PARAMETER")
internal fun indexedSongArtists(artists: List<String>, title: String): List<String> =
    cleanArtistNames(artists)
