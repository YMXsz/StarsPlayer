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
    @Test fun previouslyAcceptedGridRemainsTheDefaultBeforeSongSelection() {
        assertEquals(2, DefaultAmlbgPairIndex)
        assertEquals(DefaultAmlbgPairIndex, amlbgPairForSeed(""))
        assertEquals(DefaultAmlbgPairIndex, amlbgPairForSeed(" "))
        assertEquals(2, amlbgMeshPreset(DefaultAmlbgPairIndex, false))
        assertEquals(2, amlbgMeshPreset(DefaultAmlbgPairIndex, true))
    }

    @Test fun preferredPairsHaveExactly97PercentOfTheWeightedBuckets() {
        val counts = (0 until 1000).groupingBy(::amlbgPairForBucket).eachCount()
        assertEquals(mapOf(0 to 10, 1 to 10, 2 to 485, 3 to 485, 4 to 10), counts)
    }

    @Test fun songSelectionIsStableAndUsesEveryOriginalPair() {
        val ids = (1..10000).map(Int::toString)
        val first = ids.map(::amlbgPairForSeed)
        assertEquals(first, ids.map(::amlbgPairForSeed))
        assertEquals((0..4).toSet(), first.toSet())
        val preferred = first.count { it == 2 || it == 3 }
        org.junit.Assert.assertTrue(preferred in 9600..9800)
        org.junit.Assert.assertTrue(first.count { it == 2 } in 4650..5050)
        org.junit.Assert.assertTrue(first.count { it == 3 } in 4650..5050)
    }

    @Test fun fiveOriginalPairsMapToFourDistinctPortraitMeshes() {
        assertEquals(listOf(0,1,2,2,3), (0..4).map { amlbgMeshPreset(it,false) })
        assertEquals(listOf(0,1,2,3,4), (0..4).map { amlbgMeshPreset(it,true) })
    }

    @Test fun originalPortraitAndLandscapeMeshesUseTheirOwnControlPointDensity() {
        val portrait = mx.starsplayer.music.pearfluid.PearMeshMesh.create(true, amlbgMeshPreset(2,false))
        val landscape = mx.starsplayer.music.pearfluid.PearMeshMesh.create(false, amlbgMeshPreset(2,true))
        assertEquals(21 * 21 * 6, portrait.vertices.size)
        assertEquals(20 * 20 * 6, portrait.indices.size)
        assertEquals(33 * 33 * 6, landscape.vertices.size)
        assertEquals(32 * 32 * 6, landscape.indices.size)
        val sharedPortrait = mx.starsplayer.music.pearfluid.PearMeshMesh.create(true, amlbgMeshPreset(3,false))
        org.junit.Assert.assertArrayEquals(portrait.vertices, sharedPortrait.vertices, 0f)
        val otherLandscape = mx.starsplayer.music.pearfluid.PearMeshMesh.create(false, amlbgMeshPreset(3,true))
        org.junit.Assert.assertFalse(landscape.vertices.contentEquals(otherLandscape.vertices))
    }
}