package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabBackNavigationTest {
    @Test fun coveredTabCannotStartPredictiveBackUntilPlayerCloseSettles() {
        // Player expansion itself or its retained closing pose wins over the tab.
        listOf(true to false, true to true, false to true).forEach { (expanded, closing) ->
            val playerOwnsBack = playerOwnsSystemBack(expanded, closing)
            assertTrue(playerOwnsBack)
            assertFalse(tabPredictiveBackEnabled(!playerOwnsBack, hasPreviousEntries = true))
        }
        val settled = playerOwnsSystemBack(expanded = false, closing = false)
        assertFalse(settled)
        assertTrue(tabPredictiveBackEnabled(!settled, hasPreviousEntries = true))
    }

    @Test fun rootAndInactiveTabDoNotRegisterPredictiveBack() {
        assertFalse(tabPredictiveBackEnabled(pageAllowed = true, hasPreviousEntries = false))
        assertFalse(tabPredictiveBackEnabled(pageAllowed = false, hasPreviousEntries = true))
    }

    @Test fun historyIsNearestFirstAndExcludesCurrentPage() {
        assertEquals(emptyList<Int>(), tabBackIndices(1).toList())
        assertEquals(listOf(2, 1, 0), tabBackIndices(4).toList())
    }

    @Test fun backCanJumpDirectlyWithoutChangingOtherTabs() {
        val library = mutableListOf("library", "playlists", "folder", "playlist")
        val browse = mutableListOf("browse", "allSongs")
        assertTrue(library.popToTabAncestor(1))
        assertEquals(listOf("library", "playlists"), library)
        assertTrue(library.popToTabAncestor(0))
        assertEquals(listOf("library"), library)
        assertFalse(library.popToTabAncestor(0))
        assertEquals(listOf("browse", "allSongs"), browse)
    }
}