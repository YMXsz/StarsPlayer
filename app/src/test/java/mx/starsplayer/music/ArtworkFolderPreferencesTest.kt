package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkFolderPreferencesTest {
    @Test fun legacyFolderMigratesOnlyWhenReadPermissionStillExists() {
        assertEquals(listOf("tree:a"), readGrantedArtworkFolders(null, "tree:a", setOf("tree:a")))
        assertEquals(emptyList<String>(), readGrantedArtworkFolders(null, "tree:a", setOf("tree:b")))
    }

    @Test fun explicitlyEmptyListDoesNotResurrectRemovedLegacyFolder() {
        assertEquals(emptyList<String>(), readGrantedArtworkFolders("", "tree:a", setOf("tree:a")))
    }

    @Test fun orderedMultipleFoldersRoundTripAndDropDuplicateOrRevokedGrants() {
        val stored = encodeArtworkFolderList(listOf("tree:b", "tree:a", "tree:b", "tree:c"))
        assertEquals("tree:b\ntree:a\ntree:c", stored)
        assertEquals(listOf("tree:b", "tree:a"), readGrantedArtworkFolders(stored, "tree:d", setOf("tree:a", "tree:b", "tree:d")))
    }
}
