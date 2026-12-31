package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class HistoryReplayTest {
    private val library = (1L..30L).map { DeviceSong(it, "Song $it", emptyList(), 30000, it, "Album") }
    private val source = PlaybackQueueSource(PlaybackSourceKind.Album, "Album")
    private val original = PlaybackQueue(autoplay = true)
        .select(library[1], library.take(6), source)
        .insertNext(listOf(library[10], library[11]))
        .removeUpcoming(4)
        .copy(history = listOf(library[0], library[15]))
        .replenishAutoplay(library)

    @Test fun historyReplayPreservesEveryPendingSectionAndMode() {
        val replay = original.replayHistory(library[15])
        assertEquals(library[15], replay.current)
        assertEquals(original, replay.copy(historyReplay = null))
        assertEquals(original.manualUpcoming, replay.manualUpcoming)
        assertEquals(original.continuedUpcoming, replay.continuedUpcoming)
        assertEquals(original.autoplayUpcoming, replay.autoplayUpcoming)
        assertEquals(original.next(true), replay.next(true))
        assertEquals(original.next(false), replay.next(false))
    }

    @Test fun historyReplayDoesNotConsumeTheSameSongIfItIsAlreadyPending() {
        for (song in listOf(original.manualUpcoming.first(), original.continuedUpcoming.first(), original.autoplayUpcoming.first())) {
            val replay = original.replayHistory(song)
            assertEquals(original.displayUpcoming, replay.displayUpcoming)
            assertEquals(original.displayUpcoming, replay.replenishAutoplay(library).displayUpcoming)
            val restored = StoredPlaybackSession.decode(StoredPlaybackSession.capture(replay, 125, false).encode())!!.restore(library)!!
            assertEquals(replay, restored)
            assertEquals(original.displayUpcoming, restored.refresh(library, emptySet()).replenishAutoplay(library).displayUpcoming)
        }
    }

    @Test fun replayDoesNotAlterRepeatCycleOrNewSelection() {
        val all = original.copy(repeat = QueueRepeat.All, autoplayUpcoming = emptyList())
        val replay = all.replayHistory(all.upcoming.first())
        assertEquals(all.order, replay.order)
        assertEquals(all.next(true), replay.next(true))
        assertEquals(all.copy(repeat = QueueRepeat.One).replayHistory(library[15]),
            all.copy(repeat = QueueRepeat.One).replayHistory(library[15]).next(true))
        val last = all.copy(index = all.order.lastIndex).replayHistory(library[15])
        assertEquals(all.order.first(), last.next(true)?.current)
        assertNull(replay.select(library.last(), library).historyReplay)
        assertNull(replay.skipTo(all.upcoming.first()).historyReplay)
    }

    @Test fun historyRecordsOutgoingNormallyWithoutReorderingTheQueue() {
        val replay = original.replayHistory(library[15])
        val recorded = PlaybackHistory().transition(original, replay, 6000L)
        assertEquals(original.history + original.current!!, recorded.history)
        assertEquals(original.displayUpcoming, recorded.displayUpcoming)
        assertEquals(original.source, recorded.source)
        assertEquals(original.order, recorded.order)
    }

    @Test fun radioReplayRetainsStationAndPendingSongsEvenWhenReplayIsNext() {
        val radio = original.copy(source = PlaybackQueueSource(PlaybackSourceKind.Radio, "Radio",
            library.map(DeviceSong::id)), autoplayStarted = true, autoplayUpcoming = emptyList(),
            order = library.take(14), index = 2, manualQueueIds = emptySet()).replenishAutoplay(library)
        val replay = radio.replayHistory(radio.upcoming.first())
        assertEquals(radio.displayUpcoming, replay.replenishAutoplay(library).displayUpcoming)
        assertEquals(radio.source, replay.source)
        assertEquals(radio.next(true), replay.next(true))
        val restored = StoredPlaybackSession.decode(StoredPlaybackSession.capture(replay, 0, false).encode())!!.restore(library)!!
        assertEquals(replay, restored)
        assertEquals(replay, restored.replenishAutoplay(library))
    }
}
