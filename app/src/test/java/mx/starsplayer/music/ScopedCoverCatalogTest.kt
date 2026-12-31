package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class ScopedCoverCatalogTest {
    private fun file(name: String, path: List<String>, tag: String): ScopedCover<String> =
        ScopedCover(name, requireNotNull(coverFileKind(name)), path, tag)

    @Test fun namesMatchExactlyRegardlessOfDirectoryNames() {
        val catalog = ScopedCoverCatalog(listOf(
            file("Final Album.jpg", listOf("Art", "A", "January"), "correct"),
            file("Final Album extras.png", listOf("Art", "B"), "wrong"),
            file("Final Album.mp4", listOf("Motion", "Unknown", "Old"), "motion"),
            file("Singer.jpeg", listOf("Unrelated folder"), "artist"),
        ))
        assertEquals(ScopedCoverMatch("correct", "motion"), catalog.match(listOf("Final Album")))
        assertEquals(ScopedCoverMatch("artist", null), catalog.match(listOf("Singer"), allowMotion = false))
        assertFalse(catalog.match(listOf("Final")).present)
        assertFalse(catalog.match(listOf("final album")).present)
    }

    @Test fun explicitSuffixAndExtensionOrderArePreserved() {
        val catalog = ScopedCoverCatalog(listOf(
            file("Song.png", listOf("A"), "plain"),
            file("Song.artwork.png", listOf("B"), "artwork"),
            file("Song.cover.JPG", listOf("Other"), "cover-jpg"),
            file("Song.cover.PNG", listOf("Yet another"), "cover-png"),
            file("Song.cover.mp4", listOf("Movies"), "video"),
        ))
        assertEquals(ScopedCoverMatch("cover-png", "video"), catalog.match(listOf("Song", "Source Filename")))
        assertEquals(ScopedCoverMatch("cover-png", null), catalog.match(listOf("Song"), allowMotion = false))
        assertNull(coverFileKind("Song.m4a"))
    }

    @Test fun artistContextDistinguishesSameTitledAlbumsWithoutRequiredFolderNames() {
        val catalog = ScopedCoverCatalog(listOf(
            file("Album.jpg", listOf("Unsorted"), "generic-first-root"),
            file("Album.jpg", listOf("Source", "Singer One", "2026"), "nested-artist"),
            file("Singer Two - Album.jpg", listOf("Incoming"), "artist-prefix"),
            file("Album.jpg", listOf("Duplicates"), "generic-second-root"),
        ))
        assertEquals("nested-artist", catalog.match(listOf("Album"), "Singer One").image)
        assertEquals("artist-prefix", catalog.match(listOf("Album"), "Singer Two").image)
        assertEquals("generic-first-root", catalog.match(listOf("Album"), "Unmatched singer").image)
    }

    @Test fun sameFilenameUsesOrderedRootsAndRemovedRootDisappearsOnRebuild() {
        val first = file("Album.png", listOf("Root Z"), "first")
        val second = file("Album.png", listOf("Root A"), "second")
        assertEquals("first", ScopedCoverCatalog(listOf(first, second)).match(listOf("Album")).image)
        assertEquals("second", ScopedCoverCatalog(listOf(second, first)).match(listOf("Album")).image)
        assertEquals("second", ScopedCoverCatalog(listOf(second)).match(listOf("Album")).image)
        assertFalse(ScopedCoverCatalog<String>(emptyList()).match(listOf("Album")).present)
    }

    @Test fun recursiveTraversalVisitsOnlyDescendantsAndHandlesCyclesAndDuplicateDocuments() {
        fun dir(id: String, name: String) = CoverTreeNode(id, name, true, "dir")
        fun image(id: String, name: String) = CoverTreeNode(id, name, false, "image")
        val children = mapOf(
            "root" to listOf(dir("root/folder", "Random folder"), image("root/a", "A.jpg"),
                dir("outside", "Unauthorized")),
            "root/folder" to listOf(dir("root", "Cycle"), dir("root/folder/deep", "More")),
            "root/folder/deep" to listOf(image("root/a", "A.jpg"), image("root/folder/deep/b", "B.png")),
            "outside" to listOf(image("outside/x", "Forbidden.png")),
        )
        val queries = mutableListOf<String>()
        val files = mutableMapOf<String, List<String>>()
        walkCoverTree("root", "Selected folder", { id ->
            queries += id
            children[id].orEmpty()
        }, allowed = { it == "root" || it.startsWith("root/") }) { node, path ->
            files[node.name] = path
        }
        assertEquals(listOf("root", "root/folder", "root/folder/deep"), queries)
        assertEquals(setOf("A.jpg", "B.png"), files.keys)
        assertEquals(listOf("Selected folder", "Random folder", "More"), files["B.png"])
        assertEquals(listOf("Selected folder"), files["A.jpg"])
    }

    @Test fun externalStorageProviderRejectsNeighborAndTraversalDocuments() {
        assertTrue(coverTreeContainsDocument("primary:Artwork", "primary:Artwork"))
        assertTrue(coverTreeContainsDocument("primary:Artwork", "primary:Artwork/Sub/Album.jpg"))
        assertTrue(coverTreeContainsDocument("primary:", "primary:Artwork/Album.jpg"))
        assertTrue(coverTreeContainsDocument("1234-ABCD:Custom", "1234-abcd:Custom/F/Album.jpg"))
        assertFalse(coverTreeContainsDocument("primary:Artwork", "primary:Artwork2/Album.jpg"))
        assertFalse(coverTreeContainsDocument("primary:Artwork", "primary:Artwork/../Private/Album.jpg"))
        assertFalse(coverTreeContainsDocument("primary:Artwork", "1234-ABCD:Artwork/Album.jpg"))
        assertFalse(coverTreeContainsDocument("primary:Artwork/Sub", "primary:Artwork/Album.jpg"))
        assertFalse(coverTreeContainsDocument("primary:Artwork", "not-a-path"))
    }
}
