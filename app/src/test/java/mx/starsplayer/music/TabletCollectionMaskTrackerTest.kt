package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletCollectionMaskTrackerTest {
    @Test fun upwardSpringCanCoverTitleWithoutLogicalScroll() {
        val normalTop = 120
        val titleBottom = 96
        assertFalse(itemOverlapsTopMask(normalTop, 56, titleBottom))
        val moving = itemOverlapsTopMask(normalTop - 46, 56, titleBottom)
        assertTrue(tabletCollectionMaskPresence(moving, sampling = true, ordinaryOverlap = false))
        assertFalse(tabletCollectionMaskPresence(false, sampling = true, ordinaryOverlap = false))
    }

    @Test fun downwardSpringCanUncoverTitleDespiteLogicalScroll() {
        assertFalse(tabletCollectionMaskPresence(false, sampling = true, ordinaryOverlap = true))
        assertTrue(tabletCollectionMaskPresence(true, sampling = true, ordinaryOverlap = true))
    }

    @Test fun normalLayoutStillWorksBeforeRowsMeasureAndAfterSpringSettles() {
        assertTrue(tabletCollectionMaskPresence(null, sampling = true, ordinaryOverlap = true))
        assertFalse(tabletCollectionMaskPresence(null, sampling = true, ordinaryOverlap = false))
        assertTrue(tabletCollectionMaskPresence(false, sampling = false, ordinaryOverlap = true))
        assertFalse(tabletCollectionMaskPresence(false, sampling = false, ordinaryOverlap = false))
    }
}