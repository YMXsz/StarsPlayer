package mx.starsplayer.music

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistAlbumDisplayTest {
    @Test fun missingArtistUsesTheLightArtworkPlaceholderGrayAndKeepsDarkTint() {
        assertEquals(androidx.compose.ui.graphics.Color(0xFFD1D1D6), artistPlaceholderBackground(false, androidx.compose.ui.graphics.Color.Black))
        assertEquals(androidx.compose.ui.graphics.Color.White.copy(alpha = .085f), artistPlaceholderBackground(true, androidx.compose.ui.graphics.Color.White))
    }

    @Test fun artistLibraryGridMatchesPortraitAndAdaptiveLandscapeAlbumColumns() {
        assertEquals(2, artistLibraryGridColumns(360, null, 11))
        assertEquals(5, artistLibraryGridColumns(700, 112, 11))
        assertEquals(6, artistLibraryGridColumns(727, 112, 11))
        assertEquals(1, artistLibraryGridColumns(50, 112, 11))
    }

    @Test fun artistColorUsesTheBottomOfTheCoverRatherThanItsDominantArea() {
        val side = 40
        val top = 0xffd14b2b.toInt()
        val bottom = 0xff174d76.toInt()
        val image = IntArray(side * side) { if (it / side >= 34) bottom else top }
        assertEquals(bottom, artistCoverBottomColor(image, side))
    }

    @Test fun artistPullExtendsTheCoverByTheEntireTopGap() {
        assertEquals(1f, artistHeroStretch(-60f, 600f), .001f)
        assertEquals(1f, artistHeroStretch(0f, 600f), .001f)
        assertEquals(1.25f, artistHeroStretch(150f, 600f), .001f)
    }

    @Test fun persistentOptionsKeepLayoutAndDirection() {
        val layout = ArtistAlbumDisplay(grid = false, sort = LibrarySortOrder(LibrarySort.Year, reversed = true))
        assertEquals(layout, ArtistAlbumDisplay.decode(layout.encode()))
        assertEquals(ArtistAlbumDisplay(), ArtistAlbumDisplay.decode(null))
        assertEquals(LibrarySort.Title, ArtistAlbumDisplay.decode("true,Artist,false").sort.option)
    }

    @Test fun artistAlbumsCanSortByTitleYearAndLibraryAddition() {
        val a = DeviceSong(1L, "Song", listOf("Artist"), 0, 22, "A", year = 2021)
        val z = DeviceSong(2L, "Song", listOf("Artist"), 0, 22, "Z", year = 2026)
        val albums = listOf(HubGroup("z", "Z", "", z, listOf(z)), HubGroup("a", "A", "", a, listOf(a)))
        fun titles(sort: LibrarySort, reversed: Boolean = false) =
            artistAlbumsInLibrary(albums, ArtistAlbumDisplay(sort = LibrarySortOrder(sort, reversed)),
                mapOf(1L to 0, 2L to 1), Locale.ENGLISH).map(HubGroup::title)
        assertEquals(listOf("A", "Z"), titles(LibrarySort.Title))
        assertEquals(listOf("Z", "A"), titles(LibrarySort.Year))
        assertEquals(listOf("A", "Z"), titles(LibrarySort.Added))
        assertEquals(listOf("Z", "A"), titles(LibrarySort.Added, reversed = true))
    }
}