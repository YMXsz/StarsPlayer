package mx.starsplayer.music

import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase
import org.junit.Assert.*
import org.junit.Test

class HomeListPresentationTest {
    @Test fun playbackListReorderWaitsUntilAlbumReturnsToOriginalThumbnail() {
        val old = listOf("albumA", "albumB", "albumC")
        val updated = listOf("albumC", "albumA", "albumB")
        var shown = old
        fun onPlaybackUpdate(visible: Boolean, target: String, phase: GlasmioNavigationPhase, pending: Boolean = false) {
            if (homePresentationMayPublish(visible, pending, "home", target, phase)) shown = updated
        }
        onPlaybackUpdate(true, "home", GlasmioNavigationPhase.Idle, pending = true)
        onPlaybackUpdate(false, "albumC", GlasmioNavigationPhase.Idle)
        onPlaybackUpdate(false, "home", GlasmioNavigationPhase.Tracking)
        onPlaybackUpdate(false, "albumC", GlasmioNavigationPhase.Canceling)
        onPlaybackUpdate(true, "home", GlasmioNavigationPhase.Settling)
        assertEquals(old, shown)
        // The stack may already have popped while the renderer still targets the album.
        onPlaybackUpdate(true, "albumC", GlasmioNavigationPhase.Idle)
        assertEquals(old, shown)
        onPlaybackUpdate(true, "home", GlasmioNavigationPhase.Idle)
        assertEquals(updated, shown)
    }

    @Test fun unopenedRecentShelfCanPrepareButCoveredShelfCannotMove() {
        val shelf = HubShelf.Recent.route
        assertTrue(homePresentationMayPublish(false, false, shelf, "home", GlasmioNavigationPhase.Idle, absent = true))
        assertFalse(homePresentationMayPublish(false, false, shelf, "albumC", GlasmioNavigationPhase.Idle))
        assertFalse(homePresentationMayPublish(true, false, shelf, shelf, GlasmioNavigationPhase.Settling))
        assertFalse(homePresentationMayPublish(false, false, shelf, shelf, GlasmioNavigationPhase.Idle, absent = true))
        assertTrue(homePresentationMayPublish(true, false, shelf, shelf, GlasmioNavigationPhase.Idle))
    }
}
