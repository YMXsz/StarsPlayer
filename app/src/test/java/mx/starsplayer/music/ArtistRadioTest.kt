package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ArtistRadioTest {
    private val songs = (1L..36L).map { id ->
        val artist = when {
            id <= 14 -> "A"
            id <= 26 -> "B"
            else -> "Unrelated"
        }
        DeviceSong(id, "Track $id", listOf(artist), 60_000, id, "Album $id",
            genre = if (id <= 26) "Soundtrack" else "Rock")
    }
    private val catalog = HubCatalog(songs)
    private val artist = catalog.artists.first { it.title == "A" }
    private val mix = checkNotNull(buildArtistRadioMix(catalog, artist))
    private fun start(autoplay: Boolean = false): PlaybackQueue = artistRadioQueue(
        PlaybackQueue(order = listOf(songs.first()), shuffle = true, repeat = QueueRepeat.One, autoplay = autoplay),
        mix, "A radio", Random(7),
    )

    @Test fun radioUsesSingleLiveQueueAndNeverAddsTheOrdinaryAutoplayTail() {
        for (autoplay in listOf(false, true)) {
            var queue = start(autoplay)
            assertEquals(PlaybackSourceKind.Radio, queue.source?.kind)
            assertEquals(artist.route, queue.source?.radioArtistRoute)
            assertEquals((1L..26L).toSet(), queue.source?.originalTrackIds?.toSet())
            assertEquals(autoplay, queue.autoplay)
            assertFalse(queue.shuffle)
            assertEquals(QueueRepeat.Off, queue.repeat)
            assertTrue(queue.current!!.id in 2L..14L)
            val source = queue.source
            repeat(45) {
                assertEquals(AutoplayLimit, queue.upcoming.size)
                assertEquals(AutoplayLimit, queue.upcoming.map(DeviceSong::id).distinct().size)
                assertTrue(queue.upcoming.all { it.id in 1L..26L && it.id != queue.current!!.id })
                assertTrue(queue.autoplayUpcoming.isEmpty())
                assertTrue(queue.presentation().autoplayRows.isEmpty())
                assertFalse(queue.isAutoplayContinuing)
                assertEquals(source, queue.source)
                val following = queue.upcoming.first()
                queue = queue.next(automatic = true)!!.replenishAutoplay(songs)
                assertEquals(following.id, queue.current!!.id)
            }
        }
    }

    @Test fun radioModesAreIntrinsicButOrdinaryAutoplayPreferenceSurvivesNewCollection() {
        val radio = start(autoplay = true)
        assertEquals(radio, radio.toggleAutoplay())
        assertEquals(radio, radio.cycleRepeat())
        assertEquals(radio, radio.toggleShuffle(songs))
        val collection = radio.select(songs.first(), songs.take(2),
            PlaybackQueueSource(PlaybackSourceKind.Album, "Album")).replenishAutoplay(songs)
        assertTrue(collection.autoplay)
        assertFalse(collection.isRadio)
        assertEquals(1, collection.upcoming.size)
        assertEquals(10, collection.autoplayUpcoming.size)
        assertFalse(collection.autoplayStarted)
    }

    @Test fun manualInsertionAndRemovalWorkWithinTheSameRadioQueue() {
        val radio = start()
        val inserted = songs.last()
        val changed = radio.insertNext(listOf(inserted)).replenishAutoplay(songs)
        assertEquals(inserted.id, changed.upcoming.first().id)
        val removedId = changed.upcoming[1].id
        val pruned = changed.removeUpcoming(removedId).replenishAutoplay(songs)
        assertFalse(pruned.upcoming.any { it.id == removedId })
        assertEquals(inserted.id, pruned.upcoming.first().id)
        val move = pruned.upcoming[2].id
        val moved = pruned.move(move, inserted.id).replenishAutoplay(songs)
        assertEquals(move, moved.upcoming.first().id)
        assertEquals(moved, moved.replenishAutoplay(songs))
    }

    @Test fun radioRestartRestoresTheStationAndItsPendingWindow() {
        val queue = start().next(true)!!.replenishAutoplay(songs)
        val saved = StoredPlaybackSession.capture(queue, 4200, true)
        val decoded = StoredPlaybackSession.decode(saved.encode())!!
        assertEquals(queue, decoded.restore(songs)?.replenishAutoplay(songs))
        val history = recordHomeRecent(emptyList(), queue.current!!.id, queue.source)
        val station = history.single() as HomeRecentRecord.Station
        assertEquals(artist.route, station.artistRoute)
        assertEquals(mix.tracks.map(DeviceSong::id).toSet(), station.trackIds.toSet())
    }

    @Test fun oldFixedStationMigratesWithoutKeepingAnotherAutoplaySection() {
        val legacy = PlaybackQueue(order = songs.take(26), repeat = QueueRepeat.One,
            source = PlaybackQueueSource(PlaybackSourceKind.Radio, "A radio",
                songs.take(26).map(DeviceSong::id), artist.route),
            autoplay = true, autoplayUpcoming = songs.takeLast(10))
        val radio = legacy.replenishAutoplay(songs)
        assertEquals(10, radio.upcoming.size)
        assertTrue(radio.autoplayUpcoming.isEmpty())
        assertEquals(QueueRepeat.Off, radio.repeat)
        assertTrue(radio.autoplay)
    }

    @Test fun aSmallRadioPoolNeverFillsFromUnrelatedArtistsOrDuplicatesItsCurrent() {
        val small = mix.copy(tracks = songs.take(2))
        var radio = artistRadioQueue(PlaybackQueue(), small, "A radio", Random(7))
        repeat(8) {
            assertEquals(1, radio.upcoming.size)
            assertTrue(radio.upcoming.single().id in 1L..2L)
            assertNotEquals(radio.current!!.id, radio.upcoming.single().id)
            radio = radio.next(true)!!.replenishAutoplay(songs)
        }
        val one = artistRadioQueue(PlaybackQueue(), small.copy(tracks = listOf(songs.first())), "A radio")
            .replenishAutoplay(songs)
        assertTrue(one.upcoming.isEmpty())
        assertNull(one.next(true))
    }

    @Test fun songMenuSeedsTheFirstRealArtistEvenWithMultipleCredits() {
        val song = songs.first().copy(artists = listOf("A", "B"))
        assertEquals("hubArtist:a", songStationArtistRoute(song))
        assertNull(songStationArtistRoute(song.copy(artists = emptyList())))
    }
}
