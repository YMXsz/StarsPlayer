package io.github.neoruaa.glasmio.glass.render

import org.junit.Assert.*
import org.junit.Test

class HdrSurfaceRefreshBudgetTest {
    @Test fun firstUsableRatioRefreshesImmediatelyAndLaterRatiosNeverRebuildAgain() {
        val budget = HdrSurfaceRefreshBudget()
        budget.beginForeground()
        assertTrue(budget.canStart(1.08f))
        assertTrue(budget.complete(1.08f))
        assertFalse(budget.canStart(5f))
        assertFalse(budget.complete(5f))
    }

    @Test fun sdrOrCancelledCommitDoesNotConsumeTheAttempt() {
        val budget = HdrSurfaceRefreshBudget()
        budget.beginForeground()
        assertFalse(budget.canStart(1f))
        assertFalse(budget.complete(1f))
        assertFalse(budget.canStart(Float.NaN))
        assertFalse(budget.complete(Float.POSITIVE_INFINITY))
        assertTrue(budget.canStart(2f))
        // Ratio dropped between request and commit: don't consume the budget.
        assertFalse(budget.complete(1f))
        assertTrue(budget.canStart(4f))
        assertTrue(budget.complete(4f))
    }

    @Test fun temporarySdrCannotReplenishBudgetOnlyNewForegroundDoes() {
        val budget = HdrSurfaceRefreshBudget()
        budget.beginForeground()
        assertTrue(budget.complete(2f))
        assertFalse(budget.complete(1f))
        assertFalse(budget.complete(5f))
        budget.beginForeground()
        assertTrue(budget.canStart(5f))
        assertTrue(budget.complete(5f))
        assertFalse(budget.complete(5f))
    }

    @Test fun prefersFullyNegotiatedOpticalRangeWithoutStrandingLowCapDisplays() {
        val budget = HdrSurfaceRefreshBudget()
        assertFalse(budget.readyForCommit(1.07f, waitExpired = false))
        assertTrue(budget.readyForCommit(1.2f, waitExpired = false))
        assertTrue(budget.readyForCommit(1.07f, waitExpired = true))
        assertFalse(budget.readyForCommit(1f, waitExpired = true))
        assertTrue(budget.complete(1.2f))
        assertFalse(budget.readyForCommit(5f, waitExpired = true))
    }
}