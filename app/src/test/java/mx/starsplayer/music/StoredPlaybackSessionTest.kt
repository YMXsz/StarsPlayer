package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class StoredPlaybackSessionTest {
    private val songs = (1L..7L).map { DeviceSong(it, "Song $it", emptyList(), 60000, it, "Album") }

    @Test fun retainsTrackOccurrenceOrderPlayheadAndModes() {
        val queue = PlaybackQueue(
            order = listOf(songs[3], songs[1], songs[0], songs[1], songs[4]), index = 3,
            history = listOf(songs[3], songs[1], songs[3]), shuffle = true,
            repeat = QueueRepeat.One, removedUpcomingIds = setOf(3),
        )
        val before = StoredPlaybackSession.capture(queue, 2805, true)
        val restored = requireNotNull(StoredPlaybackSession.decode(before.encode()))
        assertEquals(before, restored)
        assertEquals(queue, restored.restore(songs))
        assertEquals(2805L, restored.positionMs)
        assertTrue(restored.passedHistoryThreshold)
    }

    @Test fun reopensExactQueueWithoutUnrelatedMediaAndDropsMissingTracks() {
        val queue = PlaybackQueue(order = songs.take(4), index = 1, history = listOf(songs[0], songs[1]))
        val saved = StoredPlaybackSession.capture(queue, 4000, false)
        val restored = requireNotNull(saved.restore(songs.drop(1)))
        assertEquals(listOf(2L, 3L, 4L), restored.order.map(DeviceSong::id))
        assertEquals(0, restored.index)
        assertEquals(listOf(2L), restored.history.map(DeviceSong::id))
        assertNull(saved.restore(songs.drop(2)))
        assertEquals(listOf(2L, 3L, 4L), restored.refresh(songs, emptySet()).order.map(DeviceSong::id))
    }

    @Test fun invalidStoredDataDoesNotChooseAnotherTrack() {
        assertNull(StoredPlaybackSession.decode(null))
        assertNull(StoredPlaybackSession.decode("future version"))
        assertNull(StoredPlaybackSession.decode("1|5|0|false|Off|false|1,2||"))
        assertNull(StoredPlaybackSession.decode("1|0|0|false|Off|false|not-an-id||"))
    }

    @Test fun positionOnlyWritesKeepTheQueueAndHistoryThresholdOnRestart() {
        val cache = PlaybackCheckpointCache()
        val queue = PlaybackQueue(order = songs, index = 1, repeat = QueueRepeat.All)
        val first = requireNotNull(cache.update(queue, 1000L, false))
        val second = requireNotNull(cache.update(queue, 6200L, true))
        val afterScrub = requireNotNull(cache.update(queue, 700L, true))
        assertNotNull(first.structure)
        assertNull(second.structure)
        assertNull(afterScrub.structure)
        assertNull(cache.update(queue, 700L, true))
        val restored = requireNotNull(StoredPlaybackSession.decode(first.structure, afterScrub.progress))
        assertEquals(queue, restored.restore(songs))
        assertEquals(700L, restored.positionMs)
        assertTrue(restored.passedHistoryThreshold)
        assertEquals(1000L, StoredPlaybackSession.decode(first.structure, "bad")?.positionMs)
    }

    @Test fun queueChangesPersistEvenAtTheSamePlayhead() {
        val cache = PlaybackCheckpointCache()
        val queue = PlaybackQueue(order = songs, index = 1)
        val first = requireNotNull(cache.update(queue, 0L, false))
        val next = queue.copy(index = 2, history = listOf(songs[1]))
        val update = requireNotNull(cache.update(next, 0L, false))
        assertNotEquals(first.structure, update.structure)
        assertEquals(next, StoredPlaybackSession.decode(update.structure, update.progress)?.restore(songs))
    }
}
