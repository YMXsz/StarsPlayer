package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class AutoplayQueueTest {
    private val songs = (1L..30L).map { id ->
        DeviceSong(id, "Track $id", listOf(if (id <= 15) "A" else "B"), 60000, id,
            "Album $id", genre = if (id <= 15) "Soundtrack" else "Rock")
    }
    private val source = PlaybackQueueSource(PlaybackSourceKind.Album, "Album")
    private fun initial() = PlaybackQueue().select(songs.first(), songs.take(3), source)
        .toggleAutoplay().replenishAutoplay(songs)

    @Test fun firstPlaybackDefaultsToAutoplayAndSavedChoiceWins() {
        val first = initialPlaybackQueue(null).select(songs.first(), songs.take(3), source).replenishAutoplay(songs)
        assertTrue(first.autoplay)
        assertEquals(10, first.autoplayUpcoming.size)
        val disabled = first.toggleAutoplay()
        val saved = StoredPlaybackSession.decode(StoredPlaybackSession.capture(disabled, 0, false).encode())!!
        assertFalse(initialPlaybackQueue(saved.autoplay).autoplay)
        assertFalse(saved.restore(songs)!!.select(songs[1], songs.take(3), source).replenishAutoplay(songs).autoplay)
        assertTrue(initialPlaybackQueue(true).autoplay)
    }

    @Test fun similarTracksAreRankedAndSeparate() {
        val queue = initial()
        assertEquals(2, queue.upcoming.size)
        assertEquals(10, queue.autoplayUpcoming.size)
        assertTrue(queue.autoplayUpcoming.all { it.genre == "Soundtrack" })
        assertTrue(queue.autoplayUpcoming.none { it.id <= 3 })
        assertEquals(queue.source, queue.next(true)?.source)
    }

    @Test fun reducedSongLosesRankWithoutBecomingExcludedAndUndoRestoresRank() {
        val queue = initial()
        val reducedId = queue.autoplayUpcoming.first().id
        val reduced = queue.rerankAutoplay(songs, setOf(reducedId))
        assertNotEquals(reducedId, reduced.autoplayUpcoming.first().id)
        assertEquals(queue.order, reduced.order)
        assertEquals(queue.index, reduced.index)
        assertEquals(queue.source, reduced.source)
        assertEquals(queue.removedUpcomingIds, reduced.removedUpcomingIds)
        assertEquals(queue.autoplayUpcoming, reduced.rerankAutoplay(songs, emptySet()).autoplayUpcoming)
        val few = queue.rerankAutoplay(songs.take(5), setOf(4L))
        assertEquals(listOf(5L, 4L), few.autoplayUpcoming.map(DeviceSong::id))
        assertEquals(setOf(4L, 5L), queue.rerankAutoplay(songs.take(5), setOf(4L, 5L)).autoplayUpcoming.map(DeviceSong::id).toSet())
    }

    @Test fun endsOriginalQueueAndContinuouslyRefillsTen() {
        var queue = initial()
        queue = queue.next(true)!!.replenishAutoplay(songs)
        queue = queue.next(true)!!.replenishAutoplay(songs)
        assertTrue(queue.isAutoplayContinuing)
        repeat(45) {
            val first = queue.autoplayUpcoming.first()
            queue = queue.next(true)!!.replenishAutoplay(songs)
            assertEquals(first, queue.current)
            assertNull(queue.source)
            assertTrue(queue.autoplayStarted)
            assertEquals(10, queue.autoplayUpcoming.size)
            assertEquals(10, queue.autoplayUpcoming.map(DeviceSong::id).distinct().size)
            assertFalse(queue.autoplayUpcoming.any { it.id == queue.current!!.id })
        }
    }

    @Test fun repeatSuspendsAutoplayWithoutDisablingIt() {
        val queue = initial()
        val all = queue.cycleRepeat().replenishAutoplay(songs)
        assertTrue(all.autoplay)
        assertEquals(QueueRepeat.All, all.repeat)
        assertTrue(all.autoplayUpcoming.isEmpty())
        val one = all.cycleRepeat().replenishAutoplay(songs)
        assertTrue(one.autoplay)
        assertEquals(one, one.next(true))
        val off = one.cycleRepeat().replenishAutoplay(songs)
        assertEquals(10, off.autoplayUpcoming.size)
        val enableWhileRepeating = PlaybackQueue(repeat = QueueRepeat.One).select(songs.first(), songs.take(3))
            .toggleAutoplay().replenishAutoplay(songs)
        assertEquals(QueueRepeat.Off, enableWhileRepeating.repeat)
        assertEquals(10, enableWhileRepeating.autoplayUpcoming.size)
        assertTrue(off.toggleAutoplay().autoplayUpcoming.isEmpty())
    }

    @Test fun fewerCandidatesAreNotDuplicatedAndRemovalAndReorderWork() {
        val small = initial().replenishAutoplay(songs.take(5))
        assertEquals(listOf(4L, 5L), small.autoplayUpcoming.map(DeviceSong::id))
        assertEquals(listOf(5L, 4L), small.move(4, 5).autoplayUpcoming.map(DeviceSong::id))
        val removed = small.removeUpcoming(4).replenishAutoplay(songs.take(5))
        assertEquals(listOf(5L), removed.autoplayUpcoming.map(DeviceSong::id))
        assertTrue(small.select(songs[2], songs.take(3)).autoplayUpcoming.isEmpty())
        val promoted = small.insertNext(listOf(songs[3])).replenishAutoplay(songs.take(5))
        assertFalse(promoted.autoplayUpcoming.any { it.id == 4L })
    }

    @Test fun restartsPreserveRecommendationsAndSuspendedMode() {
        val queue = initial()
        val restored = StoredPlaybackSession.decode(StoredPlaybackSession.capture(queue, 300, false).encode())!!.restore(songs)
        assertEquals(queue, restored)
        val suspended = queue.cycleRepeat()
        assertEquals(suspended, StoredPlaybackSession.decode(StoredPlaybackSession.capture(suspended, 0, false).encode())!!.restore(songs))
        val last = queue.skipTo(songs[2])
        val playing = last.next(true)!!.replenishAutoplay(songs)
        assertEquals(playing, StoredPlaybackSession.decode(StoredPlaybackSession.capture(playing, 0, false).encode())!!.restore(songs))
    }
}
