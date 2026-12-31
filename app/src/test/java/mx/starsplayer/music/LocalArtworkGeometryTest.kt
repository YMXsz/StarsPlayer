package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class LocalArtworkGeometryTest {
    @Test fun squareSlotPreservesAspect() {
        assertEquals(ArtworkFit(300, 200), fitArtworkRectangle(300, 300, 1.5f))
        assertEquals(ArtworkFit(150, 300), fitArtworkRectangle(300, 300, .5f))
        assertEquals(ArtworkFit(300, 300), fitArtworkRectangle(300, 300, 1f))
    }

    @Test fun symmetricBlackMatteIsDetected() {
        val side = 64
        val pixels = IntArray(side * side) { index ->
            if (index / side in 8 until 56) 0xff908060.toInt() else 0xff000000.toInt()
        }
        assertEquals(ArtworkMatte(0, 8, 64, 56), findArtworkMatte(pixels, side))
    }

    @Test fun darkArtworkAndAsymmetricMatteArePreserved() {
        val side = 64
        assertNull(findArtworkMatte(IntArray(side * side) { 0xff000000.toInt() }, side))
        assertNull(findArtworkMatte(IntArray(side * side) { index ->
            if (index / side < 8) 0xff000000.toInt() else 0xff778899.toInt()
        }, side))
    }

    @Test fun supportedMediaKindsDoNotIncludeMusic() {
        assertEquals(CoverFileKind.Image, coverFileKind("Song.JPG"))
        assertEquals(CoverFileKind.Video, coverFileKind("Album.mp4"))
        assertNull(coverFileKind("Track.flac"))
        assertNull(coverFileKind("Track.lrc"))
    }
}
