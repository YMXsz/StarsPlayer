package mx.starsplayer.music

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class TabletBottomNavigationInsetTest {
    @Test fun firstMissingGesturalMeasurementUsesExistingFallback() {
        assertEquals(32.dp, resolveTabletBottomNavigationInset(0.dp, 0.dp, null, true))
    }

    @Test fun recentsMissingFramesRetainTheLastPhysicalNavigationInset() {
        assertEquals(42.dp, resolveTabletBottomNavigationInset(0.dp, 42.dp, null, true))
        repeat(3) {
            assertEquals(42.dp, resolveTabletBottomNavigationInset(0.dp, 0.dp, 42.dp, true))
        }
        assertEquals(42.dp, resolveTabletBottomNavigationInset(42.dp, 42.dp, 42.dp, true))
    }

    @Test fun realNonzeroChangesAreNotHeldOrDebounced() {
        assertEquals(24.dp, resolveTabletBottomNavigationInset(24.dp, 0.dp, 42.dp, true))
        assertEquals(48.dp, resolveTabletBottomNavigationInset(24.dp, 48.dp, 42.dp, true))
        assertEquals(24.dp, resolveTabletBottomNavigationInset(0.dp, 0.dp, 24.dp, true))
    }

    @Test fun nongesturalModeDoesNotApplyGesturalFallbackOrRetainedInset() {
        assertEquals(0.dp, resolveTabletBottomNavigationInset(0.dp, 0.dp, 42.dp, false))
        assertEquals(28.dp, resolveTabletBottomNavigationInset(28.dp, 0.dp, 42.dp, false))
    }
}