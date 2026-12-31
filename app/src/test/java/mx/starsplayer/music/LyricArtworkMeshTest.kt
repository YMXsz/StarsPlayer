package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricArtworkMeshTest {
    @Test fun thumbnailPreservesTheTwoSourceColorsBeforeRotationAndBlur() {
        val side = 48
        val red = 0xffac2b43.toInt()
        val blue = 0xff436fb1.toInt()
        val cover = IntArray(side * side) { if (it % side < side / 2) red else blue }
        val texture = lyricifyArtworkPixels(cover, side, red)
        val mid = LyricTextureSide * LyricTextureSide / 2
        assertEquals(red, texture[mid])
        assertEquals(blue, texture[mid + LyricTextureSide - 1])
    }

    @Test fun structuredSubdivisionGivesTwentyAndThirtyTwoCells() {
        val flat = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
        val actual = lyricifySubdivide(flat)
        assertEquals(18, actual.size)
        assertEquals(.5f, actual[8], 0f)
        assertEquals(.5f, actual[9], 0f)
        assertEquals(21, LyricifyArtworkMesh(false).side)
        assertEquals(33, LyricifyArtworkMesh(true).side)
    }

    @Test fun everyTriangleKeepsItsWindingAcrossBothPortraitAndLandscapeMorphs() {
        for (landscape in listOf(false, true)) {
            val mesh = LyricifyArtworkMesh(landscape)
            val v = mesh.vertices
            for (step in 0..96) {
                mesh.update(1f, 1f, step / 9.6f, 36, 64)
                assertTrue(v.all(Float::isFinite))
                var i = 0
                while (i < mesh.triangles.size) {
                    val a = mesh.triangles[i++].toInt() * 2
                    val b = mesh.triangles[i++].toInt() * 2
                    val c = mesh.triangles[i++].toInt() * 2
                    assertTrue((v[b] - v[a]) * (v[c+1] - v[a+1]) - (v[b+1] - v[a+1]) * (v[c] - v[a]) < 0f)
                }
            }
        }
    }

    @Test fun geometryMorphsWhileSamplingTheSameBlurredMaterialCoordinates() {
        val mesh = LyricifyArtworkMesh(false)
        mesh.update(1f, 1f, 2.5f, 36, 64)
        val atFrom = mesh.vertices.copyOf()
        val uv = mesh.textureCoordinates.copyOf()
        mesh.update(1f, 1f, 7.5f, 36, 64)
        assertTrue(atFrom.indices.any { kotlin.math.abs(mesh.vertices[it] - atFrom[it]) > .07f })
        assertTrue(mesh.textureCoordinates.contentEquals(uv))
        assertEquals(0f, lyricifyMeshMix(2.5f), .00001f)
        assertEquals(1f, lyricifyMeshMix(7.5f), .00001f)
    }

    @Test fun portraitReflectsOnlyTheMeshAndLeavesAlbumCoordinatesUntouched() {
        val native = LyricifyArtworkMesh(false, false)
        val mirror = LyricifyArtworkMesh(false)
        for (seconds in listOf(.8f, 2.5f, 4f, 7.5f)) {
            native.update(1f, 1f, seconds, 36, 64)
            mirror.update(1f, 1f, seconds, 36, 64)
            for (row in 0 until mirror.side) for (col in 0 until mirror.side) {
                val i = (row * mirror.side + col) * 2
                val reflected = (row * mirror.side + mirror.side - 1 - col) * 2
                assertEquals(1f - native.vertices[reflected], mirror.vertices[i], .00001f)
                assertEquals(native.vertices[reflected + 1], mirror.vertices[i + 1], .00001f)
            }
            assertTrue(native.textureCoordinates.contentEquals(mirror.textureCoordinates))
        }
    }

    @Test fun theLyricifyUnderlayCenterCropsAndNeverDistortsArtworkAspect() {
        fun assertFill(view: Float, artwork: Float, expectedX: Float, expectedY: Float) {
            val x = lyricifyUnderlayScale(view, artwork, horizontal = true)
            val y = lyricifyUnderlayScale(view, artwork, horizontal = false)
            assertEquals(expectedX, x, .0001f)
            assertEquals(expectedY, y, .0001f)
            assertEquals(artwork, view * x / y, .0001f)
            assertTrue(x >= 1f && y >= 1f)
        }
        assertFill(.45f, 1f, 1f / .45f, 1f)
        assertFill(2f, 1f, 1f, 2f)
        assertFill(.5f, .75f, 1.5f, 1f)
        assertFill(1f, 1f, 1f, 1f)
    }

    @Test fun gaussianSoftensLayerEdgesWithoutChangingAFlatColor() {
        val red = 0xffc52e22.toInt()
        val blue = 0xff2232cf.toInt()
        val source = IntArray(32) { if (it < 16) red else blue }
        val result = IntArray(32)
        lyricifyBlurPass(source, result, 32, 1, true)
        assertEquals(red, result.first())
        assertEquals(blue, result.last())
        assertTrue(result[15] != red && result[15] != blue)
        assertTrue((lyricifyTreatColor(red) ushr 16 and 255) < (red ushr 16 and 255))
    }

    @Test fun blurredHighlightsCanBeGrayPurpleButTheShadowsStayDeepRed() {
        val red = lyricifyRgb(145, 65, 60)
        val coolSource = lyricifyRgb(118, 105, 134)
        val warmSource = lyricifyRgb(135, 104, 64)
        val dimSource = lyricifyRgb(82, 27, 30)
        val cool = lyricifyBlendWithBase(coolSource, red, .65f)
        val warm = lyricifyBlendWithBase(warmSource, red, .65f)
        val shadow = lyricifyBlendWithBase(dimSource, red, .65f)
        fun r(c: Int) = c ushr 16 and 255
        fun g(c: Int) = c ushr 8 and 255
        fun b(c: Int) = c and 255
        assertTrue(b(cool) >= g(cool) + 14)
        assertTrue(g(cool) >= g(shadow) + 25)
        assertTrue(r(shadow) >= g(shadow) + 45)
        assertTrue(g(warm) - b(warm) < 14)
        val bottom = lyricifyBlendWithBase(coolSource, red, 1f)
        assertTrue(g(bottom) < g(cool))
    }

    @Test fun blueAlbumsDoNotInheritTheRedAlbumHighlightAdjustment() {
        val blueBase = lyricifyRgb(55, 80, 145)
        val color = lyricifyBlendWithBase(lyricifyRgb(124, 124, 124), blueBase, .5f)
        assertTrue((color and 255) > (color ushr 16 and 255) + 25)
    }

    @Test fun lyricifyPulseFollowsPeaksAndResetsImmediatelyWhenOwnOutputStops() {
        val pulse = LyricifyPulseEnvelope()
        val first = pulse.update(0f, true, .75f, .75f, .75f, .75f)
        val peak = pulse.update(.033f, true, .75f, .75f, .75f, .75f)
        assertTrue(peak > first && first > 1f && peak < 1.18f)
        assertTrue(pulse.update(.066f, true, 0f, 0f, 0f, 0f) > 1f)
        assertEquals(1f, pulse.update(.066f, false, 1f, 1f, 1f, 1f), 0f)
        assertEquals(1f, pulse.update(.10f, true, 0f, 0f, 0f, 0f), 0f)
    }

    @Test fun fullAccentHasAVisibleButBoundedScaleAndSettles() {
        val pulse = LyricifyPulseEnvelope()
        var max = 1f
        repeat(8) { i -> max = maxOf(max, pulse.update(i / 30f, true, 1f, 1f, 1f, 1f)) }
        assertTrue(max in 1.15f..1.18001f)
        repeat(20) { i -> pulse.update((i + 8) / 30f, true, 0f, 0f, 0f, 0f) }
        assertTrue(pulse.update(1f, true, 0f, 0f, 0f, 0f) < 1.002f)
    }

    @Test fun moderateMeasuredAccentIsVisibleWithoutIncreasingTheMaximum() {
        val pulse = LyricifyPulseEnvelope()
        repeat(15) { i -> pulse.update(i / 30f, true, .25f, .25f, .25f, .25f) }
        val scale = pulse.update(.51f, true, .25f, .25f, .25f, .25f)
        // SharedFluidRenderer uses .45 of this scale delta in texture coordinates.
        assertTrue((scale - 1f) * .45f in .033f..0.081f)
        pulse.update(.52f, false, 1f, 1f, 1f, 1f)
        assertEquals(1f, pulse.update(.56f, true, .02f, .02f, .02f, .02f), 0f)
    }

    @Test fun onlyAnAudibleAccentProducesPressure() {
        assertEquals(0f, lyricPulsePressure(0f), 0f)
        assertEquals(0f, lyricPulsePressure(.08f), 0f)
        assertTrue(lyricPulsePressure(.55f) > .8f)
    }

    @Test fun rotatingCropsUseOppositeQuartersEvenForOddNonSquareArtwork() {
        assertEquals(listOf(0, 0, 15, 10), lyricCoverQuarterBounds(31, 21, false).toList())
        assertEquals(listOf(15, 10, 31, 21), lyricCoverQuarterBounds(31, 21, true).toList())
        assertEquals(listOf(0, 0, 1, 1), lyricCoverQuarterBounds(1, 1, true).toList())
    }
}
