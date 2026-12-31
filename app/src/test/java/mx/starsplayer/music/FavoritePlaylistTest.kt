package mx.starsplayer.music

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class FavoritePlaylistTest {
    @Test fun firstFavoriteCreatesPermanentCollectionUntilLibraryClear() {
        val initial = FavoritePlaylistTimes()
        assertEquals(initial, initial.changed(false, 10))
        val created = initial.changed(true, 20)
        assertEquals(20L, created.created)
        val emptied = created.changed(false, 30)
        assertEquals(20L, emptied.created)
        assertEquals(30L, emptied.updated)
        assertEquals(emptied, FavoritePlaylistTimes.restore(20, 30, false, 40))
        assertEquals(initial, FavoritePlaylistTimes.restore(0, 0, false, 40))
    }

    @Test fun legacyFavoritesGetACollectionWithoutDuplicatingTrackStore() {
        assertEquals(FavoritePlaylistTimes(99, 99), FavoritePlaylistTimes.restore(0, 0, true, 99))
        val favorites = SavedSongs.decode("1,2").add(3).add(3).remove(1)
        assertEquals(listOf(3L, 2L), favorites.newestFirst)
    }

    @Test fun virtualCollectionUsesStableRouteAndAlwaysAppearsFirst() {
        val virtual = LocalPlaylistEntry("Favorite Songs", null, added = 10, systemFavorite = true, pinned = true)
        val sameName = LocalPlaylistEntry("Favorite Songs", null, pinned = true)
        val folder = LocalPlaylistEntry("AA", null, "folder")
        assertNotEquals(sameName.route, virtual.route)
        assertTrue(isFavoriteSongsPlaylistRoute(virtual.route))
        assertTrue(isPlaylistDetailRoute(virtual.route))
        assertNull(playlistNameForRoute(virtual.route))
        val entries = listOf(folder, sameName, virtual)
        for (sort in listOf(LibrarySort.Title, LibrarySort.PlaylistType, LibrarySort.Added)) {
            assertEquals(virtual, localPlaylistEntriesIn(entries, null, LibraryFilter.All,
                LibrarySortOrder(sort), Locale.ROOT).first())
        }
        assertEquals(listOf(virtual), localPlaylistEntriesIn(entries, null, LibraryFilter.Favorites,
            LibrarySortOrder(LibrarySort.Title), Locale.ROOT))
    }
    @Test fun starMotionMatchesUnobstructedReferenceBounce() {
        val spec = FavoriteStarMotion.selectionSpec().vectorize(Float.VectorConverter)
        fun scaleAt(millis: Long) = spec.getValueFromNanos(
            millis * 1_000_000L, AnimationVector1D(1f), AnimationVector1D(1f), AnimationVector1D(0f),
        ).value
        assertEquals(1f, scaleAt(0), .001f)
        assertEquals(1f, scaleAt(70), .001f)
        assertTrue(scaleAt(135) > 1f && scaleAt(135) < 1.23f)
        assertEquals(1.23f, scaleAt(220), .001f)
        assertEquals(1.23f, scaleAt(250), .001f)
        assertEquals(.88f, scaleAt(445), .001f)
        assertTrue(scaleAt(575) > .88f && scaleAt(575) < 1f)
        assertEquals(1f, scaleAt(700), .001f)
        for (millis in 0L..700L step 10) assertTrue(scaleAt(millis) in .879f..1.231f)
    }
}
