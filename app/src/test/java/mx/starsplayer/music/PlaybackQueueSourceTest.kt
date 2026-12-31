package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueSourceTest {
    private val tracks = (1L..5L).map { DeviceSong(it, "Song $it", emptyList(), 60000, it, "Album") }
    private val album = PlaybackQueueSource(PlaybackSourceKind.Album, "专辑 | 名称")
    private val playlist = PlaybackQueueSource(PlaybackSourceKind.Playlist, "播放列表")

    @Test fun onlyExplicitCollectionEntrySetsSource() {
        val q = PlaybackQueue().select(tracks[0], tracks.take(3), album)
        assertEquals(album.title, q.source?.title)
        assertEquals(listOf(1L, 2L, 3L), q.source?.originalTrackIds)
        assertEquals(q.source, q.next(false)?.source)
        assertEquals(q.source, q.skipTo(tracks[2]).source)
        assertEquals(q.source, q.removeUpcoming(2).source)
        assertEquals(q.source, q.insertNext(listOf(tracks[4])).source)
        assertNull(q.select(tracks[0], tracks).source)
        assertEquals(playlist.title, q.select(tracks[1], tracks, playlist).source?.title)
    }

    @Test fun sourcedShuffleAndNewMediaDoNotExpandToEntireLibrary() {
        val q = PlaybackQueue().select(tracks[1], tracks.take(3), album)
        val shuffled = q.toggleShuffle(tracks)
        assertEquals(q.source, shuffled.source)
        val restored = shuffled.toggleShuffle(tracks)
        assertEquals(q, restored)
        assertEquals(q, q.refresh(tracks))
        val removed = q.removeUpcoming(3).toggleShuffle(tracks).toggleShuffle(tracks)
        assertEquals(listOf(1L, 2L), removed.order.map(DeviceSong::id))
    }

    @Test fun sourceSurvivesRestoreAndOldSessionsRemainReadable() {
        val q = PlaybackQueue().select(tracks[0], tracks.take(3), album)
        val session = StoredPlaybackSession.capture(q, 1000, false)
        assertEquals(q, StoredPlaybackSession.decode(session.encode())?.restore(tracks))
        val old = StoredPlaybackSession.decode("1|0|0|false|Off|false|1,2||")
        assertNull(old?.source)
        assertEquals(listOf(1L, 2L), old?.restore(tracks)?.order?.map(DeviceSong::id))
    }
}