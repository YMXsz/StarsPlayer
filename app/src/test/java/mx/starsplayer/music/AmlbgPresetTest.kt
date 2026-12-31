package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class AmlbgPresetTest {
    @Test fun actualDrawableDimensionsTakePriorityOverCachedViewSize() {
        assertEquals(1260, amlbgDrawableDimension(1260, 630))
        assertEquals(2800, amlbgDrawableDimension(2800, 1400))
        assertEquals(1261, amlbgDrawableDimension(null, 1261))
        assertEquals(1400, amlbgDrawableDimension(0, 1400))
        assertEquals(1, amlbgDrawableDimension(null, 0))
    }
    @Test fun restoredFixedGridMatchesThePreviouslyAcceptedPairInBothOrientations() {
        assertEquals(2, FixedAmlbgPairIndex)
        assertEquals(2, amlbgMeshPreset(FixedAmlbgPairIndex, false))
        assertEquals(2, amlbgMeshPreset(FixedAmlbgPairIndex, true))
    }

    @Test fun fiveOriginalPairsMapToFourDistinctPortraitMeshes() {
        assertEquals(listOf(0,1,2,2,3), (0..4).map { amlbgMeshPreset(it,false) })
        assertEquals(listOf(0,1,2,3,4), (0..4).map { amlbgMeshPreset(it,true) })
    }
}