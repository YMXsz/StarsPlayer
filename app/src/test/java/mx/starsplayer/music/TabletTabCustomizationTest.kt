package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class TabletTabCustomizationTest {
    private val valid = setOf("albums", "songs", "playlists", "favorite")

    @Test fun addARealRouteAtTheDropPositionWithoutDuplicating() {
        assertEquals(listOf("albums", "favorite", "songs"),
            tabletPinnedRoutesAfterDrop(listOf("albums", "songs"), "favorite", false, true, "songs", valid))
        assertEquals(listOf("albums", "songs"),
            tabletPinnedRoutesAfterDrop(listOf("albums", "songs"), "songs", false, true, null, valid))
    }

    @Test fun dragOutOnlyRemovesExistingCustomTab() {
        assertEquals(listOf("songs"),
            tabletPinnedRoutesAfterDrop(listOf("albums", "songs"), "albums", true, false, null, valid))
        assertEquals(listOf("albums"),
            tabletPinnedRoutesAfterDrop(listOf("albums"), "songs", false, false, null, valid))
        assertEquals(listOf("albums"),
            tabletPinnedRoutesAfterDrop(listOf("albums"), "home", true, false, null, valid))
    }

    @Test fun reorderPreservesOtherRoutesAndRejectsUnknown() {
        assertEquals(listOf("songs", "albums", "playlists"),
            tabletPinnedRoutesAfterDrop(listOf("albums", "songs", "playlists"), "songs", true, true, "albums", valid))
        assertEquals(listOf("albums"),
            tabletPinnedRoutesAfterDrop(listOf("albums"), "missing", false, true, null, valid))
    }
}