package mx.starsplayer.music

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackAudioSnapshotTest {
    @Test fun retainsTheSameTierWhileTheNextTrackHeaderIsRead() {
        val first = SourceAudioFormat(PlaybackCodec.Flac, 16, 44_100)
        val next = SourceAudioFormat(PlaybackCodec.Alac, 24, 48_000)
        val current = PlaybackAudioSnapshot(11, first, true)
        val pending = current.pending(12)
        val complete = PlaybackAudioSnapshot(12, next, true)
        assertEquals(PlaybackAudioQuality.Lossless, current.displayed?.quality)
        assertEquals(current.displayed?.quality, pending.displayed?.quality)
        assertEquals(pending.displayed?.quality, complete.displayed?.quality)
        assertNull(pending.detailFor(12))
        assertNull(current.detailFor(12))
        assertEquals(next, complete.detailFor(12))
    }

    @Test fun doesNotShowStaleDetailsIfTheNextFileIsNotLossless() {
        val first = SourceAudioFormat(PlaybackCodec.Flac, 24, 192_000)
        assertNull(PlaybackAudioSnapshot(3, first, true).detailFor(4))
        val nonLossless = PlaybackAudioSnapshot(4, null, true)
        assertNull(nonLossless.displayed?.quality)
        assertNull(nonLossless.detailFor(4))
    }

    @Test fun codecLabelsDescribeEncodedAudioRatherThanItsContainer() {
        assertEquals("ALAC", PlaybackCodec.Alac.label)
        assertEquals("FLAC", PlaybackCodec.Flac.label)
        assertEquals("PCM", PlaybackCodec.Pcm.label)
        assertEquals("DSD", PlaybackCodec.Dsd.label)
        assertEquals("DST", PlaybackCodec.Dst.label)
    }

    @Test fun showsExactReportedSampleRateWithoutPaddingOrGrouping() {
        assertEquals("44.1", audioSampleRateKhz(44_100, Locale.SIMPLIFIED_CHINESE))
        assertEquals("192", audioSampleRateKhz(192_000, Locale.US))
        assertEquals("2822.4", audioSampleRateKhz(2_822_400, Locale.US))
        assertEquals("44,1", audioSampleRateKhz(44_100, Locale.GERMANY))
    }
}
