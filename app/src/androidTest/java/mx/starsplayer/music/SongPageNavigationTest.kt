package mx.starsplayer.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SongPageNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun browseMovesOnPushAndOnBackEvenWhenPushIsInterrupted() {
        val stack = mutableStateListOf("browse")
        val offsets = mutableMapOf<String, Float>()
        var width = 0
        compose.setContent {
            Box(Modifier.size(300.dp).onGloballyPositioned { width = it.size.width }) {
                SongPageNavDisplay(
                    backStack = stack,
                    motion = remember { GlasmioNavHeaderMotion("browse") },
                    swipeBackEnabled = true,
                    onBack = { if (stack.size > 1) stack.removeAt(stack.lastIndex) },
                    modifier = Modifier.fillMaxSize(),
                ) { route ->
                    NavEntry(route) {
                        Box(Modifier.fillMaxSize().onGloballyPositioned { offsets[route] = it.positionInRoot().x })
                    }
                }
            }
        }
        val rootX = compose.runOnIdle { offsets.getValue("browse") }
        compose.mainClock.autoAdvance = false

        fun push() {
            compose.runOnIdle { stack.add("allSongs") }
            compose.mainClock.advanceTimeBy(112)
            compose.runOnIdle {
                assertTrue("browse should move left", offsets.getValue("browse") < rootX - width * .04f)
                assertTrue("songs should enter from the right", offsets.getValue("allSongs") in
                    (rootX + width * .03f)..(rootX + width * .9f))
            }
        }
        fun pop() = compose.runOnIdle { stack.removeAt(stack.lastIndex) }
        fun assertHome() {
            compose.mainClock.advanceTimeBy(700)
            compose.runOnIdle { assertEquals(rootX, offsets.getValue("browse"), 1f) }
        }

        push()
        pop()
        assertHome()

        push()
        compose.mainClock.advanceTimeBy(700)
        pop()
        compose.mainClock.advanceTimeBy(112)
        compose.runOnIdle {
            assertTrue("browse should return from a left offset",
                offsets.getValue("browse") in (rootX - width * .29f)..(rootX - width * .01f))
            assertTrue("songs should leave toward the right", offsets.getValue("allSongs") > rootX + width * .05f)
        }
        assertHome()
    }
}
