package mx.starsplayer.music

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class AlbumPaletteTest {
    private val side = 48
    private fun cover(color: (x: Int, y: Int) -> Int): List<Int> =
        albumPalette(IntArray(side * side) { color(it % side, it / side) }, side)

    private fun red(pixel: Int) = pixel ushr 16 and 255
    private fun green(pixel: Int) = pixel ushr 8 and 255
    private fun blue(pixel: Int) = pixel and 255
    private fun luma(pixel: Int) = .299 * red(pixel) + .587 * green(pixel) + .114 * blue(pixel)
    private fun chroma(pixel: Int) = maxOf(red(pixel), green(pixel), blue(pixel)) - minOf(red(pixel), green(pixel), blue(pixel))

    @Test fun blueVioletWinsOverSmallWarmAndWhiteAccents() {
        val colors = cover { x, y ->
            when {
                x < 5 && y < 6 -> 0xFFFF5529.toInt()
                x > 37 && y in 18..29 -> 0xFFF4EEF1.toInt()
                x < 24 -> 0xFF5965AC.toInt()
                else -> 0xFF687CC4.toInt()
            }
        }
        assertEquals(6, colors.size)
        assertTrue(colors.all { blue(it) > red(it) + 38 })
        assertTrue(blue(colors[1]) > blue(colors[0]))
        assertTrue(luma(colors[4]) + 14 < luma(colors[0]))
    }

    @Test fun lightInkArtworkBecomesWarmGrayRatherThanAnAccentTint() {
        val colors = cover { x, y ->
            when {
                x in 17..28 && y in 8..35 -> 0xFF262221.toInt()
                x < 4 && y < 4 -> 0xFFFF1207.toInt()
                else -> 0xFFFDFCF7.toInt()
            }
        }
        assertTrue(luma(colors[0]) > 130)
        assertTrue(luma(colors[4]) > 85)
        assertTrue(colors.all { chroma(it) < 15 })
    }

    @Test fun tealAndRedKeepDifferentDepthAndChroma() {
        val teal = cover { x, y -> when {
            y < 11 -> 0xFF24605A.toInt()
            x > 25 -> 0xFF83BBB8.toInt()
            else -> 0xFF4E9A90.toInt()
        } }
        val red = cover { x, y -> when {
            x < 14 && y > 31 -> 0xFFF4E0CD.toInt()
            x > 36 && y < 21 -> 0xFF3C3766.toInt()
            else -> 0xFFAA453E.toInt()
        } }
        assertTrue(teal.all { green(it) > red(it) + 28 && abs(green(it) - blue(it)) < 28 })
        assertTrue(red.all { red(it) > green(it) + 21 && red(it) > blue(it) + 21 })
        assertTrue(luma(teal[4]) < luma(teal[0]) * .65)
        assertTrue(chroma(red[4]) < chroma(red[0]) * .65)
    }

    @Test fun wholeArtworkKeepsMixedDarkCoverDarkAndDoesNotDependOnPosition() {
        val art = IntArray(side * side) { if (it / side <= 26) 0xFF132943.toInt() else 0xFFBBC4D2.toInt() }
        val detail = albumDetailSurface(art)
        assertTrue(albumUsesDarkChrome(detail))
        assertEquals(detail, albumDetailSurface(art.reversedArray()))
    }

    @Test fun albumDetailUsesMostFrequentColorGroupInsteadOfBrightestOrWholeImageAverage() {
        val paper = 0xFFFDFCF7.toInt()
        val art = IntArray(side * side) { i ->
            when (i % 12) {
                in 0..4 -> paper
                in 5..8 -> 0xFF5597E5.toInt()
                in 9..10 -> 0xFFA39BDA.toInt()
                else -> 0xFFFFEDCA.toInt()
            }
        }
        assertEquals(paper, wholeAlbumCoverColor(art))
        assertFalse(albumUsesDarkChrome(albumDetailSurface(art)))
    }

    @Test fun adjacentBucketsVoteTogetherAndPreserveActualWarmBlack() {
        val art = IntArray(100) { i ->
            when (i) {
                in 0..29 -> 0xFF0B0804.toInt()
                in 30..59 -> 0xFF0C0905.toInt()
                in 60..94 -> 0xFF8C62C2.toInt()
                else -> 0x00FFFFFF
            }
        }
        // Large neighboring bins beat this single saturated bin after smoothing.
        assertEquals(0xFF0C0905.toInt(), wholeAlbumCoverColor(art))
        assertNull(wholeAlbumCoverColor(intArrayOf(0x00FFFFFF)))
    }

    @Test fun continuousBackdropAroundIllustratedSubjectWinsOverItsLargerCenter() {
        val yellow = 0xFFFCCE65.toInt()
        val brown = 0xFF725E57.toInt()
        val n = 80
        val art = IntArray(n * n) { i ->
            val x = i % n
            val y = i / n
            if (x < 8 || x >= n - 8 || y < 8) yellow else brown
        }
        assertEquals(brown, wholeAlbumCoverColor(art))
        assertEquals(yellow, albumArtworkBackdrop(art, n))
    }

    @Test fun interruptedBackdropOnThreeSidesBeatsTheLargerSingleSideAccent() {
        val golden = 0xFFFDC75A.toInt()
        val brown = 0xFF705C53.toInt()
        val ink = 0xFF1C3C58.toInt()
        val n = 80
        val art = IntArray(n * n) { i ->
            val x = i % n
            val y = i / n
            when {
                (y < 7 && (x in 9..19 || x in 38..49)) ||
                    (x < 7 && (y in 8..17 || y in 37..50)) ||
                    (x >= n - 7 && y in 15..37) -> golden
                y >= n - 8 -> brown
                x < 8 || x >= n - 8 || y < 8 -> when ((x + y) % 4) {
                    0 -> 0xFF91CA33.toInt()
                    1 -> 0xFFDEC8E1.toInt()
                    2 -> 0xFF7953C4.toInt()
                    else -> 0xFF29BED5.toInt()
                }
                else -> ink
            }
        }
        assertEquals(ink, wholeAlbumCoverColor(art))
        assertEquals(golden, albumArtworkBackdrop(art, n))
    }

    @Test fun disconnectedMarginColorsDoNotReplaceTheWholeCover() {
        val subject = 0xFF4D5991.toInt()
        val red = 0xFFE4392A.toInt()
        val n = 80
        val art = IntArray(n * n) { i ->
            val x = i % n
            val y = i / n
            when {
                x < 2 || y < 2 || x >= n - 2 || y >= n - 2 -> red
                y < 8 -> 0xFFF2D658.toInt()
                x < 8 -> 0xFFE9534A.toInt()
                x >= n - 8 -> 0xFF6CBD42.toInt()
                y >= n - 8 -> 0xFF59C9DE.toInt()
                else -> subject
            }
        }
        assertEquals(subject, albumArtworkBackdrop(art, n))
    }

    @Test fun portraitUsesTheAreaThatMeetsContentAndDoesNotReclassifySquareCovers() {
        val paper = 0xFFFEFFFF.toInt()
        val blue = 0xFF172AB3.toInt()
        val n = 80
        val art = IntArray(n * n) { i -> if (i / n >= 61) paper else blue }
        assertFalse(albumArtworkUsesPortraitBackdrop(768, 768))
        assertFalse(albumArtworkUsesPortraitBackdrop(768, 840))
        assertTrue(albumArtworkUsesPortraitBackdrop(2048, 2732))
        assertEquals(blue, albumArtworkBackdrop(art, n))
        assertEquals(paper, albumArtworkBackdrop(art, n, portrait = true))
    }

    @Test fun diffuseBrightPigmentIsSoftenedWithoutDesaturatingPaper() {
        val n = 80
        val bright = 0xFFFFED00.toInt()
        val toned = albumArtworkBackdrop(IntArray(n * n) { bright }, n)!!
        assertTrue(chroma(toned) < chroma(bright))
        assertTrue(red(toned) > 200 && green(toned) > 175 && blue(toned) < 60)
        val white = 0xFFFEFEFA.toInt()
        assertEquals(white, albumArtworkBackdrop(IntArray(n * n) { white }, n))
    }

    @Test fun largeRedFamilyWinsOverConcentratedWhiteHighlights() {
        val paper = 0xFFF7F4F5.toInt()
        val reds = intArrayOf(0xFF81121B.toInt(), 0xFFA32437.toInt(), 0xFFD5352A.toInt(), 0xFFE05255.toInt())
        val n = 90
        val art = IntArray(n * n) { i ->
            val x = i % n
            val y = i / n
            if (x < 9 || x >= n - 9 || y < 9 || y >= n - 9 || (x + y) % 5 < 2) paper
            else reds[(3 * x + y) % reds.size]
        }
        assertEquals(paper, wholeAlbumCoverColor(art))
        val ground = albumArtworkBackdrop(art, n)!!
        assertTrue(red(ground) > green(ground) + 75 && red(ground) > blue(ground) + 65)
    }

    @Test fun saturatedBannerDoesNotTurnAnOtherwisePaleCoverOrange() {
        val paper = 0xFFFEFAF2.toInt()
        val orange = 0xFFC55D1A.toInt()
        val n = 90
        val art = IntArray(n * n) { if (it / n < 32) orange else paper }
        assertEquals(paper, albumArtworkBackdrop(art, n))
    }

    @Test fun transparentCoverUsesExistingNoArtworkPalette() {
        assertEquals(defaultAlbumPalette, albumPalette(IntArray(side * side) { 0x00ff2200 }, side))
    }
}
