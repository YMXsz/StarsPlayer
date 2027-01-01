package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class EditorialArtworkGeometryTest {
    @Test fun squareCoverHasAFullWidthEditorialViewportWhenRequested() {
        val g = editorialArtworkGeometry(360f, 800f, 1f, 448f, false)
        assertEquals(360f, g.imageWidth)
        assertEquals(473.2f, g.imageHeight, .1f)
        assertEquals(g.imageHeight, g.blendEnd)
        assertTrue(g.blendStart < g.blendEnd)
    }
    @Test fun portraitArtFillsWholeWidthAndSoftensNearTitle() {
        val g = editorialArtworkGeometry(360f, 800f, .75f, 448f, false)
        assertEquals(360f, g.imageWidth)
        assertEquals(480f, g.imageHeight, .1f)
        assertTrue(g.blendStart > 300f)
        assertTrue(g.blendStart < 448f)
        assertEquals(473.2f, g.blendEnd, .1f)
    }

    @Test fun wideCoverUsesTheTitleDrivenCropViewport() {
        val g = editorialArtworkGeometry(360f, 800f, 16f / 9f, 448f, false)
        assertEquals(360f, g.imageWidth)
        assertEquals(473.2f, g.imageHeight, .1f)
        assertEquals(g.imageHeight, g.blendEnd)
        assertTrue(g.blendStart < g.blendEnd)
    }

    @Test fun allPortraitShapesBlendImmediatelyAroundTheTitle() {
        listOf(.5f, .75f, 1f, 16f / 9f).forEach { aspect ->
            val geometry = editorialArtworkGeometry(360f, 800f, aspect, 448f, false)
            assertEquals(329.2f, geometry.blendStart, .1f)
            assertEquals(473.2f, geometry.blendEnd, .1f)
            assertTrue(geometry.imageHeight >= geometry.blendEnd)
        }
    }
    @Test fun tabletPortraitFeatherStartsLaterAndPreservesTheSameImageAndControlBoundary() {
        for ((width, height, title) in listOf(834f to 1194f to 810f, 1032f to 1376f to 950f).map { Triple(it.first.first, it.first.second, it.second) }) {
            for (special in listOf(false, true)) {
                val aspect = if (special) .75f else 1f
                val old = editorialArtworkGeometry(width, height, aspect, title, false, special)
                val tablet = editorialArtworkGeometry(width, height, aspect, title, false, special, tabletPortrait = true)
                assertEquals(old.imageWidth, tablet.imageWidth, .001f)
                assertEquals(old.imageHeight, tablet.imageHeight, .001f)
                assertEquals(old.blendEnd, tablet.blendEnd, .001f)
                assertTrue(tablet.blendStart > old.blendStart)
                assertTrue(tablet.blendStart < tablet.blendEnd)
            }
        }
    }

    @Test fun oneReversibleViewportMovesFromFittedCardToFullBleed() {
        val geometry = editorialArtworkGeometry(360f, 800f, 1f, 448f, false)
        fun pose(t: Float) = editorialArtworkPose(geometry, 55f, 145f, 250f, 10f, 1f, false, t)
        val card = pose(0f)
        val middle = pose(.5f)
        val full = pose(1f)
        assertEquals(55f, card.left)
        assertEquals(145f, card.top)
        assertEquals(250f, card.width)
        assertEquals(250f, card.height)
        assertEquals(10f, card.corner)
        assertTrue(middle.left in 0f..card.left)
        assertTrue(middle.top in 0f..card.top)
        assertTrue(middle.width in card.width..full.width)
        assertTrue(middle.height in card.height..full.height)
        assertEquals(5f, middle.corner)
        assertEquals(0f, full.left)
        assertEquals(0f, full.top)
        assertEquals(geometry.imageWidth, full.width)
        assertEquals(geometry.imageHeight, full.height)
        assertEquals(0f, full.corner)
        assertEquals(middle, pose(.5f))
    }

    @Test fun transitionStartsAtActualFittedNonSquareArtwork() {
        val g = editorialArtworkGeometry(360f, 800f, .5f, 448f, false)
        val card = editorialArtworkPose(g, 55f, 145f, 250f, 10f, .5f, false, 0f)
        assertEquals(125f, card.width)
        assertEquals(250f, card.height)
        assertEquals(117.5f, card.left)
        assertEquals(145f, card.top)
    }
    @Test fun horizontalOrientationBlendsBeforeRightControls() {
        val g = editorialArtworkGeometry(800f, 360f, .75f, 420f, true)
        assertTrue(g.imageWidth >= 420f)
        assertTrue(g.imageWidth <= 800f)
        assertEquals(360f, g.imageHeight)
        assertTrue(g.blendStart < 420f)
        assertTrue(g.blendEnd <= g.imageWidth)
    }

    @Test fun rotationDeterminesMovieAspect() {
        assertEquals(.75f, rotatedVideoAspect(600, 800, 0)!!, .001f)
        assertEquals(.75f, rotatedVideoAspect(800, 600, 90)!!, .001f)
        assertEquals(1.5f, rotatedVideoAspect(600, 400, 180)!!, .001f)
        assertNull(rotatedVideoAspect(0, 600, 90))
    }

    @Test fun compactPanesAndCollapsedSheetRemainOrdinary() {
        assertEquals(0f, editorialArtworkOpacity(0f, 0f, 1f), .001f)
        assertEquals(0f, editorialArtworkOpacity(1f, 1f, 1f), .001f)
        assertEquals(1f, editorialArtworkOpacity(1f, 0f, 1f), .001f)
        assertTrue(editorialArtworkOpacity(.7f, 0f, 1f) in 0.1f..0.9f)
        assertTrue(editorialArtworkOpacity(1f, .3f, 1f) in 0.1f..0.9f)
    }
    @Test fun specialVideoHasReferenceTallViewportAndExtendedFeather() {
        // A square source also enters this mode when it is moving artwork.
        val g = editorialArtworkGeometry(360f, 800f, 1f, 448f, false, specialArtwork = true)
        assertEquals(360f, g.imageWidth, .01f)
        assertEquals(480f, g.imageHeight, .01f)
        assertEquals(350.4f, g.blendStart, .01f)
        assertEquals(580.8f, g.blendEnd, .01f)
        assertTrue(g.blendEnd > g.imageHeight)
    }

    @Test fun specialLandscapeKeepsCenteredTallPanelAndSurround() {
        val g = editorialArtworkGeometry(932f, 430f, .75f, 470f, true, specialArtwork = true)
        assertEquals(360f, g.imageWidth, 1f)
        assertEquals(480f, g.imageHeight, 1f)
        assertEquals(58f, g.imageLeft, 1f)
        assertTrue(g.blendStart < g.imageLeft + g.imageWidth)
        assertTrue(g.blendEnd > g.imageLeft + g.imageWidth)
        val pose = editorialArtworkPose(g, 55f, 145f, 250f, 10f, .75f, true, 1f)
        assertEquals(g.imageLeft, pose.left, .01f)
    }
}