package mx.starsplayer.music

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class AmlbgWorkingViewportTest {
    @Test fun physicalPhoneUsesExactlyTheOriginalQuarterLogicalSize() {
        assertEquals(IntSize(90, 200), amlbgWorkingViewport(1260, 2800, 3.5f))
        assertEquals(IntSize(200, 90), amlbgWorkingViewport(2800, 1260, 3.5f))
        assertEquals(IntSize(100, 225), amlbgWorkingViewport(1080, 2430, 2.7f))
    }
    @Test fun physicalTabletRetainsTheHandsetRelativeBlurAtNativeAspect() {
        assertEquals(IntSize(90, 160), amlbgWorkingViewport(1440, 2560, 1.5f))
        assertEquals(IntSize(160, 90), amlbgWorkingViewport(2560, 1440, 1.5f))
        assertEquals(IntSize(90, 120), amlbgWorkingViewport(1536, 2048, 2f))
        assertEquals(IntSize(120, 90), amlbgWorkingViewport(2752, 2064, 264f / 160f))
    }
    @Test fun actualHandsetAndFourByThreeTabletKeepDifferentLandscapeProjections() {
        val handset = amlbgDrawableAspect(2800, 1260)
        val tablet = amlbgDrawableAspect(2752, 2064)
        assertEquals(1f, amlbgArtworkProjectionScale(handset, true), 0f)
        assertEquals(2800f / 1260f, amlbgArtworkProjectionScale(handset, false), .0001f)
        assertEquals(1f, amlbgArtworkProjectionScale(tablet, true), 0f)
        assertEquals(4f / 3f, amlbgArtworkProjectionScale(tablet, false), .0001f)
        assertEquals(4f / 3f, amlbgArtworkProjectionScale(amlbgDrawableAspect(2064,2752), true), .0001f)
        assertEquals(1f, amlbgArtworkProjectionScale(amlbgDrawableAspect(2064,2752), false), 0f)
    }
    @Test fun tabletThresholdAndDegenerateSizesStayWellDefined() {
        assertEquals(IntSize(150, 225), amlbgWorkingViewport(599, 900, 1f))
        assertEquals(IntSize(90, 135), amlbgWorkingViewport(600, 900, 1f))
        assertEquals(IntSize(1, 1), amlbgWorkingViewport(0, 0, 0f))
    }
}