package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LibraryRecommendationsTest {
    @Test fun addIsIdempotentAndUpdateKeepsOriginalAdditionTime() {
        val first = saveRecommendation(emptyList(), "browseSmart:acg", "精选", "Stars Player", listOf(1,2,1), 100)
        assertEquals(listOf(1L,2L), first.single().tracks)
        assertEquals(first, saveRecommendation(first, "browseSmart:acg", "精选", "Stars Player", listOf(1,2), 200))
        val next = saveRecommendation(first, "browseSmart:acg", "精选", "Stars Player", listOf(3,1,2), 300)
        assertEquals(100L, next.single().added)
        assertEquals(300L, next.single().updated)
        assertEquals(listOf(3L,1L,2L), next.single().tracks)
        assertEquals(next, decodeSavedRecommendations(encodeSavedRecommendations(next)))
        assertTrue(isLibraryRecommendationRoute(next.single().route))
        assertEquals("browseSmart:acg", libraryRecommendationSource(next.single().route))
    }
    @Test fun savedRecommendationsShareRecentAdditionCapButAreNotLocalPlaylists() {
        val song = DeviceSong(1,"Song",listOf("Artist"),1000,1,"Album",1)
        val catalog = HubCatalog(listOf(song))
        val rec = SavedRecommendation("browseSmart:one","Mix","Stars Player",listOf(1),2000)
        val items = recentLibraryItems(listOf(song), catalog, catalog, emptyList(), mapOf(1L to 1000L), listOf(rec))
        assertTrue(items.first() is LibraryRecentItem.Recommendation)
        assertEquals(rec.route, items.first().route)
        assertTrue(items.none { it is LibraryRecentItem.Playlist })
        assertEquals(listOf(song), rec.entry(catalog).tracks)
    }
    @Test fun recommendationFilteringAndSortingUseSavedState() {
        val a = SavedRecommendation("a","A","Stars Player",listOf(1),100,lastPlayed=500, favorite=true)
        val b = SavedRecommendation("b","B","Stars Player",listOf(2),200)
        assertEquals(listOf(b,a), orderedRecommendations(listOf(a,b),LibraryFilter.All,LibrarySortOrder(LibrarySort.Added),Locale.ROOT))
        assertEquals(listOf(a), orderedRecommendations(listOf(a,b),LibraryFilter.Favorites,LibrarySortOrder(LibrarySort.Title),Locale.ROOT))
    }
    @Test fun savingGeneratedPlaylistNeverOverwritesSameNameUserPlaylist() {
        assertEquals("Mix", uniqueDiscoveryPlaylistName("Mix", emptyList()))
        assertEquals("Mix (3)", uniqueDiscoveryPlaylistName("Mix", listOf("mix", "Mix (2)")))
        assertEquals(80, uniqueDiscoveryPlaylistName("a".repeat(80), listOf("a".repeat(80))).length)
    }
    @Test fun onlyHomeMixRoutesBelongToPersonalRecommendations() {
        assertEquals(true, isHomeRecommendationRoute("homeRecommendation:personal-mix"))
        assertEquals(false, isHomeRecommendationRoute("browseSmart:acg"))
        assertEquals(HomeMixStyle.Flow, homeRecommendationStyle("homeRecommendation:personal-mix"))
    }
}
