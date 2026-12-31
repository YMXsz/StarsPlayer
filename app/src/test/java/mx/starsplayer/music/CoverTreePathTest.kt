package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class CoverTreePathTest {
    @Test fun primaryRootAndSubfolderMapExactly() {
        assertEquals(emptyList<String>(), coverTreeRelativePath("primary:Music", "/storage/emulated/0/Music"))
        assertEquals(listOf("Artists", "Album cover"), coverTreeRelativePath("primary:Music", "/sdcard/Music/Artists/Album cover"))
        assertEquals(listOf("Album cover"), coverTreeRelativePath("primary:Music/Artist", "/storage/emulated/0/Music/Artist/Album cover"))
    }

    @Test fun neighboringAndUnrelatedFoldersAreExcluded() {
        assertNull(coverTreeRelativePath("primary:Music", "/storage/emulated/0/Music2"))
        assertNull(coverTreeRelativePath("primary:Music/Artist", "/sdcard/Music"))
        assertNull(coverTreeRelativePath("primary:Music", "/sdcard/Music/../Private"))
        assertNull(coverTreeRelativePath("primary:Music", "/storage/1234-ABCD/Music"))
    }

    @Test fun externalCardMustMatchVolumeAndPath() {
        assertEquals(listOf("Artist cover"), coverTreeRelativePath("1234-ABCD:Music", "/storage/1234-ABCD/Music/Artist cover"))
        assertNull(coverTreeRelativePath("1234-ABCD:Music", "/storage/1234-ABCE/Music/Artist cover"))
        assertNull(coverTreeRelativePath("downloads:Music", "/sdcard/Music"))
    }
}
