package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryEntryGridDragTest {
    @Test fun twoColumnDragUsesRowMajorSlots() {
        assertEquals(0, libraryEntryDropSlot(0, 0, 2, 7))
        assertEquals(1, libraryEntryDropSlot(0, 1, 2, 7))
        assertEquals(4, libraryEntryDropSlot(2, 0, 2, 7))
        assertEquals(5, libraryEntryDropSlot(2, 1, 2, 7))
        assertEquals(6, libraryEntryDropSlot(3, 1, 2, 7))
        assertEquals(0, libraryEntryDropSlot(-1, 0, 2, 7))
        assertEquals(3, libraryEntryDropSlot(3, 0, 1, 7))
    }
}