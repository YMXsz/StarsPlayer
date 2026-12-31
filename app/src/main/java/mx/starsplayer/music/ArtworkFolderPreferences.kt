package mx.starsplayer.music

/** Display settings are kept apart from the library catalogue and its reset. */
internal const val ArtworkFoldersPreferenceKey = "artwork_folder_uris"
internal const val LegacyArtworkFolderPreferenceKey = "cover_tree_uri"
internal const val DynamicArtworkPreferenceKey = "dynamic_artwork_enabled"

/** URIs are percent-encoded strings, so a newline separates complete tree IDs.
 * Preserve selection order for deterministic duplicate-name resolution. */
internal fun encodeArtworkFolderList(folders: Iterable<String>): String =
    folders.filter(String::isNotBlank).distinct().joinToString("\n")

/** An absent new value permits one-time migration; an explicitly empty list
 * never resurrects the user's removed legacy folder. Revoked grants are dropped. */
internal fun readGrantedArtworkFolders(
    current: String?, legacy: String?, readableTrees: Set<String>,
): List<String> = (current?.lineSequence() ?: listOfNotNull(legacy).asSequence())
    .filter { it.isNotBlank() && it in readableTrees }.distinct().toList()
