package mx.starsplayer.music

import java.text.Collator
import java.util.Locale

internal fun libraryCompilationAlbums(
    catalog: HubCatalog,
    favoriteIds: Set<Long>,
    filter: LibraryFilter,
    order: LibrarySortOrder,
    recentOrder: Map<Long, Int>,
    locale: Locale,
    fullCatalog: HubCatalog = catalog,
): List<HubGroup> {
    val groups = catalog.albums.filter { album ->
        val compilation = (fullCatalog.groups[album.route] ?: album).isCompilationRelease()
        compilation && (filter != LibraryFilter.Favorites || album.tracks.any { it.id in favoriteIds })
    }
    val collator = Collator.getInstance(locale)
    val byName = Comparator<HubGroup> { a, b -> collator.compare(a.title, b.title) }
    val comparator = when (order.option) {
        LibrarySort.Artist -> Comparator<HubGroup> { a, b -> collator.compare(a.subtitle, b.subtitle) }.then(byName)
        LibrarySort.Added -> compareBy<HubGroup> { album ->
            album.tracks.minOf { recentOrder[it.id] ?: Int.MAX_VALUE }
        }.then(byName)
        LibrarySort.Year -> compareByDescending<HubGroup> { album ->
            album.tracks.firstOrNull { it.year > 0 }?.year ?: 0
        }.then(byName)
        else -> byName
    }
    return order.applyTo(groups.sortedWith(comparator))
}
