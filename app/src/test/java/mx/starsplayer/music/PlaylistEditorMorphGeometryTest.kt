package mx.starsplayer.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class PlaylistEditorMorphGeometryTest {
    @Test fun sourceAndCenteredDestinationUseSameFullDialogOrigin() {
        val root = Offset(13f, 29f)
        val source = Rect(1100f, 55f, 1240f, 115f)
        val destination = Rect(300f, 170f, 860f, 790f)
        val origin = playlistEditorMorphOrigin(destination, root)!!
        assertEquals(root, origin)
        assertTrue(source.translate(-origin).left >= 0f)
        assertTrue(source.translate(-origin).top >= 0f)
        assertEquals(287f, destination.translate(-origin).left, .01f)
        assertTrue(source.translate(-destination.topLeft).top < 0f)
    }

    @Test fun phoneInsetSheetAlsoUsesDialogOriginNotItsPaddedTop() {
        val root = Offset.Zero
        val target = Rect(0f, 44f, 420f, 916f)
        assertEquals(root, playlistEditorMorphOrigin(target, root))
        assertNull(playlistEditorMorphOrigin(target, null))
        assertNull(playlistEditorMorphOrigin(null, root))
    }

    @Test fun realWindowResizeRetargetsButSubpixelRoundingDoesNot() {
        val initial = Rect(300f, 160f, 860f, 780f)
        assertTrue(playlistEditorMorphBoundsAligned(initial, initial.translate(Offset(.3f, -.5f))))
        assertFalse(playlistEditorMorphBoundsAligned(initial, initial.translate(Offset(0f, -180f))))
        assertFalse(playlistEditorMorphBoundsAligned(initial, Rect(300f, 160f, 860f, 500f)))
    }
    @Test fun keyboardObscuresOnlyScrollableContentNotThePanelDestination() {
        val panel = tabletMusicFormPanel(1706.dp, 960.dp, 0.dp, 24.dp, 0.dp, 42.dp, 560.dp, 620.dp)
        assertEquals(0.dp, playlistEditorKeyboardOverlap(panel.bottom, panel.height, 960.dp, 0.dp))
        val overlap = playlistEditorKeyboardOverlap(panel.bottom, panel.height, 960.dp, 400.dp)
        assertTrue(overlap > 0.dp)
        assertEquals(560.dp, panel.bottom - overlap)
        assertEquals(0.dp, playlistEditorKeyboardOverlap(panel.bottom, panel.height, 960.dp, 0.dp))
        assertEquals(panel.height - 72.dp, playlistEditorKeyboardOverlap(panel.bottom, panel.height, 960.dp, 960.dp))
    }
}