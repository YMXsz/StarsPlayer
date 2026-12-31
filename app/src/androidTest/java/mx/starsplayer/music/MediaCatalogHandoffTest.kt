package mx.starsplayer.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MediaCatalogHandoffTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chromeRemainsInteractiveWhilePageIsLoadingAndPreparedPageReveals() {
        val loading = mutableStateOf(true)
        var tabClicks = 0
        var miniClicks = 0
        var pageClicks = 0
        var observedPaint: MediaCatalogFirstPaint? = null
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("scene")) {
                MediaCatalogHandoff(
                    loading = loading.value,
                    ground = Color.White,
                    loader = { Box(Modifier.fillMaxSize().testTag("page-loader")) },
                ) {
                    val paint = LocalMediaCatalogFirstPaint.current
                    SideEffect { if (paint != null) observedPaint = paint }
                    Box(Modifier.fillMaxSize().testTag("page-content").clickable { pageClicks++ }) {
                        Text("Prepared page", Modifier.align(Alignment.Center))
                    }
                }
                // The application's actual resident bottom chrome is a sibling
                // above the route loader and owns its own pointer interactions.
                StarsAppBottomChrome(playerModal = false) {
                    Box(Modifier.align(Alignment.BottomEnd).size(72.dp)
                        .testTag("tab-hit").clickable { tabClicks++ })
                    Box(Modifier.align(Alignment.BottomStart).size(72.dp)
                        .starsAppPlayerLayer().testTag("mini-hit").clickable { miniClicks++ })
                }
            }
        }
        compose.onNodeWithTag("page-loader").assertExists()
        compose.onNodeWithTag("tab-hit").performTouchInput { click() }
        compose.onNodeWithTag("mini-hit").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, tabClicks)
            assertEquals(1, miniClicks)
            assertEquals(0, pageClicks)
            loading.value = false
        }
        compose.waitUntil(timeoutMillis = 6000) {
            compose.onAllNodesWithTag("page-loader", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Prepared page").assertIsDisplayed()
        compose.onNodeWithTag("page-content").performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(1, pageClicks)
            assertTrue("A prepared frame must have committed", (observedPaint?.committedDraw ?: 0) >= 2)
        }
    }

    @Test fun readyPageDoesNotDisplayLoader() {
        compose.setContent {
            MediaCatalogHandoff(loading = false, ground = Color.White,
                loader = { Box(Modifier.fillMaxSize().testTag("page-loader")) }) {
                Text("Ready")
            }
        }
        compose.onNodeWithText("Ready").assertIsDisplayed()
        compose.onNodeWithTag("page-loader").assertDoesNotExist()
    }
}