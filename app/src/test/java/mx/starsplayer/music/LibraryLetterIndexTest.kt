package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryLetterIndexTest {
    @Test fun railUsesTheSameRoundedPixelCellsAsTheDrawnLetters() {
        // Twenty-seven rounded 20px cells would overflow this small viewport.
        val cell = libraryLetterIndexCellPixels(523, 20, 27)
        assertEquals(19, cell)
        assertEquals(0, libraryLetterIndexPosition(18.999f, cell, 27))
        assertEquals(1, libraryLetterIndexPosition(19f, cell, 27))
        assertEquals(12, libraryLetterIndexPosition(12f * cell + .1f, cell, 27))
        assertEquals(26, libraryLetterIndexPosition(26f * cell + 1f, cell, 27))
    }

    @Test fun dragClampsAtBothEdgesAndDoesNotSelectAnEmptyRail() {
        val cell = libraryLetterIndexCellPixels(600, 35, 13)
        assertEquals(35, cell)
        assertEquals(0, libraryLetterIndexPosition(-90f, cell, 13))
        assertEquals(12, libraryLetterIndexPosition(800f, cell, 13))
        assertNull(libraryLetterIndexPosition(0f, cell, 0))
        assertNull(libraryLetterIndexPosition(Float.NaN, cell, 13))
    }

    @Test fun finalShortSectionIsActiveAtTheBottomEvenWhenItCannotReachTop() {
        val anchors = listOf(LibraryLetterAnchor("A", 3), LibraryLetterAnchor("Z", 22), LibraryLetterAnchor("#", 27))
        assertEquals("Z", libraryActiveLetter(anchors, 23, 27, true))
        assertEquals("#", libraryActiveLetter(anchors, 23, 29, false))
        assertEquals("Z", libraryActiveLetter(anchors, 23, 26, false))
        assertNull(libraryActiveLetter(anchors, 0, 2, true))
    }
}