package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class QueuePresentationTest {
    private fun tracks(count: Int, first: Long = 1L) =
        List(count) { DeviceSong(first + it, "Song ${first + it}", emptyList(), 6000, 1L, "") }

    private fun queue(normal: Int, autoplay: Boolean = true): PlaybackQueue =
        PlaybackQueue(order = tracks(normal + 1), autoplay = autoplay,
            autoplayUpcoming = tracks(10, 1000L))

    @Test fun trackSwitchKeepsDepartingSlotEvenWithAutoplayEnabled() {
        val old = queue(3)
        val next = old.next(true)!!
        val before = old.presentation()
        val after = next.presentation()
        val oldRows = queueMotionSections(before.songs, old.manualUpcoming.size, before.autoplayRows.mapTo(hashSetOf(), DeviceSong::id))
        val newRows = queueMotionSections(after.songs, next.manualUpcoming.size, after.autoplayRows.mapTo(hashSetOf(), DeviceSong::id))
        val retained = queueSectionsWithDepartures(oldRows, newRows)
        assertEquals(before.normalRows.first(), retained.normal.first())
        assertEquals(after.autoplayRows, retained.auto)
        assertEquals(newRows, retained.withoutDepartures(setOf(next.current!!.id), newRows.songs.mapTo(hashSetOf(), DeviceSong::id)))
    }

    @Test fun movingBetweenSectionsNeverDuplicatesAndDepartureStaysInOldSection() {
        val songs = tracks(5)
        val previous = QueueMotionSections(songs.take(2), listOf(songs[2]), songs.drop(3))
        val live = QueueMotionSections(emptyList(), listOf(songs[1], songs[2]), listOf(songs[4]))
        val retained = queueSectionsWithDepartures(previous, live)
        assertEquals(listOf(songs[0]), retained.manual)
        assertEquals(listOf(songs[1], songs[2]), retained.normal)
        assertEquals(listOf(songs[3], songs[4]), retained.auto)
        assertEquals(retained.songs.size, retained.songs.distinctBy(DeviceSong::id).size)
    }

    @Test fun fullDisplayWindowStillRetainsOneNonInteractiveDeparture() {
        val before = queue(117).presentation()
        val after = queue(117).next(true)!!.presentation()
        val retained = queueSectionsWithDepartures(
            queueMotionSections(before.songs, 0, emptySet()), queueMotionSections(after.songs, 0, emptySet()))
        assertEquals(before.normalRows.first(), retained.normal.first())
        assertEquals(after.normalRows.size + 1, retained.normal.size)
    }

    @Test fun over100MergesOnlyTheDisplayTail() {
        val queue = queue(117)
        val window = queue.presentation()
        assertEquals(queue.upcoming.take(99), window.normalRows)
        assertEquals(18, window.mergedNormalCount)
        assertEquals(100, window.displayedCount)
        assertTrue(window.autoplayRows.isEmpty())
        assertEquals(117, queue.upcoming.size)
        assertEquals(10, queue.autoplayUpcoming.size)
        assertTrue(queue.autoplay)
        assertEquals(17, queue.next(true)!!.presentation().mergedNormalCount)
        val at100 = queue.copy(index = 17)
        assertEquals(100, at100.presentation().normalRows.size)
        assertEquals(0, at100.presentation().mergedNormalCount)
        assertTrue(at100.presentation().autoplayRows.isEmpty())
    }

    @Test fun autoplayUsesOnlySpareDisplaySlotsAndDoesNotAffectRepeat() {
        for ((normal, autoRows) in listOf(99 to 1, 95 to 5, 91 to 9, 90 to 10, 0 to 10)) {
            val queue = queue(normal)
            val window = queue.presentation()
            assertEquals(normal, window.normalRows.size)
            assertEquals(autoRows, window.autoplayRows.size)
            assertEquals(queue.autoplayUpcoming.take(autoRows), window.autoplayRows)
            assertEquals(normal + autoRows, window.displayedCount)
            assertEquals(10, queue.autoplayUpcoming.size)
        }
        val repeated = queue(94).copy(repeat = QueueRepeat.All)
        assertEquals(94, repeated.presentation().displayedCount)
        assertEquals(repeated.order.size, repeated.repeatCycleSize)
        assertTrue(queue(94, autoplay = false).presentation().autoplayRows.isEmpty())
    }

    @Test fun reorderingVisibleSongsPreservesHiddenActualSongs() {
        val queue = queue(140)
        val displayed = queue.presentation().normalRows
        val moved = queue.move(displayed.first().id, displayed.last().id)
        assertEquals(queue.upcoming.drop(99), moved.upcoming.drop(99))
        assertEquals(queue.order.size, moved.order.size)
        assertEquals(displayed.first(), moved.presentation().normalRows.last())
        val next = queue.next(true)!!
        assertEquals(queue.upcoming[99], next.presentation().normalRows.last())
    }

    @Test fun playbackHistoryEvictsOldestAt100AndLegacySessionRestoresNewest() {
        val historyTracks = tracks(150)
        val playing = tracks(2, 300L)
        val queue = PlaybackQueue(order = playing, history = historyTracks)
        val history = PlaybackHistory()
        val transitioned = history.transition(queue, queue.next(true)!!, 5_001L)
        assertEquals((historyTracks + playing.first()).takeLast(100), transitioned.history)
        assertEquals(playing, transitioned.order)
        val capture = StoredPlaybackSession.capture(queue, 1000L, true)
        assertEquals(historyTracks.takeLast(100).map(DeviceSong::id), capture.history)
        val oldEncoded = "1|0|0|false|Off|false|" +
            playing.joinToString(",") { it.id.toString() } + "|" +
            historyTracks.joinToString(",") { it.id.toString() } + "|"
        val decoded = requireNotNull(StoredPlaybackSession.decode(oldEncoded))
        val restored = requireNotNull(decoded.restore(historyTracks + playing))
        assertEquals(historyTracks.takeLast(100), restored.history)
        assertEquals(playing, restored.order)
        assertEquals(historyTracks.takeLast(100), queue.withCappedHistory().history)
    }
}