package mx.starsplayer.music

/** Use rendered row heights so compact and wrapped song actions share their actual panel size. */
internal fun songMenuBaselineHeight(measuredRowsPx: Int, roundedPaddingPx: Int, initialEstimatePx: Float): Float =
    if (measuredRowsPx > 0) (measuredRowsPx + 2 * roundedPaddingPx).toFloat() else initialEstimatePx

/** Command groups match the recorded Apple Music menu; unavailable online-only download is never emitted. */
internal enum class SongMenuCommand(val group: Int) {
    QuickActions(0), PinSong(1), AddPlaylist(1), EditCredits(1), InsertNext(2), PlayLater(2), MoveToTop(2), CreateStation(2),
    OpenAlbum(3), OpenArtist(3), Credits(3), SuggestLess(4),
    RemovePlaylist(5), RemoveLibrary(5),
}

/** A collection's continuation and automatic recommendations do not count as a manually edited queue. */
internal fun songCanAddToManualQueue(queue: PlaybackQueue, songId: Long?): Boolean =
    songId != null && queue.current?.id != songId && queue.hasManualQueue

internal fun songMenuCommands(
    hasSong: Boolean, inLibrary: Boolean, hasAlbum: Boolean, hasArtists: Boolean, inPlaylist: Boolean, showCredits: Boolean = true, editCredits: Boolean = false, canPlayLater: Boolean = false, isCurrentSong: Boolean = false, moveToTop: Boolean = false, queueContext: Boolean = false,
): List<SongMenuCommand> = buildList {
    add(SongMenuCommand.QuickActions)
    if (hasSong && inLibrary) add(SongMenuCommand.PinSong)
    add(SongMenuCommand.AddPlaylist)
    if (hasSong && editCredits) add(SongMenuCommand.EditCredits)
    if (hasSong && moveToTop) add(SongMenuCommand.MoveToTop) else if (hasSong && !isCurrentSong && !queueContext) {
        add(SongMenuCommand.InsertNext)
        if (canPlayLater) add(SongMenuCommand.PlayLater)
    }
    add(SongMenuCommand.CreateStation)
    if (hasAlbum) add(SongMenuCommand.OpenAlbum)
    if (hasArtists) add(SongMenuCommand.OpenArtist)
    if (showCredits) add(SongMenuCommand.Credits)
    add(SongMenuCommand.SuggestLess)
    if (hasSong && inPlaylist) add(SongMenuCommand.RemovePlaylist)
    if (hasSong && inLibrary) add(SongMenuCommand.RemoveLibrary)
}

internal fun songMenuDividerBefore(commands: List<SongMenuCommand>, index: Int): Boolean =
    index in 1 until commands.size && commands[index - 1].group != commands[index].group
internal fun songCreditsRoute(songId: Long) = "songCredits:" + songId
internal fun songCreditsId(route: String): Long? = if (route.startsWith("songCredits:")) route.removePrefix("songCredits:").toLongOrNull() else null
