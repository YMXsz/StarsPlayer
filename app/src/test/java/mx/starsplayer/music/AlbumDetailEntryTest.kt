package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class AlbumDetailEntryTest {
    @Test fun albumFlightAndDetailShareTheTabletHeaderWithoutChangingPhoneGeometry() {
        assertEquals(PhoneLandscapeCollectionBodyTop, albumDetailHeaderStart(960.dp, true, true))
        assertEquals(PhoneLandscapeCollectionBodyTop, albumDetailHeaderStart(600.dp, true, true))
        assertEquals(albumLandscapeHeaderStart(430.dp), albumDetailHeaderStart(430.dp, true, false))
        assertEquals(AlbumHeaderStart, albumDetailHeaderStart(960.dp, false, false))
    }
    @Test fun rowMotionIsOnlyEnabledAfterBothPageClocksAndLayoutAreSettled() {
        assertFalse(albumTrackMotionEnabled(true, false, true, true))
        assertFalse(albumTrackMotionEnabled(true, true, false, true))
        assertFalse(albumTrackMotionEnabled(true, true, true, false))
        assertFalse(albumTrackMotionEnabled(false, true, true, true))
        assertTrue(albumTrackMotionEnabled(true, true, true, true))
    }
    @Test fun albumPresentationMatchesOnlyTheRealDisplayedTrackSnapshot() {
        val first = DeviceSong(1, "One", listOf("Artist"), 30_000, 1, "Album", albumTrack = 1, year = 2024, genre = "Pop")
        val second = first.copy(id = 2, title = "Two", albumTrack = 2, durationMs = 60_000)
        val source = listOf(second, first)
        val date = LocalDate.of(2025, 5, 1)
        val presentation = buildAlbumTrackPresentation(source, date, curated = false)
        assertEquals(listOf(first, second), presentation.tracks)
        assertEquals(2025, presentation.year)
        assertEquals("Pop", presentation.genre)
        assertEquals(2, presentation.durationMinutes)
        assertTrue(presentation.matches(source.toList(), date, curated = false))
        assertFalse(presentation.matches(listOf(first), date, curated = false))
        assertFalse(presentation.matches(source, null, curated = false))
        assertFalse(presentation.matches(source, date, curated = true))
        val curated = buildAlbumTrackPresentation(source, date, curated = true)
        assertEquals(source, curated.tracks)
        assertEquals(null, curated.genre)
        assertEquals(null, curated.year)
        assertEquals(null, buildAlbumTrackPresentation(listOf(first.copy(durationMs = 0)), null, false).durationMinutes)
    }

    @Test fun albumHeaderPresentationUsesExactLocalizedLabelsAndOriginalSpans() {
        val header = buildAlbumHeaderPresentation("Pop", "2024", "Lossless")
        assertEquals(albumHeaderMetadata("Pop", "2024", "Lossless", showQualityGlyph = true).withMixedHanSpacing(), header.text)
        assertTrue(header.matches("Pop", "2024", "Lossless"))
        assertFalse(header.matches("Pop", "2024", "Other Language"))
        assertFalse(header.matches("Jazz", "2024", "Lossless"))
    }

    @Test fun firstNavigationReceivesAllTagsWithoutDisplayingAnEmptyIntermediatePage() = runBlocking {
        val tagsReady = CompletableDeferred<AlbumDetailMetadata>()
        val opened = mutableListOf<AlbumDetailMetadata>()
        launch { openWithPreparedAlbumMetadata({ tagsReady.await() }, { true }, opened::add) }
        yield()
        assertTrue(opened.isEmpty())
        val tags = AlbumDetailMetadata(LocalDate.of(2024, 5, 15), PlaybackAudioQuality.Lossless, "2024 Label")
        tagsReady.complete(tags)
        yield()
        assertEquals(listOf(tags), opened)
    }

    @Test fun leavingSourceWhileReadingDoesNotOpenAnAbandonedAlbum() = runBlocking {
        val tagsReady = CompletableDeferred<AlbumDetailMetadata>()
        val opened = mutableListOf<AlbumDetailMetadata>()
        var atSource = true
        launch { openWithPreparedAlbumMetadata({ tagsReady.await() }, { atSource }, opened::add) }
        yield()
        atSource = false
        tagsReady.complete(AlbumDetailMetadata())
        yield()
        assertTrue(opened.isEmpty())
    }

    @Test fun highestActualTrackTierWinsRegardlessOfTrackOrder() {
        val cd = SourceAudioFormat(PlaybackCodec.Flac, 16, 44_100)
        val hiRes = SourceAudioFormat(PlaybackCodec.Alac, 24, 96_000)
        assertEquals(PlaybackAudioQuality.Lossless,
            listOf(null, cd, null).fold(null as PlaybackAudioQuality?, ::bestAlbumAudioQuality))
        for (tracks in listOf(listOf(null, cd, hiRes), listOf(hiRes, cd, null))) {
            assertEquals(PlaybackAudioQuality.HiResLossless,
                tracks.fold(null as PlaybackAudioQuality?, ::bestAlbumAudioQuality))
        }
        assertEquals(null, bestAlbumAudioQuality(null, null))
        assertEquals(null, bestAlbumAudioQuality(null, SourceAudioFormat(PlaybackCodec.Flac, 16, 22_050)))
    }

    @Test fun anAlbumWithoutEmbeddedTagsAlsoOpensOnce() = runBlocking {
        val opened = mutableListOf<AlbumDetailMetadata>()
        val tags = AlbumDetailMetadata()
        openWithPreparedAlbumMetadata({ tags }, { true }, opened::add)
        assertEquals(listOf(tags), opened)
    }
}
