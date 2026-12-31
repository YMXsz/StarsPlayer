package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class SongSwipeActionsTest {
    private val tracks = (1L..5L).map { DeviceSong(it, "Song $it", emptyList(), 30_000, it, "Album") }
    private val insert = SongSwipeAction.InsertNext
    private val add = SongSwipeAction.AddQueue

    @Test fun queueActionsRespectManualQueueAndCurrentSong() {
        val normal = PlaybackQueue().select(tracks.first(), tracks)
        assertEquals(emptyList<SongSwipeAction>(), songSwipeLeadingActions(normal, tracks[0].id))
        assertEquals(listOf(insert), songSwipeLeadingActions(normal, tracks[2].id))
        val autoOnly = normal.copy(index = tracks.lastIndex, autoplay = true, autoplayUpcoming = tracks.take(2))
        assertEquals(listOf(insert), songSwipeLeadingActions(autoOnly, tracks[0].id))

        val manual = normal.insertNext(listOf(tracks[2]))
        // The outer orange Add action comes first, while purple Insert remains nearest the row.
        assertEquals(listOf(add, insert), songSwipeLeadingActions(manual, tracks[3].id))
        assertEquals(emptyList<SongSwipeAction>(), songSwipeLeadingActions(manual, tracks[0].id))
        assertEquals(tracks[3], manual.playLater(listOf(tracks[3])).manualUpcoming.last())
        assertEquals(tracks[3], manual.insertNext(listOf(tracks[3])).manualUpcoming.first())
    }

    @Test fun swipeRemoveIsScopedToCollection() {
        assertNull(songSwipeTrailingAction(false, false))
        assertEquals(SongSwipeAction.RemoveLibrary, songSwipeTrailingAction(true, false))
        assertEquals(SongSwipeAction.RemovePlaylist, songSwipeTrailingAction(false, true))
        assertEquals(SongSwipeAction.RemovePlaylist, songSwipeTrailingAction(true, true))
    }

    @Test fun fullSwipeRequiresFreshHalfViewportTravelAndOppositeEdge() {
        assertFalse(songSwipeArmed(120f, 350f, 360f, 24f, false))
        assertFalse(songSwipeArmed(230f, 280f, 360f, 24f, false))
        assertTrue(songSwipeArmed(260f, 350f, 360f, 24f, false))
        assertTrue(songSwipeArmed(-260f, 12f, 360f, 24f, false))
        assertFalse(songSwipeArmed(260f, 350f, 360f, 24f, true))
        assertFalse(songSwipeArmed(-260f, 12f, 360f, 24f, true))
    }

    @Test fun partialSwipeRevealsAndReverseGestureCloses() {
        assertEquals(SongSwipeSide.Leading, songSwipeReleaseSide(40f, 40f, SongSwipeSide.Closed, 66f))
        assertEquals(SongSwipeSide.Trailing, songSwipeReleaseSide(-40f, -40f, SongSwipeSide.Closed, 66f))
        assertEquals(SongSwipeSide.Leading, songSwipeReleaseSide(50f, -16f, SongSwipeSide.Leading, 66f))
        assertEquals(SongSwipeSide.Closed, songSwipeReleaseSide(20f, -46f, SongSwipeSide.Leading, 66f))
        assertEquals(SongSwipeSide.Closed, songSwipeReleaseSide(-20f, 46f, SongSwipeSide.Trailing, 66f))
        assertEquals(SongSwipeSide.Closed, songSwipeReleaseSide(0f, 0f, SongSwipeSide.Leading, 66f))
    }

    @Test fun rowHighlightInterpolatesToAFullRadiusInEitherDirection() {
        assertEquals(0f, songSwipeForegroundRadius(54f, 0f, 50f), .001f)
        assertEquals(12f, songSwipeForegroundRadius(54f, 10f, 50f), .001f)
        assertEquals(27f, songSwipeForegroundRadius(54f, 66f, 50f), .001f)
        assertEquals(27f, songSwipeForegroundRadius(54f, -66f, 50f), .001f)
    }

    @Test fun stretchingDefaultCapsuleShrinksItsNeighborWithoutOverlapping() {
        fun capsule(i: Int, distance: Float, snap: Float = 0f, trailing: Boolean = false) =
            swipeCapsule(i, 2, distance, 50f, 8f, 8f, 360f, trailing, snap)
        val normalOuter = capsule(0, 124f)
        val normalInner = capsule(1, 124f)
        assertEquals(50f, normalOuter.width, .001f)
        assertEquals(1f, normalInner.scale, .001f)
        val stretchedOuter = capsule(0, 156f)
        val stretchedInner = capsule(1, 156f)
        assertTrue(stretchedOuter.width > normalOuter.width)
        assertTrue(stretchedInner.scale in 0f..1f && stretchedInner.scale < normalInner.scale)
        assertTrue(stretchedOuter.left + stretchedOuter.width < stretchedInner.left)
        assertEquals(148f, stretchedInner.left + stretchedInner.width, .001f)
        assertEquals(0f, capsule(1, 156f, snap = 1f).width, .001f)
        assertEquals(360f - normalOuter.center, capsule(0, 124f, trailing = true).center, .001f)
        assertEquals(0f, capsule(0, 0f).scale, .001f)
    }

    @Test fun queueVectorsCompensateTheirActualInkCenter() {
        val insert = songSwipeIconOpticalOffset(SongSwipeAction.InsertNext)
        val add = songSwipeIconOpticalOffset(SongSwipeAction.AddQueue)
        assertTrue(insert.x < 0f)
        assertEquals(insert.x, add.x, .001f)
        assertTrue(insert.y > 0f)
        assertEquals(insert.y, -add.y, .001f)
        assertEquals(androidx.compose.ui.geometry.Offset.Zero, songSwipeIconOpticalOffset(SongSwipeAction.RemoveLibrary))
    }

    @Test fun onlyOneRetainedRowCanOwnTheSwipeLane() {
        val state = SongSwipeRowsState()
        val first = Any()
        val second = Any()
        state.open(first)
        assertTrue(state.isOpen(first))
        state.open(second)
        assertFalse(state.isOpen(first))
        assertTrue(state.isOpen(second))
        assertFalse(state.close(first))
        assertTrue(state.close(second))
        state.open(first)
        state.closeOther(second)
        assertFalse(state.isOpen(first))
        state.open(first)
        state.closeAll()
        assertFalse(state.isOpen(first))
    }
}