package mx.starsplayer.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAccessTest {
    @Test fun welcomeOnlyAppearsWhenSetupAndPermissionAreBothMissing() {
        assertTrue(showFirstLaunchWelcome(completed = false))
        assertFalse(showFirstLaunchWelcome(completed = true))
    }

    @Test fun settingsAreOfferedOnlyWhenPermissionCanNoLongerBeRequested() {
        assertFalse(openAudioSettings(denials = 0, shouldShowRationale = false))
        assertFalse(openAudioSettings(denials = 1, shouldShowRationale = false))
        assertFalse(openAudioSettings(denials = 2, shouldShowRationale = true))
        assertTrue(openAudioSettings(denials = 2, shouldShowRationale = false))
    }
}
