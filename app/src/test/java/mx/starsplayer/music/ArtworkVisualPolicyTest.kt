package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class ArtworkVisualPolicyTest {
    @Test fun disabledMotionPrefersActualStillEvenWhenVideoHasDifferentAspect() {
        assertEquals(ArtworkVisualPolicy(ArtworkPosterSource.Still, false),
            artworkVisualPolicy(false, true, true, true, true))
    }

    @Test fun disabledMotionFallsBackToVideoFirstFrameWithoutPlayingMovie() {
        assertEquals(ArtworkVisualPolicy(ArtworkPosterSource.VideoFirstFrame, false),
            artworkVisualPolicy(false, false, true, true, true))
    }

    @Test fun validEnabledVideoForcesEditorialRegardlessOfStaticSetting() {
        assertEquals(ArtworkVisualPolicy(ArtworkPosterSource.VideoFirstFrame, true),
            artworkVisualPolicy(true, true, true, true, true))
        FullScreenArtworkMode.entries.forEach { mode ->
            assertTrue(mode.displaysPlayerArtwork(false, true, true))
            assertTrue(mode.displaysPlayerArtwork(true, true, true))
            assertFalse(mode.displaysPlayerArtwork(false, false, true))
        }
    }

    @Test fun invalidVideoDoesNotForceEditorialAndStaticStillFollowsPreference() {
        assertEquals(ArtworkVisualPolicy(ArtworkPosterSource.Still, false),
            artworkVisualPolicy(true, true, true, false, true))
        assertFalse(FullScreenArtworkMode.Off.displaysPlayerArtwork(false, true, false))
        assertFalse(FullScreenArtworkMode.Tap.displaysPlayerArtwork(false, true, false))
        assertTrue(FullScreenArtworkMode.Tap.displaysPlayerArtwork(true, true, false))
        assertTrue(FullScreenArtworkMode.Always.displaysPlayerArtwork(false, true, false))
    }
}
