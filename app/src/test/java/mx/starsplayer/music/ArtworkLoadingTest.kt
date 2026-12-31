package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkLoadingTest {
    @Test fun unresolvedArtworkIsDifferentFromAKnownMissingCover() {
        assertEquals(ArtworkLoad.Loading, initialArtworkLoad(requested = true, cached = null))
        assertEquals(ArtworkLoad.Missing, initialArtworkLoad(requested = false, cached = null))
    }

    @Test fun smallRowsShareAThumbnailWithoutChangingLargeCovers() {
        assertEquals(setOf(176), listOf(128, 144, 160, 176).map(::listArtworkDecodeSize).toSet())
        assertEquals(448, listArtworkDecodeSize(448))
        assertEquals(768, listArtworkDecodeSize(768))
    }

    @Test fun decoderKeepsEnoughPixelsForSquareAndNonSquareCovers() {
        assertEquals(4, artworkSampleSize(2400, 2000, LibraryGridArtworkSize))
        assertEquals(2, artworkSampleSize(2400, 1700, LibraryGridArtworkSize))
        assertEquals(1, artworkSampleSize(300, 250, LibraryGridArtworkSize))
    }

    @Test fun largeCoversUseScreenPixelsWithoutDecodingTheFullOriginal() {
        assertEquals(1280, largeArtworkDecodeSize(1260))
        assertEquals(1536, largeArtworkDecodeSize(1440))
        assertEquals(2048, largeArtworkDecodeSize(2500))
        assertEquals(1280 to 1280, largeArtworkDimensions(4000, 4000, 1280))
        assertEquals(1280 to 640, largeArtworkDimensions(4000, 2000, 1280))
        assertEquals(600 to 600, largeArtworkDimensions(600, 600, 1280))
    }

    @Test fun gridCoversBucketActualMeasuredPixelsWithoutUpscalingRows() {
        assertEquals(0, gridArtworkDecodeSize(176))
        assertEquals(384, gridArtworkDecodeSize(320))
        assertEquals(512, gridArtworkDecodeSize(480))
        assertEquals(640, gridArtworkDecodeSize(590))
        assertEquals(768, gridArtworkDecodeSize(700))
        assertEquals(1024, gridArtworkDecodeSize(890))
        assertEquals(1280, gridArtworkDecodeSize(1190))
    }

    @Test fun listTexturesRejectOversizedCoversButKeepInRangePreviews() {
        assertEquals(true, ListArtworkTarget.canDisplay(176, 176, 176))
        assertEquals(true, ListArtworkTarget.canDisplay(176, 352, 176))
        assertEquals(true, ListArtworkTarget.canDisplay(144, 144, 176))
        assertEquals(false, ListArtworkTarget.canDisplay(448, 448, 176))
        assertEquals(false, ListArtworkTarget.canDisplay(353, 120, 176))
    }

    @Test fun transientProviderMissRetriesPromptlyThenBacksOff() {
        val first = ArtworkMiss.afterFailure(null, 1_000L, hasImmediateRetry = true)
        assertEquals(ArtworkMiss(1_450L, false), first)
        val confirmed = ArtworkMiss.afterFailure(first, 1_500L, hasImmediateRetry = true)
        assertEquals(ArtworkMiss(16_500L, true), confirmed)
        assertEquals(ArtworkMiss(16_950L, false),
            ArtworkMiss.afterFailure(confirmed, 16_500L, hasImmediateRetry = true))
        assertEquals(ArtworkMiss(4_450L, false),
            ArtworkMiss.afterFailure(first, 4_000L, hasImmediateRetry = true))
        assertEquals(ArtworkMiss(1_450L, true),
            ArtworkMiss.afterFailure(null, 1_000L, hasImmediateRetry = false))
    }
}
