package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarsToolbarMotionTest {
    private val home = resolveToolbarScene("home", root = true, editing = false, tools = false, more = false, album = false)
    private val library = resolveToolbarScene("library", root = true, editing = false, tools = false, more = false, album = false)
    private val editor = resolveToolbarScene("library", root = true, editing = true, tools = false, more = false, album = false)
    private val songs = resolveToolbarScene("library", root = false, editing = false, tools = true, more = true, album = false)
    private val browse = resolveToolbarScene("browse", root = true, editing = false, tools = false, more = false, album = false)
    private val search = resolveToolbarScene("search", root = true, editing = false, tools = false, more = false, album = false)

    @Test fun offscreenRootButtonsCannotResurfaceDuringPush() {
        val start = StarsToolbarMotion.visibleSource(library, songs, 0f)
        assertEquals(0, start.actions.count)
        assertFalse(start.followsTitle)
        assertEquals(1f, StarsToolbarMotion.swell(start.actions, songs.actions, .5f))
        assertEquals(0f, StarsToolbarMotion.present(start.actions, songs.actions, 0f))
        assertEquals(library, StarsToolbarMotion.visibleSource(library, songs, .4f))
        assertEquals(songs, StarsToolbarMotion.visibleSource(songs, library, 0f))
    }

    @Test fun hiddenRootIsNotAStartOrDestinationAcrossTabsOrBackNavigation() {
        val hiddenHome=StarsToolbarMotion.visibleSource(home,library,0f)
        val hiddenLibrary=StarsToolbarMotion.visibleScene(library,0f)
        assertEquals(0,hiddenHome.actions.count)
        assertEquals(0,hiddenLibrary.actions.count)
        assertFalse(hiddenHome.followsTitle)
        assertFalse(hiddenLibrary.followsTitle)
        val offscreen=RootActionPresentation(-300f,0f,7f)
        val normal=RootActionPresentation()
        assertEquals(normal,StarsToolbarMotion.titlePresentation(hiddenLibrary,songs,offscreen,normal,.5f))
        assertEquals(normal,StarsToolbarMotion.titlePresentation(songs,hiddenLibrary,normal,offscreen,.5f))
        assertFalse(StarsToolbarMotion.rootActionVisible(.01f))
        assertTrue(StarsToolbarMotion.rootActionVisible(.2f))
    }

    @Test fun visibleRootKeepsItsOwnGeometryAcrossNormalMorph() {
        val root=RootActionPresentation(-24f,.75f,2f)
        val offscreen=RootActionPresentation(-300f,0f,7f)
        val hiddenDestination=StarsToolbarMotion.visibleScene(library,0f)
        assertEquals(root,StarsToolbarMotion.titlePresentation(home,hiddenDestination,root,offscreen,0f))
        val halfway=StarsToolbarMotion.titlePresentation(home,hiddenDestination,root,offscreen,.5f)
        assertEquals(-12f,halfway.y,.001f)
        assertEquals(.875f,halfway.alpha,.001f)
        assertEquals(1f,halfway.blur,.001f)
        assertEquals(RootActionPresentation(),StarsToolbarMotion.titlePresentation(home,hiddenDestination,root,offscreen,1f))
    }

    @Test fun miniPlayerFreezesTheResolvedMaterialIndependentlyOfTheTheme() {
        val material = mx.starsplayer.music.ui.theme.ChromeTransitionMaterial<String>()
        material.observe("dark backdrop in light system mode")
        material.begin()
        material.observe("light player artwork")
        assertEquals("dark backdrop in light system mode", material.frozen)
        material.finish()
        assertEquals(null, material.frozen)
        material.observe("light backdrop")
        material.begin()
        assertEquals("light backdrop", material.frozen)
    }

    @Test fun editingMorphShrinksAndTintsTheSameSurfaceInBothDirections() {
        val from = library.actions
        val to = editor.actions
        assertEquals(StarsToolbarAction.Done, to.trailing)
        assertEquals(2f, StarsToolbarMotion.width(from, to, 0f))
        assertEquals(1f, StarsToolbarMotion.width(from, to, 1f))
        assertTrue(StarsToolbarMotion.width(from, to, .5f) in 1.01f..1.99f)
        assertEquals(0f, StarsToolbarMotion.blue(from, to, 0f))
        assertTrue(StarsToolbarMotion.blue(from, to, .5f) in 0.01f..0.99f)
        assertEquals(1f, StarsToolbarMotion.blue(from, to, 1f))
        assertEquals(0f, StarsToolbarMotion.blue(to, from, 1f))
        assertEquals(1f, StarsToolbarMotion.present(from, to, .5f))
    }

    @Test fun equalWidthActionSetsExpandButIdenticalActionsDoNot() {
        assertEquals(StarsToolbarAction.More, songs.actions.trailing)
        assertEquals(2f, StarsToolbarMotion.width(library.actions, songs.actions, .5f))
        assertTrue(StarsToolbarMotion.swell(library.actions, songs.actions, .5f) > 1.05f)
        assertEquals(1f, StarsToolbarMotion.swell(songs.actions, songs.actions, .5f))
        assertEquals(0f, StarsToolbarMotion.leaving(1f))
        assertEquals(1f, StarsToolbarMotion.entering(1f))
        assertEquals(0f, StarsToolbarMotion.blur(1f))
    }

    @Test fun globalMorphUsesRealActionsAndNeverBorrowsMoreOnAnEmptyTab() {
        assertEquals(StarsToolbarAction.Profile, home.actions.trailing)
        assertEquals(StarsToolbarAction.EntrySettings, library.actions.trailing)
        assertFalse(StarsToolbarMotion.useDirectSwitch(home, library))
        assertFalse(StarsToolbarMotion.useDirectSwitch(library, songs))
        assertFalse(StarsToolbarMotion.useDirectSwitch(songs, browse))
        assertFalse(StarsToolbarMotion.useDirectSwitch(songs, search))
        assertFalse(StarsToolbarMotion.useDirectSwitch(browse, library))
        assertTrue(StarsToolbarMotion.useDirectSwitch(browse, search))
        assertEquals(0, browse.actions.count)
        assertEquals(0, search.actions.count)
    }

    @Test fun sharedToolbarBlurCoversTheEntireWidthMorphWithoutLingering() {
        assertEquals(0f, StarsToolbarMotion.blur(0f))
        assertTrue(StarsToolbarMotion.blur(.25f) > .9f)
        assertTrue(StarsToolbarMotion.blur(.5f) > .9f)
        assertTrue(StarsToolbarMotion.blur(.75f) > .5f)
        assertEquals(0f, StarsToolbarMotion.blur(1f))
        val compact = StarsToolbarActions(trailing = StarsToolbarAction.More)
        val expanded = StarsToolbarActions(StarsToolbarAction.Share, StarsToolbarAction.More)
        assertTrue(StarsToolbarMotion.width(compact, expanded, .5f) > 1f)
        assertTrue(StarsToolbarMotion.width(expanded, compact, .5f) < 2f)
    }

    @Test fun sharedToolbarUsesTheActualRouteTransitionClock() {
        val waiting = io.github.neoruaa.glasmio.scaffold.GlasmioNavigationFrame(1, "libraryArtist", "libraryArtist")
        val moving = waiting.copy(toEntryKey = "artist",
            phase = io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Settling,
            playTimeNanos = PairedPageMotionMillis * 500_000L)
        assertEquals(0f, StarsToolbarMotion.routeProgress(waiting, "libraryArtist", "artist"))
        assertEquals(.5f, StarsToolbarMotion.routeProgress(moving, "libraryArtist", "artist"), .0001f)
        assertEquals(1f, StarsToolbarMotion.routeProgress(moving.copy(
            phase = io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase.Idle), "libraryArtist", "artist"))
    }
    @Test fun enteringShrinksButExitLeavesScalingToPressPhysics() {
        val hidden = browse.actions
        val shown = songs.actions
        val size = StarsToolbarMotion::buttonScale
        assertEquals(1.12f, size(true, 0f), .0001f)
        assertEquals(1f, size(true, 1f), .0001f)
        var incomingPrevious = size(true, 0f)
        for (i in 1..100) {
            val t = i / 100f
            val incoming = StarsToolbarMotion.present(hidden, shown, t)
            val outgoing = StarsToolbarMotion.present(shown, hidden, t)
            assertTrue(size(true, incoming) <= incomingPrevious)
            assertEquals(1f, size(false, outgoing), .0001f)
            assertEquals(1f - incoming, StarsToolbarMotion.glyphBlur(hidden, shown, t), .0001f)
            assertEquals(1f - outgoing, StarsToolbarMotion.glyphBlur(shown, hidden, t), .0001f)
            incomingPrevious = size(true, incoming)
        }
        assertEquals(1f, size(false, StarsToolbarMotion.present(library.actions, songs.actions, .5f)), .0001f)
    }

    @Test fun rightCapsuleStaysPresentWhileInkBlursAndOutlineSwells() {
        val from = library.actions
        val to = songs.actions
        assertEquals(1f, StarsToolbarMotion.present(from, to, .5f))
        assertEquals(1f, StarsToolbarMotion.swell(from, to, 0f))
        assertEquals(1.155f, StarsToolbarMotion.swell(from, to, .5f), .0001f)
        assertTrue(StarsToolbarMotion.swell(from, to, .01f) < 1.0002f)
        assertTrue(StarsToolbarMotion.swell(from, to, .99f) < 1.0002f)
        assertEquals(StarsToolbarMotion.swell(from, to, .2f), StarsToolbarMotion.swell(from, to, .8f), .0001f)
        assertEquals(1f, StarsToolbarMotion.swell(from, to, 1f))
        assertEquals(0f, StarsToolbarMotion.glyphBlur(from, to, 0f))
        assertTrue(StarsToolbarMotion.glyphBlur(from, to, .5f) > .95f)
        assertEquals(0f, StarsToolbarMotion.glyphBlur(from, to, 1f))
        assertEquals(0f, StarsToolbarMotion.glyphBlur(from, from, .5f))
    }

    @Test fun pairedEntryAndExitUseComplementaryProgress() {
        for (i in 0..100) {
            val t = i / 100f
            val incoming = StarsToolbarMotion.presence(false, true, t)
            val outgoing = StarsToolbarMotion.presence(true, false, t)
            assertEquals(1f, incoming + outgoing, .00001f)
            assertEquals(incoming, StarsToolbarMotion.present(browse.actions, songs.actions, t), .00001f)
            assertEquals(outgoing, StarsToolbarMotion.present(songs.actions, browse.actions, t), .00001f)
            assertEquals(1f, StarsToolbarMotion.entering(t) + StarsToolbarMotion.leaving(t), .00001f)
        }
    }
}
