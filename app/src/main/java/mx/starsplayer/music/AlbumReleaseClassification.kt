package mx.starsplayer.music

internal enum class AlbumReleaseType { Album, Single, EP }

// A suffix must be its own explicit label, not the final letters of a word (e.g. STEP).
private val releaseSuffix = Regex(
    """(?:^|[\s\-–—]+)(Single|EP|单曲|單曲)\s*$|[（(\[]\s*(Single|EP|单曲|單曲)\s*[）)\]]\s*$""",
    RegexOption.IGNORE_CASE,
)

internal fun albumReleaseType(title: String): AlbumReleaseType {
    val match = releaseSuffix.find(title.trim()) ?: return AlbumReleaseType.Album
    val label = match.groupValues[1].ifEmpty { match.groupValues[2] }
    return if (label.equals("EP", true)) AlbumReleaseType.EP else AlbumReleaseType.Single
}

internal fun isCompilationFlag(value: String?): Boolean =
    value?.trim().let { it == "1" || it.equals("true", true) }

internal fun isCompilationAlbumArtist(value: String?): Boolean =
    value?.trim().let { it.equals("Various Artists", true) || it in setOf("群星", "众艺人", "眾藝人", "多位艺人", "多位藝人") }

internal fun HubGroup.isCompilationRelease(): Boolean =
    tracks.any { it.isCompilation || isCompilationAlbumArtist(it.albumArtist) }
/** Shared artist names on one release are primary credits, not guest appearances. */
private val albumCreditSeparators = Regex("""\s*(?:&|、|，|;|；|,|/)\s*""")
internal fun isCreditedAlbumArtist(credit: String, artist: String): Boolean =
    credit.trim().equals(artist.trim(), true) ||
        credit.split(albumCreditSeparators).any { it.trim().equals(artist.trim(), true) }