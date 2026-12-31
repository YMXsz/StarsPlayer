package mx.starsplayer.music

internal data class LibrarySongOptions(
    val linkPlaylists: Boolean = true,
    val linkFavorites: Boolean = true,
)

/**
 * The catalogue watermark is monotonic for one enabled period, including IDs the user
 * removed from their Library.
 */
internal data class LibrarySync(
    val enabled: Boolean = false,
    val seen: Set<Long> = emptySet(),
) {
    fun start(saved: SavedSongs, media: List<Long>): LibrarySyncUpdate =
        if (enabled) LibrarySyncUpdate(this, saved) else LibrarySync(enabled = true).scan(saved, media)

    fun scan(saved: SavedSongs, media: List<Long>): LibrarySyncUpdate {
        if (!enabled) return LibrarySyncUpdate(this, saved)
        // The caller provides oldest-first, so the newest remains at the top of SavedSongs.
        val discovered = media.filterNot(seen::contains)
        if (discovered.isEmpty()) return LibrarySyncUpdate(this, saved)
        return LibrarySyncUpdate(copy(seen = seen + discovered), saved.addAll(discovered))
    }

    fun stop(saved: SavedSongs): LibrarySyncUpdate = LibrarySyncUpdate(LibrarySync(), saved)

    // A clear must not let the next scan silently restore the just-removed songs.
    fun afterLibraryClear(currentMedia: Iterable<Long>): LibrarySync =
        if (enabled) copy(seen = seen + currentMedia) else this
}

internal data class LibrarySyncUpdate(val sync: LibrarySync, val saved: SavedSongs)