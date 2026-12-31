package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LibraryChromeTest {
    @Test fun releaseOnlyCollapsesBeyondOneTitleHeight() {
        assertEquals(HeadingTarget.Follow, releaseHeading(0f, 44f))
        assertEquals(HeadingTarget.Return, releaseHeading(24f, 44f))
        assertEquals(HeadingTarget.Return, releaseHeading(44f, 44f))
        assertEquals(HeadingTarget.Collapse, releaseHeading(45f, 44f))
        assertEquals(HeadingTarget.Return, releaseHeading(45f, 60f))
    }

    @Test fun rootWaitsForReleaseWhileSubpageSnapsDuringTheDrag() {
        assertEquals(HeadingTarget.Follow, headingTargetDuringDrag(HeadingTarget.Collapse, false, HeadingTarget.Follow))
        assertEquals(HeadingTarget.Collapse, headingTargetDuringDrag(HeadingTarget.Collapse, true, HeadingTarget.Follow))
        assertEquals(HeadingTarget.Follow, headingTargetDuringDrag(HeadingTarget.Return, true, HeadingTarget.Collapse))
    }

    @Test fun anotherDragKeepsTheReboundedPositionWithoutMovingTheList() {
        assertEquals(24f, carriedHeadingOffset(24f, 24f), .001f)
        assertEquals(24f, carriedHeadingOffset(42f, 24f), .001f)
        assertEquals(8f, carriedHeadingOffset(8f, 24f), .001f)
    }

    @Test fun aCompactHeadingDoesNotGiveAnEmptyMaskADivider() {
        assertFalse(itemOverlapsTopMask(120, 54, 120))
        assertFalse(itemOverlapsTopMask(119, 54, 120))
        assertFalse(itemOverlapsTopMask(-54, 54, 120))
        assertEquals(true, itemOverlapsTopMask(116, 54, 120))
    }

    @Test fun pageGradientRequiresScrollOrAnUpwardDragPastTheThreshold() {
        assertFalse(pageGradientMotionActive(false, 0f, 5f))
        assertFalse(pageGradientMotionActive(false, 20f, 5f))
        assertFalse(pageGradientMotionActive(false, -3f, 5f))
        assertEquals(true, pageGradientMotionActive(false, -10f, 5f))
        assertEquals(true, pageGradientMotionActive(true, 0f, 5f))
    }

    @Test fun theSearchResultDividerFollowsContentAndNotThePreview() {
        assertFalse(confirmedSearchMaskVisible(false, true, true, 0, 20))
        assertFalse(confirmedSearchMaskVisible(true, false, true, 1, 4))
        assertFalse(confirmedSearchMaskVisible(true, true, false, 0, 0))
        assertEquals(true, confirmedSearchMaskVisible(true, true, false, 0, 5))
        assertEquals(true, confirmedSearchMaskVisible(true, true, true, 0, 0))
    }

    @Test fun theDividerMovesDuringHandoffButBothTitlesUseTheSameRestEdge() {
        assertEquals(0f, collectionDividerInset(0f, 21f), .001f)
        assertEquals(21f, collectionDividerInset(.5f, 21f), .001f)
        assertEquals(collectionDividerInset(.25f, 21f), collectionDividerInset(.75f, 21f), .001f)
        assertEquals(0f, collectionDividerInset(1f, 21f), .001f)
    }

    @Test fun theDividerRequiresActualScrollAndAVisibleCompactTitle() {
        assertFalse(collectionDividerVisible(0f, false, true))
        assertFalse(collectionDividerVisible(.5f, true, true))
        assertFalse(collectionDividerVisible(.9f, false, true))
        assertFalse(collectionDividerVisible(.9f, true, false))
        assertEquals(true, collectionDividerVisible(.9f, true, true))
    }

    @Test fun theBigTitleFinishesBeforeTheSmallTitleAppears() {
        for (step in 0..100) {
            val t = step / 100f
            assertFalse(largeHeadingAlpha(t) > 0f && compactHeadingAlpha(t) > 0f)
        }
        assertEquals(1f, largeHeadingAlpha(0f), .001f)
        assertEquals(1f, compactHeadingAlpha(1f), .001f)
    }
}