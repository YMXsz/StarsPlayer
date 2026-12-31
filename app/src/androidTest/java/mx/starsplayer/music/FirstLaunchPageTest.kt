package mx.starsplayer.music

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FirstLaunchPageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun iconShadowIsDrawnOutsideTheArtwork() {
        compose.setContent { FirstLaunchPage(onContinue = {}, onClose = {}) }
        val icon = compose.onNodeWithTag("welcome-app-icon").fetchSemanticsNode().boundsInRoot
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val y = (icon.bottom + icon.width * .07f).toInt()
        val background = pixels[(icon.left - icon.width * .60f).toInt().coerceAtLeast(0), y]
        assertTrue(pixels[icon.center.x.toInt(), y].luminance() < background.luminance() - .025f)
    }

    @Test fun permissionActionIsOnlyInvokedByContinue() {
        var requests = 0
        var closes = 0
        compose.setContent {
            FirstLaunchPage(onContinue = { requests++ }, onClose = { closes++ })
        }
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithTag("welcome-details").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, requests) }
    }

    @Test fun consentOpensTheSyncStepWithoutFinishingSetup() {
        var result: Boolean? = null
        compose.setContent {
                        FirstLaunchFlow(rememberLayerBackdrop(), initialSyncEnabled = false,
                permissionGranted = true, onRequestPermission = {}, onFinish = { result = it }, onClose = {},
                isRequesting = false, needsSettings = false, wasDenied = false)
        }
        compose.onNodeWithTag("welcome-continue").performClick()
        compose.runOnIdle { assertEquals(null, result) }
        compose.onNodeWithTag("welcome-sync-switch").performScrollTo().performClick()
        compose.onNodeWithTag("welcome-finish").performClick()
        compose.runOnIdle { assertEquals(true, result) }
    }

    @Test fun continueAndCloseUseSeparateCallbacks() {
        var requests = 0
        var closes = 0
        compose.setContent {
            FirstLaunchPage(onContinue = { requests++ }, onClose = { closes++ })
        }
        compose.onNodeWithTag("welcome-close").performClick()
        compose.runOnIdle {
            assertEquals(1, closes)
            assertEquals(0, requests)
        }
        compose.onNodeWithTag("welcome-continue").performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }
}
