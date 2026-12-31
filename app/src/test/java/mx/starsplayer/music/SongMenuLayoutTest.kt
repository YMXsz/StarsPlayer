package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import mx.starsplayer.music.ui.theme.StarsMenuScrollTrackPadding
import mx.starsplayer.music.ui.theme.StarsMenuFullRows
import mx.starsplayer.music.ui.theme.starsMenuHeight
import mx.starsplayer.music.ui.theme.starsMenuWidth
import org.junit.Assert.assertEquals
import org.junit.Test

class SongMenuLayoutTest {
    @Test fun sharedContextMenuGeometryMatchesDefaultPlayerMenu() {
        assertEquals(38.dp, playerMenuRowHeight(1f))
        assertEquals(46.dp, playerMenuRowHeight(2f))
        assertEquals(20.5.dp, PlayerMenuDividerHeight)
    }

    @Test fun menuScrollTrackAvoidsBothRoundedCorners() {
        val contentInset = 10.dp
        val cornerRadius = 34.dp
        assertEquals(cornerRadius, contentInset + StarsMenuScrollTrackPadding.calculateTopPadding())
        assertEquals(cornerRadius, contentInset + StarsMenuScrollTrackPadding.calculateBottomPadding())
    }

    @Test fun allMenusClampToTheSharedWidthRange() {
        assertEquals(194.dp, starsMenuWidth(180.dp))
        assertEquals(205.dp, starsMenuWidth(205.dp))
        assertEquals(260.dp, starsMenuWidth(280.dp))
    }

    @Test fun theEighthOptionFitsWithoutShowingTheNinth() {
        val titleAndGaps = 46.dp
        val preview = titleAndGaps + 38.dp * StarsMenuFullRows
        assertEquals(titleAndGaps + 38.dp * 8, starsMenuHeight(8, titleAndGaps + 38.dp * 8, preview))
        assertEquals(362.5.dp, starsMenuHeight(9, titleAndGaps + 38.dp * 9, preview))
        assertEquals(362.5.dp, starsMenuHeight(16, titleAndGaps + 38.dp * 16, preview))
    }

    @Test fun wrappedSongRowsAndTheLibraryActionAreIncludedInPanelHeight() {
        assertEquals(1224f, songMenuBaselineHeight(0, 30, 1224f))
        assertEquals(1196f, songMenuBaselineHeight(1136, 30, 1224f))
        assertEquals(1235f, songMenuBaselineHeight(1175, 30, 1224f))
    }
    @Test fun playlistActionsAreContiguousAndRemoveLibraryIsIndependent() {
        val actions = songMenuCommands(hasSong = true, inLibrary = true, hasAlbum = true,
            hasArtists = true, inPlaylist = true)
        assertEquals(listOf(SongMenuCommand.RemovePlaylist, SongMenuCommand.RemoveLibrary), actions.takeLast(2))
        assertEquals(true, songMenuDividerBefore(actions, actions.lastIndex - 1))
        assertEquals(false, songMenuDividerBefore(actions, actions.lastIndex))
        assertEquals(true, SongMenuCommand.InsertNext in actions)
        val onlyPlaylist = songMenuCommands(true, false, true, false, true)
        assertEquals(SongMenuCommand.RemovePlaylist, onlyPlaylist.last())
        assertEquals(false, SongMenuCommand.RemoveLibrary in onlyPlaylist)
        val library = songMenuCommands(true, true, true, false, false)
        assertEquals(SongMenuCommand.RemoveLibrary, library.last())
        assertEquals(false, SongMenuCommand.RemovePlaylist in library)
    }

    @Test fun sameGroupContinuationDoesNotExposeNextCommand() {
        val height = 430.dp
        val measuredEightRows = 378.dp
        assertEquals(measuredEightRows, starsMenuHeight(9, height, measuredEightRows, 0.dp))
        assertEquals(393.5.dp, starsMenuHeight(9, height, measuredEightRows, 15.5.dp))
        assertEquals(height, starsMenuHeight(8, height, measuredEightRows, 0.dp))
    }

    @Test fun menuEdgePullHasResistanceAndReturnsToZero() {
        assertEquals(0f, firmMenuResistance(0f, 232f, 175f))
        val small = firmMenuResistance(40f, 232f, 175f)
        val large = firmMenuResistance(400f, 232f, 175f)
        assertEquals(true, small > 0f && small < 232f)
        assertEquals(true, large > small && large < 232f)
        assertEquals(-large, firmMenuResistance(-400f, 232f, 175f))
    }
    @Test fun creditsMoreMenuDoesNotOfferTheCurrentCreditsPageAgain() {
        val standard = songMenuCommands(true, true, true, true, false)
        val credits = songMenuCommands(true, true, true, true, false, showCredits = false)
        assertEquals(standard - SongMenuCommand.Credits, credits)
        assertEquals(true, SongMenuCommand.AddPlaylist in credits)
        assertEquals(439L, songCreditsId(songCreditsRoute(439L)))
        assertEquals(null, songCreditsId("librarySongs"))
    }

    @Test fun playLaterAppearsOnlyWhenRealUpcomingExists() {
        val commands = songMenuCommands(true, false, true, true, false, canPlayLater = true)
        assertEquals(SongMenuCommand.PlayLater, commands[commands.indexOf(SongMenuCommand.InsertNext) + 1])
        assertEquals(false, SongMenuCommand.PlayLater in songMenuCommands(true, false, true, true, false))
    }

    @Test fun menuAndSwipeShareManualQueueEligibility() {
        val tracks = (1L..5L).map { DeviceSong(it, "Song $it", emptyList(), 30_000, it, "Album") }
        val ordinary = PlaybackQueue().select(tracks.first(), tracks)
        val autoplayOnly = ordinary.copy(index = tracks.lastIndex, autoplay = true, autoplayUpcoming = tracks.take(2))
        val manual = ordinary.insertNext(listOf(tracks[2]))
        for (queue in listOf(ordinary, autoplayOnly, manual)) {
            for (song in tracks) {
                val canAdd = songCanAddToManualQueue(queue, song.id)
                val commands = songMenuCommands(true, true, true, true, false,
                    canPlayLater = canAdd, isCurrentSong = queue.current?.id == song.id)
                val swipe = songSwipeLeadingActions(queue, song.id)
                assertEquals(canAdd, SongMenuCommand.PlayLater in commands)
                assertEquals(canAdd, SongSwipeAction.AddQueue in swipe)
                assertEquals(SongMenuCommand.InsertNext in commands, SongSwipeAction.InsertNext in swipe)
            }
        }
        assertEquals(false, songCanAddToManualQueue(ordinary, tracks[1].id))
        assertEquals(false, songCanAddToManualQueue(autoplayOnly, tracks[1].id))
        assertEquals(true, songCanAddToManualQueue(manual, tracks[1].id))
    }

    @Test fun currentSongOmitsBothQueueActionsInsteadOfDisablingThem() {
        val commands = songMenuCommands(true, true, true, true, false, canPlayLater = true, isCurrentSong = true)
        assertEquals(false, SongMenuCommand.InsertNext in commands)
        assertEquals(false, SongMenuCommand.PlayLater in commands)
        assertEquals(true, SongMenuCommand.OpenAlbum in commands)
        assertEquals(true, SongMenuCommand.OpenArtist in commands)
    }
}
