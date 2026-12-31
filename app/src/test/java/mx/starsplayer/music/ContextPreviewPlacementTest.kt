package mx.starsplayer.music

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextPreviewPlacementTest {
    @Test fun allExpandedInformationCardsShareRadiusWithoutChangingSourceGeometry() {
        // Flat song row, slightly rounded dragged row, album cover, and mini strip.
        for (source in listOf(0.dp, 6.dp, 8.dp, 26.dp)) {
            assertEquals(source, contextInfoCardRadius(source, 0f))
            assertEquals(24.dp, contextInfoCardRadius(source, 1f))
            assertEquals((source + 24.dp) / 2, contextInfoCardRadius(source, .5f))
        }
        assertEquals(8.dp, contextInfoCardRadius(8.dp, -0.1f))
        assertEquals(24.dp, contextInfoCardRadius(8.dp, 1.1f))
    }

    @Test fun cardAndMenuShareCenterAndStayWithinSafePortrait() {
        val safe = Rect(0f, 24f, 360f, 760f)
        val result = contextualPreviewPlacement(Rect(18f, 710f, 342f, 752f), safe,
            244f, 100f, 204f, 430f, 12f, 12f)
        assertEquals(result.card.center.x, result.menuLeft + 204f / 2f, 0.01f)
        assertTrue(result.card.top >= 36f)
        assertTrue(result.card.bottom + 12f + result.menuHeight <= 748f)
    }

    @Test fun pinnedCardAndMenuWithMatchedWidthsHaveIdenticalSideEdges() {
        val safe = Rect(0f, 24f, 360f, 760f)
        val result = contextualPreviewPlacement(Rect(126f, 118f, 234f, 226f), safe,
            204f, 100f, 204f, 182f, 12f, 12f)
        assertEquals(204f, result.card.width, 0.01f)
        assertEquals(result.card.left, result.menuLeft, 0.01f)
        assertEquals(result.card.right, result.menuLeft + 204f, 0.01f)
    }

    @Test fun pinnedAlbumWideCardKeepsMenuOnItsRightEdge() {
        val safe = Rect(0f, 24f, 360f, 760f)
        val result = contextualPreviewPlacement(Rect(240f, 118f, 348f, 226f), safe,
            280f, 100f, 204f, 224f, 12f, 12f, alignMenuRight = true)
        assertEquals(result.card.right, result.menuLeft + 204f, 0.01f)
        assertTrue(result.menuLeft > result.card.left)
    }

    @Test fun shortViewportCapsScrollableMenuBeforeItOverlapsPreview() {
        val safe = Rect(0f, 0f, 760f, 320f)
        val result = contextualPreviewPlacement(Rect(620f, 244f, 740f, 300f), safe,
            244f, 100f, 204f, 420f, 12f, 12f)
        assertEquals(184f, result.menuHeight, 0.01f)
        assertTrue(result.card.left >= 12f && result.card.right <= 748f)
    }

    @Test fun queueContextUsesMoveNotInsert() {
        val commands = songMenuCommands(true, false, true, true, false,
            canPlayLater = true, moveToTop = true, queueContext = true)
        assertTrue(SongMenuCommand.MoveToTop in commands)
        assertTrue(SongMenuCommand.InsertNext !in commands && SongMenuCommand.PlayLater !in commands)
    }

    @Test fun songDragRetainsRowHeightAndCoverDragIsSquare() {
        val source = Rect(0f, 210f, 360f, 260f)
        val target = Rect(70f, 100f, 290f, 200f)
        val drag = Offset(20f, 50f)
        val row = contextDraggedBounds(ContextPreviewKind.Song, source, target, drag)
        assertEquals(source.height, row.height, .01f)
        assertEquals(source.width * .62f, row.width, .01f)
        assertEquals(target.center + drag, row.center)
        val album = Rect(20f, 200f, 160f, 370f)
        val cover = contextDraggedBounds(ContextPreviewKind.Cover, album, target, drag)
        assertEquals(140f * .62f, cover.width, .01f)
        assertEquals(cover.width, cover.height, .01f)
        assertEquals(Rect(20f, 200f, 160f, 340f), contextCoverBounds(album))
    }

    @Test fun miniDragCannotMoveHorizontallyAndChangesSizeTowardOrigin() {
        val source = Rect(10f, 700f, 350f, 750f)
        val target = Rect(50f, 100f, 310f, 200f)
        val top = contextDraggedBounds(ContextPreviewKind.Mini, source, target, Offset(100f, 0f))
        val bottom = contextDraggedBounds(ContextPreviewKind.Mini, source, target, Offset(-80f, 500f), ContextMiniCompactScale)
        assertEquals(target.center.x, top.center.x, .01f)
        assertEquals(target.center.x, bottom.center.x, .01f)
        assertTrue(bottom.width < top.width)
        assertTrue(bottom.height < top.height)
        assertEquals(target.width / target.height, bottom.width / bottom.height, .01f)
    }

    @Test fun miniScaleFollowsMeasuredDistanceAndDropBoundaryRemainsAtHalfScreen() {
        // Widths measured directly in the 640px-high reference recording.
        val start = 201f
        val mid = 320f
        val measured = listOf(201f to 172f, 227.5f to 164f, 281f to 149f,
            318f to 139f, 357.5f to 127f, 378f to 121f, 424f to 120f)
        for ((center, expectedWidth) in measured) {
            assertEquals(expectedWidth, 172f * contextMiniDragScale(center, start, mid), 1.6f)
        }
        assertEquals(1f, contextMiniDragScale(100f, start, mid), .001f)
        assertEquals(.70f, contextMiniDragScale(550f, start, mid), .001f)
        assertTrue(contextMiniReturnsToMenu(319.99f, mid))
        assertTrue(!contextMiniReturnsToMenu(320f, mid))
        assertEquals(contextMiniDragScale(281f, start, mid), contextMiniDragScale(281f, start, mid), .001f)
    }
    @Test fun miniLandingNeverFadesBothSurfacesOrRevealsSourceBeforeLanding() {
        for (i in 0..1000) {
            val f = contextMiniLandingFrame(i / 1000f)
            if (f.sourceHidden > 0f) assertEquals(1f, f.proxyAlpha, .0001f)
            if (f.proxyAlpha < 1f) assertEquals(0f, f.sourceHidden, .0001f)
            if (f.flight > 0f) assertEquals(1f, f.sourceHidden, .0001f)
        }
    }

    @Test fun miniHandoffIgnoresSpringOvershootAfterLanding() {
        val clock = ContextMiniProgress()
        assertEquals(1f, clock.sample(1.03f, true), .0001f)
        assertEquals(1f, clock.sample(.99f, true), .0001f)
        assertEquals(.10f, clock.sample(.10f, false), .0001f)
        assertEquals(0f, clock.sample(-.04f, false), .0001f)
        assertEquals(0f, clock.sample(.025f, false), .0001f)
        assertEquals(0f, contextMiniLandingFrame(clock.sample(.01f, false)).sourceHidden, .0001f)
    }

    @Test fun miniLayerScalingIsSpatialAndRestoresOriginalAtLanding() {
        val start = 201f
        val mid = 320f
        assertEquals(1f, contextMiniLayerScale(start, 400f, mid, 1f, 0f), .0001f)
        assertEquals(1f, contextMiniLayerScale(start, 400f, mid, 0f, 1f), .0001f)
        assertEquals(.70f, contextMiniLayerScale(start, 400f, mid, 1f, 1f), .0001f)
        val halfWay = (mid * 2f * ContextMiniCompactEndScreenFraction - start) / 2f
        assertEquals(.85f, contextMiniLayerScale(start, halfWay, mid, 1f, 1f), .0001f)
        assertEquals(contextMiniLayerScale(start, halfWay, mid, 1f, 1f),
            contextMiniLayerScale(start, 2f * halfWay, mid, .5f, 1f), .0001f)
        // Reversing to the same center exactly restores the same size.
        assertEquals(contextMiniLayerScale(start, 80f, mid, 1f, 1f),
            contextMiniDragScale(start + 80f, start, mid), .0001f)
    }
    @Test fun miniUpperReleaseReturnsToMenuWhileLowerReleaseCloses() {
        val source = ContextPreviewSource()
        var closes = 0
        source.attach(Rect(50f, 100f, 310f, 200f), ContextPreviewKind.Mini, miniMidY = 400f) { closes++ }
        source.dragBy(Offset(100f, 200f))
        source.finishDrag()
        assertEquals(0, closes)
        assertTrue(source.returningToMenu)
        assertTrue(!source.dragging)
        source.finishMenuReturn()
        assertEquals(Offset.Zero, source.dragOffset)
        assertTrue(!source.returningToMenu)
        source.dragBy(Offset(100f, 300f))
        source.finishDrag()
        assertEquals(1, closes)
        assertTrue(!source.returningToMenu)
    }
    @Test fun artistSubtitleUsesNaturalHeightExceptDuringDragAway() {
        assertEquals(null, contextArtistSubtitleHeightLimit(1f, 1f, 1f))
        assertEquals(null, contextArtistSubtitleHeightLimit(1f, 1f, 1.5f))
        assertEquals(9.dp, contextArtistSubtitleHeightLimit(.5f, 1f, 1f))
        assertEquals(13.5.dp, contextArtistSubtitleHeightLimit(.5f, 1f, 1.5f))
        assertEquals(0.dp, contextArtistSubtitleHeightLimit(0f, 1f, 1f))
    }
}
