package io.github.neoruaa.glasmio.scaffold.navigation
import org.junit.Assert.*
import org.junit.Test

class NavTimingTest {
    @Test fun fixed250msAndSourceParallax() {
        assertEquals(250, IosNavigationDurationMillis)
        assertEquals(0f, iosNavigationPosition(0f, 250_000_000L), 0f)
        assertEquals(1f, iosNavigationPosition(1f, 250_000_000L), 0f)
        assertEquals(1f, iosNavigationPosition(.78125f, 320_000_000L), 0f)
        assertEquals(300, iosNavigationParallaxOffset(1000, 1f))
    }
    @Test fun physicalPositionIsMonotonicAndInvertibleForInterruptedNavigation() {
        for (total in listOf(250_000_000L, 320_000_000L)) {
            var prior = 0f
            for (i in 0..100) {
                val progress = i / 100f
                val current = iosNavigationPosition(progress, total)
                assertTrue(current >= prior)
                prior = current
                val fraction = iosNavigationFraction(current, total)
                assertEquals(current, iosNavigationPosition(fraction, total), .0001f)
            }
        }
        assertTrue(iosNavigationPosition(.5f, 250_000_000L) > .5f)
    }
}