package mx.starsplayer.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchLandingMotionTest {
    @Test fun tabletLandingSidebarMorphKeepsBothEndpointLayoutsAndMovesContinuously() {
        val closed = tabletSearchLandingGeometry(104.dp, 42.dp, 0f)
        val opened = tabletSearchLandingGeometry(104.dp, 42.dp, 1f)
        val middle = tabletSearchLandingGeometry(104.dp, 42.dp, .5f)
        assertEquals(116.dp, closed.pageTop + closed.restOffset)
        assertEquals(102.dp, opened.pageTop + opened.restOffset)
        assertEquals(109.dp, middle.pageTop + middle.restOffset)
        assertEquals(1.dp, closed.titleSpace)
        assertEquals(44.dp, opened.titleSpace)
        assertEquals(22.dp, middle.titleSpace)
        assertEquals(116.dp, closed.pageTop + SearchLandingPinnedInset)
        assertEquals(54.dp, opened.pageTop + SearchLandingPinnedInset)
        assertEquals(85.dp, middle.pageTop + SearchLandingPinnedInset)
    }
    @Test fun tabletTitleTravelIgnoresChangingViewportPadding() {
        assertEquals(0f, tabletSearchTitleScrollPx(0, 0, 0), 0f)
        assertEquals(26f, tabletSearchTitleScrollPx(0, 26, -26), 0f)
        assertEquals(26f, tabletSearchTitleScrollPx(0, 26, null), 0f)
        assertTrue(tabletSearchTitleScrollPx(2, 0, null).isInfinite())
    }

    @Test fun activeTabletSearchFollowsSharedSidebarToolbar() {
        assertEquals(116.dp, activeSearchToolbarTop(104.dp, 42.dp, 0f))
        assertEquals(50.dp, activeSearchToolbarTop(104.dp, 42.dp, 1f))
        assertEquals(83.dp, activeSearchToolbarTop(104.dp, 42.dp, .5f))
    }
    @Test fun inlineScopeAlwaysCapturesItsGlassSourceWhenEffectsAreEnabled() {
        // Resting phone landscape and both tablet orientations use the inline scope.
        assertTrue(searchLandingNeedsBackdrop(usesBackdrop = true, inlineScope = true, otherConsumers = false))
        // Narrow resting phone has no rail; do not record an otherwise unused source.
        assertFalse(searchLandingNeedsBackdrop(usesBackdrop = true, inlineScope = false, otherConsumers = false))
        assertTrue(searchLandingNeedsBackdrop(usesBackdrop = true, inlineScope = false, otherConsumers = true))
        // Disabling backdrop effects must suppress capture even with inline scope.
        assertFalse(searchLandingNeedsBackdrop(usesBackdrop = false, inlineScope = true, otherConsumers = true))
    }
    @Test fun titleOnlyReservesSpaceForPhoneOrActuallyDockedTabletSidebar() {
        assertTrue(searchLandingHasScrollingTitle(tablet = false, dockedSidebarTitle = false))
        assertFalse(searchLandingHasScrollingTitle(tablet = true, dockedSidebarTitle = false))
        assertTrue(searchLandingHasScrollingTitle(tablet = true, dockedSidebarTitle = true))
    }
    @Test fun restingSearchUsesCalibratedDarkControlWithoutChangingLight() {
        val darkControl = Color(0xFF1C1C1E)
        assertEquals(darkControl, idleHubSearchFill(Color.White, darkControl, true))
        assertEquals(Color.Black.copy(alpha = .064f), idleHubSearchFill(Color.Black, Color.White, false))
        assertEquals(Color(0xFF1F1F1F), flatHubSearchFill(Color(0xFF111114), true))
        assertEquals(Color.White, flatHubSearchFill(Color.White, false))
    }
    @Test fun glassOnlyOverlapsPhysicalRowsInsideFieldBand() {
        assertTrue(searchFieldOverlapsRow(300, 120, 350, 500))
        assertTrue(searchFieldOverlapsRow(450, 120, 350, 500))
        assertFalse(searchFieldOverlapsRow(100, 200, 350, 500))
        assertFalse(searchFieldOverlapsRow(500, 120, 350, 500))
        assertFalse(searchFieldOverlapsRow(350, 0, 350, 500))
    }
    @Test fun titleProtectionUsesOnlyTheVisibleBandAboveTheField() {
        assertEquals(100 until 180, searchLandingTitleBand(70, 110, 100, 190))
        assertEquals(100 until 190, searchLandingTitleBand(70, 110, 100, 190, anticipation = 20))
        assertNull(searchLandingTitleBand(-80, 110, 100, 190))
        assertNull(searchLandingTitleBand(195, 40, 100, 190))
    }

    @Test fun reboundArtworkApproachCanPrepareFrostBeforeItOverlapsTitle() {
        val title = requireNotNull(searchLandingTitleBand(120, 85, 100, 235))
        val anticipated = requireNotNull(searchLandingTitleBand(120, 85, 100, 235, anticipation = 15))
        // The rendered row is already moving upward although its logical list
        // offset can still be at rest. Prepare the frost before the real overlap.
        assertFalse(searchFieldOverlapsRow(213, 70, title.first, title.last + 1))
        assertTrue(searchFieldOverlapsRow(213, 70, anticipated.first, anticipated.last + 1))
        assertTrue(searchFieldOverlapsRow(180, 70, title.first, title.last + 1))
    }
    @Test fun visibleTitleAndFieldTravelTogetherWhilePullChangesGlass() {
        assertFalse(searchLandingTitleHasLeft(titleBottom = 121, statusBottom = 120))
        val halfway = searchLandingTitleTravel(restTitleTop = 129f, titleTop = 102.5f, titleHeight = 44f, viewportTop = 120f)
        assertEquals(.5f, halfway, .0001f)
        assertEquals(220, searchLandingTopPx(rest = 300, pinned = 140, dockProgress = halfway))
        val almostGone = searchLandingTitleTravel(129f, 77f, 44f, 120f)
        assertTrue(searchLandingTopPx(300, 140, almostGone) > 140)
        assertEquals(140, searchLandingTopPx(300, 140, searchLandingTitleTravel(129f, 76f, 44f, 120f)))
        assertEquals(300, searchLandingTopPx(300, 140, searchLandingTitleTravel(129f, 140f, 44f, 120f)))
        assertEquals(300, searchLandingTopPx(rest = 300, pinned = 140, dockProgress = 0f))
        assertEquals(1f, searchLandingGlassProgress(dockProgress = 0f, edgeGlass = 1f))
    }

    @Test fun fieldDocksOnlyWhenTitleLeavesAndKeepsGlassWithoutEdgePull() {
        assertTrue(searchLandingTitleHasLeft(titleBottom = 120, statusBottom = 120))
        assertEquals(220, searchLandingTopPx(rest = 300, pinned = 140, dockProgress = .5f))
        assertEquals(140, searchLandingTopPx(rest = 300, pinned = 140, dockProgress = 1f))
        assertEquals(1f, searchLandingGlassProgress(dockProgress = 1f, edgeGlass = 0f))
    }

    @Test fun releaseResetsRestingGlassWithoutMovingTheRestingField() {
        assertEquals(.35f, searchLandingGlassProgress(0f, .35f))
        assertEquals(0f, searchLandingGlassProgress(0f, 0f))
        assertEquals(300, searchLandingTopPx(rest = 300, pinned = 140, dockProgress = 0f))
    }

    @Test fun glassWaitsForTheSpringAndIgnoresAPassingZero() {
        val samples = listOf(true, true, false, true, false, false, false)
        var idle = 0
        val states = samples.map { moving ->
            idle = nextSearchReboundStillFrames(idle, moving)
            idle >= SearchReboundStillFrames
        }
        assertEquals(listOf(false, false, false, false, false, false, true), states)
    }

    @Test fun bothPullDirectionsReleaseWithoutDependingOnTheParentScrollAccumulator() {
        assertEquals(-1, searchLandingPullDirection(-35f, 10f))
        assertEquals(1, searchLandingPullDirection(35f, 10f))
        assertEquals(0, searchLandingPullDirection(0f, 10f))
    }

    @Test fun aStaleNativeSpringCannotHoldTheEdgeMaterialForever() {
        assertFalse(searchLandingReboundFinished(2, 120_000_000L))
        assertTrue(searchLandingReboundFinished(3, 140_000_000L))
        assertTrue(searchLandingReboundFinished(0, 850_000_000L))
    }

    @Test fun holdWhenPageStillMovesEvenIfListSpringReportsIdle() {
        assertTrue(searchReboundIsMoving(nativeInProgress = false, renderedShiftPx = -7f))
        assertTrue(searchReboundIsMoving(nativeInProgress = true, renderedShiftPx = 0f))
        assertFalse(searchReboundIsMoving(nativeInProgress = false, renderedShiftPx = .75f))
    }
}
