package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricifyOriginalPortraitTest {
    @Test fun originalScrimAndClampsDoNotUsePerAlbumTint() {
        assertEquals(lyricifyRgb(18, 18, 18), lyricifyPortraitArtworkColor(lyricifyRgb(0, 0, 0)))
        assertEquals(lyricifyRgb(153, 153, 153), lyricifyPortraitArtworkColor(lyricifyRgb(255, 255, 255)))
        val purple = lyricifyPortraitArtworkColor(lyricifyRgb(94, 76, 158))
        assertTrue((purple and 255) > (purple ushr 16 and 255))
    }

    @Test fun blendedOriginalWhiteIsLightButWarmBaseStillDominates() {
        val white = lyricifyPortraitArtworkColor(lyricifyRgb(255, 255, 255), darken = false)
        assertEquals(lyricifyRgb(247, 247, 247), white)
        val base = intArrayOf(184, 146, 118)
        val mixed = base.map { it + (247 - it) * LyricifyPortraitMaterialOpacity }
        assertTrue(mixed[0] - mixed[2] > 35f)
        assertTrue(mixed[2] > 170f)
        assertTrue(LyricifyPortraitMaterialOpacity < .5f)
    }

    @Test fun unscreenedArtworkKeepsItsOwnColorDifferences() {
        val warm = lyricifyPortraitArtworkColor(lyricifyRgb(211, 139, 104), darken = false)
        val cool = lyricifyPortraitArtworkColor(lyricifyRgb(98, 136, 201), darken = false)
        assertTrue((warm ushr 16 and 255) > (warm and 255) + 85)
        assertTrue((cool and 255) > (cool ushr 16 and 255) + 85)
    }

    @Test fun paleColorsAndDarkerRegionsStandApartWithoutTintingNeutralGray() {
        val mauve = lyricifyPortraitArtworkColor(lyricifyRgb(151, 136, 159), darken = false)
        assertTrue((mauve and 255) - (mauve ushr 8 and 255) >= 32)
        val gray = lyricifyPortraitArtworkColor(lyricifyRgb(110, 110, 110), darken = false)
        val red = gray ushr 16 and 255
        assertTrue(red in 102..105)
        assertEquals(lyricifyRgb(red, red, red), gray)
    }

    @Test fun regionPrefilterPreservesWarmAndCoolFieldsWithoutCopyingTinyDetails() {
        val side = 32
        val blue = lyricifyRgb(46, 117, 186)
        val gold = lyricifyRgb(220, 170, 78)
        val source = IntArray(side * side) { if (it % side < 16) blue else gold }
        val i = 16 * side + 4
        source[i] = lyricifyRgb(255, 255, 255)
        val filtered = lyricifyPortraitCoverRegions(source, side)
        fun red(pixel: Int) = pixel ushr 16 and 255
        assertTrue(red(filtered[i]) < 75)
        assertTrue(red(filtered[16 * side + 13]) < 65)
        assertTrue(red(filtered[16 * side + 18]) > 200)
        assertTrue(red(filtered[16 * side + 15]) in 69..150)
        val neutral = lyricifyRgb(124, 124, 124)
        assertTrue(lyricifyPortraitCoverRegions(IntArray(side * side) { neutral }, side).all { it == neutral })
    }

    @Test fun originalBlurNormalizesEdgesAndSoftensDistinctRegions() {
        val blur = LyricifyPortraitGaussian(36, 64)
        val solid = lyricifyRgb(62, 87, 119)
        val uniform = IntArray(36 * 64) { solid }
        blur.apply(uniform, 1080f, 2400f)
        assertTrue(uniform.all { it == solid })
        val blue = lyricifyRgb(37, 52, 160)
        val edge = IntArray(36 * 64) { if (it % 36 < 18) solid else blue }
        blur.apply(edge, 1080f, 2400f)
        assertTrue(edge[17] != solid && edge[18] != blue)
        assertTrue((edge[17] and 255) < (edge[18] and 255))
    }
}