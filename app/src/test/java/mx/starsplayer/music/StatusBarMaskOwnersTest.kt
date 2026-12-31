package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarMaskOwnersTest {
    @Test fun paintedGroundBelongsOnlyToTheCurrentPageAndFollowsItsAnimation() {
        val owners = StatusBarMaskOwners()
        val departing = androidx.compose.foundation.lazy.LazyListState()
        val arriving = androidx.compose.foundation.lazy.LazyListState()
        val first = androidx.compose.runtime.mutableStateOf(androidx.compose.ui.graphics.Color.Red)
        val second = androidx.compose.runtime.mutableStateOf(androidx.compose.ui.graphics.Color.Blue)
        owners.trackPaintedGround(departing, first)
        org.junit.Assert.assertNull(owners.paintedGround(arriving))
        owners.trackPaintedGround(arriving, second)
        val leafGround = owners.paintedGroundState(arriving)
        org.junit.Assert.assertSame(second, leafGround)
        org.junit.Assert.assertEquals(androidx.compose.ui.graphics.Color.Blue, leafGround?.value)
        second.value = androidx.compose.ui.graphics.Color.Cyan
        org.junit.Assert.assertSame(leafGround, owners.paintedGroundState(arriving))
        org.junit.Assert.assertEquals(androidx.compose.ui.graphics.Color.Cyan, leafGround?.value)
        org.junit.Assert.assertEquals(androidx.compose.ui.graphics.Color.Cyan, owners.paintedGround(arriving))
        owners.untrackPaintedGround(arriving, first)
        org.junit.Assert.assertEquals(androidx.compose.ui.graphics.Color.Cyan, owners.paintedGround(arriving))
        owners.untrackPaintedGround(arriving, second)
        org.junit.Assert.assertNull(owners.paintedGround(arriving))
        org.junit.Assert.assertEquals(androidx.compose.ui.graphics.Color.Red, owners.paintedGround(departing))
    }

    @Test fun hiddenRetainedPageDoesNotSuppressGradientOnCurrentPage() {
        val owners = StatusBarMaskOwners()
        owners.add(Any(), "search")
        assertFalse(owners.hasVisibleDivider("album"))
        assertTrue(owners.hasVisibleDivider("search"))
        assertTrue(owners.hasVisibleDivider("album") { it == "search" })
    }

    @Test fun gradientCanReturnOnlyAfterEveryVisibleDividerDisposes() {
        val owners = StatusBarMaskOwners()
        val first = Any()
        val second = Any()
        owners.add(first, "library")
        owners.add(second, "library")
        owners.remove(first)
        assertTrue(owners.hasVisibleDivider("library"))
        owners.remove(second)
        assertFalse(owners.hasVisibleDivider("library"))
    }
}