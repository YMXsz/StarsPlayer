package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueTest {
    private val library = (1L..5L).map { DeviceSong(it, "Song $it", emptyList(), 30000, it, "Album") }
    private val initial = PlaybackQueue().select(library[1], library)

    @Test fun queueShortcutBadgeReflectsPlaybackModeAndHidesInsideQueue() {
        assertNull(initial.modeBadge(false))
        assertEquals(QueueModeBadge.Shuffle, initial.copy(shuffle = true).modeBadge(false))
        assertEquals(QueueModeBadge.RepeatAll, initial.copy(repeat = QueueRepeat.All, shuffle = true).modeBadge(false))
        assertEquals(QueueModeBadge.RepeatOne, initial.copy(repeat = QueueRepeat.One).modeBadge(false))
        assertNull(initial.copy(repeat = QueueRepeat.All).modeBadge(true))
        assertNull(initial.copy(shuffle = true).modeBadge(true))
        assertNull(PlaybackQueue(shuffle = true).modeBadge(false))
    }

    @Test fun queueShortcutAutoplayBadgeRequiresRealContinuation() {
        val enabled = initial.copy(autoplay = true, autoplayUpcoming = listOf(library.first()))
        assertNull(enabled.modeBadge(false))
        val continuing = enabled.copy(index = enabled.order.lastIndex, shuffle = true)
        assertEquals(QueueModeBadge.Autoplay, continuing.modeBadge(false))
        assertNull(continuing.modeBadge(true))
        val active = continuing.next(true)!!.copy(autoplayUpcoming = emptyList())
        assertEquals(QueueModeBadge.Autoplay, active.modeBadge(false))
        assertEquals(QueueModeBadge.RepeatOne, active.copy(repeat = QueueRepeat.One).modeBadge(false))
        assertNull(active.copy(autoplay = false, shuffle = false).modeBadge(false))
    }

    @Test fun insertingAlbumPromotesTracksInOrderWithoutRestartingCurrentTrack() {
        val before = initial.copy(history = listOf(library[0])).removeUpcoming(3)
        val edited = before.insertNext(listOf(library[4], library[2], library[1], library[4]))
        assertEquals(before.current, edited.current)
        assertEquals(before.history, edited.history)
        assertEquals(listOf(5L, 3L, 4L), edited.upcoming.map(DeviceSong::id))
        assertFalse(3L in edited.removedUpcomingIds)
        assertEquals(library[4], edited.next(true)?.current)
    }

    @Test fun insertingWithNoCurrentStartsAtFirstAlbumTrackAndCanReplayPastTrack() {
        assertEquals(library[3], PlaybackQueue().insertNext(listOf(library[3], library[4])).current)
        val edited = initial.insertNext(listOf(library.first()))
        assertEquals(listOf(1L, 3L, 4L, 5L), edited.upcoming.map(DeviceSong::id))
        assertEquals(listOf(3L, 1L, 4L, 5L), edited.move(1, 3).upcoming.map(DeviceSong::id))
    }

    @Test fun removingUpcomingLeavesCurrentAndHistoryIntact() {
        val withHistory = initial.copy(history = listOf(library.first()))
        val edited = withHistory.removeUpcoming(3)
        assertEquals(withHistory.current, edited.current)
        assertEquals(withHistory.history, edited.history)
        assertEquals(listOf(4L, 5L), edited.upcoming.map { it.id })
        assertEquals(library[3], edited.next(automatic = true)?.current)
        assertSame(edited, edited.removeUpcoming(1))
        assertSame(edited, edited.removeUpcoming(2))
        assertSame(edited, edited.removeUpcoming(3))
        assertEquals(edited, edited.refresh(library))
        assertEquals(listOf(4L, 5L), edited.toggleShuffle(library).toggleShuffle(library).upcoming.map { it.id })
        assertEquals(initial, edited.copy(history = emptyList()).select(library[1], library))
    }

    @Test fun departingQueueRowsKeepTheirSlotAndCanReturnDuringRepeat() {
        val previous = library.take(4)
        val after = listOf(library[0], library[2], library[4])
        assertEquals(listOf(1L, 2L, 3L, 5L, 4L),
            queueRowsWithDepartures(previous, after).map(DeviceSong::id))
        assertEquals(after, queueRowsWithDepartures(emptyList(), after))
        assertEquals(previous, queueRowsWithDepartures(previous, previous))
        val reused = queueRowsWithDepartures(previous, listOf(library[3], library[2], library[0], library[1]))
        assertEquals(listOf(4L, 3L, 1L, 2L), reused.map(DeviceSong::id))
    }

    @Test fun queueSwipeSeparatesCancelRevealAndFullSwipe() {
        assertEquals(QueueSwipeStop.Revealed, queueSwipeStop(27f, 84f, 350f, false, true, false))
        assertEquals(QueueSwipeStop.Revealed, queueSwipeStop(0f, 84f, 350f, false, true, false))
        assertEquals(QueueSwipeStop.Closed, queueSwipeStop(27f, 84f, 350f, true, false, false))
        assertEquals(QueueSwipeStop.Closed, queueSwipeStop(0f, 84f, 350f, false, false, false))
        assertEquals(QueueSwipeStop.Remove, queueSwipeStop(190f, 84f, 350f, false, true, true))
    }

    @Test fun queueSwipeArmsOnlyAtTheEdgeAfterHalfWidth() {
        fun armed(x: Float, travel: Float, red: Float) = queueSwipeArmed(x, travel, red, 360f, 24f)
        assertFalse(armed(25f, 280f, 280f)) // Long swipe, still away from the edge.
        assertFalse(armed(22f, 170f, 220f)) // An already open button must not contribute travel.
        assertFalse(armed(22f, 180f, 180f)) // Red needs to pass the halfway mark.
        assertTrue(armed(24f, 181f, 181f))
        assertFalse(armed(31f, 181f, 181f)) // Pulling back out of the edge disarms.
    }

    @Test fun draggedOrderIsUsedForManualAndAutomaticPlayback() {
        val moved = initial.move(5, 3)
        assertEquals(listOf(5L, 3L, 4L), moved.upcoming.map { it.id })
        assertEquals(library.last(), moved.next(false)?.current)
        assertEquals(moved.next(false), moved.next(true))
        assertEquals(moved, moved.next(false)!!.previous(0L))
        assertSame(moved, moved.move(2, 3))
        assertSame(moved, moved.move(3, 1))
    }

    @Test fun previousUsesTheQueueEvenWhenHistorySkipsTracks() {
        val moved = initial.move(5, 3)
        val skipped = moved.skipTo(library[3]).copy(history = listOf(library[1]))
        val back = skipped.previous(4_999L)
        assertEquals(library[2], back.current)
        assertEquals(library[4], back.previous(0L).current)
        assertEquals(skipped, back.next(false))
        assertSame(skipped, skipped.previous(5_000L))
        assertSame(skipped, skipped.previous(5_001L))
        assertEquals(library.last(), initial.copy(index = 0).previous(0L).current)
    }

    @Test fun historyUsesPlayheadStrictlyAboveFiveSeconds() {
        val history = PlaybackHistory()
        val next = initial.next(false)!!
        for (position in listOf(0L, 4_999L, 5_000L)) {
            assertSame(next, history.transition(initial, next, position))
        }
        assertEquals(listOf(initial.current), history.transition(initial, next, 5_001L).history)
    }

    @Test fun seekingBackDoesNotForgetTheThresholdOrCarryItOverToTheNextTrack() {
        val history = PlaybackHistory()
        val back = initial.previous(1_200)
        history.observe(18_000)
        history.observe(1_200)
        assertSame(initial, history.transition(initial, initial, 1_200L))
        val recorded = history.transition(initial, back, 1_200L)
        assertEquals(listOf(initial.current), recorded.history)
        val earlyNext = history.transition(recorded, recorded.next(false)!!, 4_999L)
        assertEquals(recorded.history, earlyNext.history)
        val picked = history.transition(recorded, recorded.select(library.last(), library), 7_000)
        assertEquals(listOf(initial.current, recorded.current), picked.history)
        assertEquals(library[3], picked.previous(0).current)
    }

    @Test fun endOfQueueAndManualSkipRespectModes() {
        val last = initial.skipTo(library.last())
        assertNull(last.next(true))
        assertEquals(library.first(), last.next(false)?.current)
        assertSame(last.current, last.copy(repeat = QueueRepeat.One).next(true)?.current)
        assertEquals(library.first(), last.copy(repeat = QueueRepeat.All).next(true)?.current)
    }

    @Test fun repeatAllRestartsTheEditedQueueAndRepopulatesUpcoming() {
        val edited = initial.move(5, 3).removeUpcoming(3)
            .copy(repeat = QueueRepeat.All, history = listOf(library[2]))
        val last = edited.copy(index = edited.order.lastIndex)
        assertTrue(last.upcoming.isEmpty())
        assertEquals(4, last.repeatCycleSize)
        val wrapped = last.next(automatic = true)!!
        assertEquals(0, wrapped.index)
        assertEquals(listOf(1L, 2L, 5L, 4L), wrapped.order.map { it.id })
        assertEquals(listOf(2L, 5L, 4L), wrapped.upcoming.map { it.id })
        assertEquals(edited.history, wrapped.history)
        assertEquals(edited.removedUpcomingIds, wrapped.removedUpcomingIds)
        assertEquals(0, last.copy(repeat = QueueRepeat.One).repeatCycleSize)
        assertEquals(0, last.copy(repeat = QueueRepeat.Off).repeatCycleSize)
        assertEquals(0, PlaybackQueue(repeat = QueueRepeat.All).repeatCycleSize)
    }

    @Test fun shuffleKeepsCurrentSongAndCanRestoreLibraryOrder() {
        val shuffled = initial.toggleShuffle(library)
        assertEquals(initial.current, shuffled.current)
        assertEquals(library.toSet(), shuffled.order.toSet())
        assertEquals(initial, shuffled.toggleShuffle(library))
    }

    @Test fun libraryRefreshPrunesDeletedTracksAndRetainsCustomOrder() {
        val newTrack = library.first().copy(id = 9L)
        val updated = initial.move(5, 3).refresh(library - library[3] + newTrack)
        assertEquals(listOf(5L, 3L, 9L), updated.upcoming.map { it.id })
        assertEquals(initial.current, updated.current)
        assertNull(PlaybackQueue().next(false))
    }

    @Test fun playLaterRequiresRealUpcomingAndAppendsBeforeRecommendations() {
        val auto = initial.copy(index = 4, autoplay = true, autoplayUpcoming = listOf(library[0]))
        assertFalse(auto.canPlayLater)
        assertSame(auto, auto.playLater(listOf(library[1])))
        val next = initial.insertNext(listOf(library[0]))
        assertEquals(listOf(1L), next.manualUpcoming.map(DeviceSong::id))
        val added = next.playLater(listOf(library[3]))
        assertEquals(listOf(1L, 4L), added.manualUpcoming.map(DeviceSong::id))
        assertEquals(listOf(3L, 5L), added.continuedUpcoming.map(DeviceSong::id))
        val later = initial.playLater(listOf(library[3]))
        assertEquals(listOf(3L, 5L, 4L), later.upcoming.map(DeviceSong::id))
        assertEquals(later.upcoming, later.manualUpcoming)
        assertEquals(later.current, later.clearManualQueue().current)
        assertTrue(later.clearManualQueue().upcoming.isEmpty())
        assertTrue(later.clearManualQueue().autoplayCleared)
        val restored = StoredPlaybackSession.decode(StoredPlaybackSession.capture(later, 0, false).encode())!!.restore(library)!!
        assertEquals(later.manualUpcoming, restored.manualUpcoming)
    }

    @Test fun onlyReplacingAnExplicitQueueNeedsConfirmation() {
        val target = initial.select(library[0], library)
        assertFalse(requiresQueueReplacementConfirmation(initial, target))
        val manual = initial.insertNext(listOf(library[0]))
        assertTrue(requiresQueueReplacementConfirmation(manual, target))
        assertFalse(requiresQueueReplacementConfirmation(manual, manual.next(false)!!))
        val autoplay = initial.copy(index = 4, autoplay = true, autoplayUpcoming = listOf(library[0]))
        assertFalse(requiresQueueReplacementConfirmation(autoplay, target))
    }

    @Test fun rowIndicatorMatchesOnlyThePlayingSourceAndSurvivesSessionRestore() {
        val key = playbackListSourceKey("library", "librarySongs")
        val live = initial.copy(rowSourceKey = key)
        assertTrue(isPlayingSourceRow(live, live.current!!.id, key))
        assertFalse(isPlayingSourceRow(live, live.current!!.id, playbackListSourceKey("library", "libraryAlbums")))
        assertFalse(isPlayingSourceRow(live, library.first().id, key))
        val restored = StoredPlaybackSession.decode(StoredPlaybackSession.capture(live, 1, false).encode())!!.restore(library)!!
        assertEquals(key, restored.rowSourceKey)
    }
}
