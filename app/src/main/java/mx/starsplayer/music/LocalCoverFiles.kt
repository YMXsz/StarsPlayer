package mx.starsplayer.music

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.DocumentsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class CoverFileKind { Image, Video }
internal data class CoverFile(val name: String, val uri: Uri, val kind: CoverFileKind)
internal data class LocalCoverFiles(val image: CoverFile? = null, val video: CoverFile? = null) {
    val present get() = image != null || video != null
}

private val stillCoverExts = listOf("png", "jpg", "jpeg", "webp", "avif", "heic")
private val motionCoverExts = listOf("mp4", "m4v", "webm")
internal fun coverFileKind(name: String): CoverFileKind? = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    in stillCoverExts -> CoverFileKind.Image
    in motionCoverExts -> CoverFileKind.Video
    else -> null
}

/** A scoped cover can live in any selected folder or descendant. Directory
 * names are optional matching hints, never a prerequisite for scanning. */
internal data class ScopedCover<T>(
    val name: String,
    val kind: CoverFileKind,
    val directoryNames: List<String>,
    val value: T,
)
internal data class ScopedCoverMatch<T>(val image: T? = null, val video: T? = null) {
    val present get() = image != null || video != null
}

/** Index exact filename stems once. Input order is deterministic (folder
 * selection order and breadth-first traversal), so duplicate identical names
 * remain stable and can be distinguished by an artist-specific hint. */
internal class ScopedCoverCatalog<T>(files: List<ScopedCover<T>>) {
    private val byStem = files.groupBy { it.name.substringBeforeLast('.') }

    private fun find(exactNames: List<String>, artistFolder: String? = null, allowMotion: Boolean): ScopedCoverMatch<T> {
        for (name in exactNames.filter(String::isNotBlank).distinct()) {
            val stems = listOf("$name.cover", "$name.artwork", name)
            val ordered = stems.flatMap { byStem[it].orEmpty() }
                .filter { artistFolder == null || artistFolder in it.directoryNames }
                .sortedWith(compareBy<ScopedCover<T>> { stems.indexOf(it.name.substringBeforeLast('.')) }
                    .thenBy { file ->
                        val extensions = if (file.kind == CoverFileKind.Image) stillCoverExts else motionCoverExts
                        extensions.indexOf(file.name.substringAfterLast('.').lowercase(Locale.ROOT))
                    }.thenBy { it.name })
            val result = ScopedCoverMatch(ordered.firstOrNull { it.kind == CoverFileKind.Image }?.value,
                if (allowMotion) ordered.firstOrNull { it.kind == CoverFileKind.Video }?.value else null)
            if (result.present) return result
        }
        return ScopedCoverMatch()
    }

    fun match(exactNames: List<String>, artist: String? = null, allowMotion: Boolean = true): ScopedCoverMatch<T> {
        val specific = artist?.takeIf(String::isNotBlank)
        // Preserve artist-specific matching priority for ambiguous album names,
        // regardless of what the parent folders happen to be called.
        if (specific != null) {
            find(exactNames, artistFolder = specific, allowMotion = allowMotion).takeIf { it.present }?.let { return it }
            find(exactNames.map { "$specific - $it" }, allowMotion = allowMotion).takeIf { it.present }?.let { return it }
        }
        return find(exactNames, allowMotion = allowMotion)
    }
}

/** Exact filename stem match only. A .cover or .artwork suffix explicitly
 * marks sidecars for tracks whose filenames already contain artist credits. */
internal fun matchCoverFiles(files: List<CoverFile>, exactNames: List<String>, allowMotion: Boolean = true): LocalCoverFiles {
    val match = ScopedCoverCatalog(files.map { ScopedCover(it.name, it.kind, emptyList(), it) })
        .match(exactNames, allowMotion = allowMotion)
    return LocalCoverFiles(match.image, match.video)
}

internal class LocalCoverIndex(
    val track: Map<Long, LocalCoverFiles> = emptyMap(),
    val album: Map<Long, LocalCoverFiles> = emptyMap(),
    val artist: Map<String, CoverFile> = emptyMap(),
) {
    fun forSong(song: DeviceSong?): LocalCoverFiles? = song?.let { track[it.id] ?: if (it.albumTitleMissing) null else album[it.albumId] }
    fun forAlbum(song: DeviceSong?): LocalCoverFiles? = song?.let { (if (it.albumTitleMissing) null else album[it.albumId]) ?: track[it.albumArtworkTrackId] }
    fun artistUri(route: String): Uri? = artist[artistContentRoute(route)]?.uri
}
internal val LocalCoverIndexState = staticCompositionLocalOf { LocalCoverIndex() }

/** Provider-independent, iterative traversal. Every document is visited once
 * per root, including directories, so aliases/cycles cannot cause recursion. */
internal data class CoverTreeNode<T>(val id: String, val name: String, val isDirectory: Boolean, val value: T)

internal fun <T> walkCoverTree(
    rootId: String,
    rootName: String?,
    children: (String) -> List<CoverTreeNode<T>>,
    allowed: (String) -> Boolean = { true },
    checkActive: () -> Unit = {},
    onFile: (CoverTreeNode<T>, List<String>) -> Unit,
) {
    if (rootId.isBlank() || !allowed(rootId)) return
    val pending = ArrayDeque<Pair<String, List<String>>>()
    val visited = hashSetOf(rootId)
    pending.addLast(rootId to listOfNotNull(rootName?.takeIf(String::isNotBlank)))
    while (pending.isNotEmpty()) {
        checkActive()
        val (directoryId, path) = pending.removeFirst()
        val entries = children(directoryId).sortedWith(compareBy<CoverTreeNode<T>> { it.name }.thenBy { it.id })
        for (entry in entries) {
            checkActive()
            if (entry.id.isBlank() || !allowed(entry.id) || !visited.add(entry.id)) continue
            if (entry.isDirectory) pending.addLast(entry.id to (path + entry.name))
            else onFile(entry, path)
        }
    }
}

/** Only explicitly selected SAF trees are searched. The media catalog is
 * queried solely for audio DISPLAY_NAME values belonging to existing songs;
 * no direct paths, ancestors, or MediaStore images/videos are searched. */
internal suspend fun buildLocalCoverIndex(context: Context, songs: List<DeviceSong>,
    coverTrees: List<Uri> = emptyList()): LocalCoverIndex = withContext(Dispatchers.IO) {
    if (songs.isEmpty() || coverTrees.isEmpty()) return@withContext LocalCoverIndex()
    val all = ArrayList<ScopedCover<CoverFile>>()
    val seenFiles = HashSet<Pair<String?, String>>()
    for (tree in coverTrees.distinct()) {
        ensureActive()
        if (!validCoverTree(tree)) continue
        // Defense in depth: a saved root is not sufficient if the provider
        // grant was revoked between selection restoration and this scan.
        val granted = runCatching {
            context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        }.getOrDefault(false)
        if (!granted) continue
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
        val rootName = grantedRootDisplayName(context, tree, rootId)
        val allowed: (String) -> Boolean = if (tree.authority == ExternalStorageDocuments) {
            { id -> coverTreeContainsDocument(rootId, id) }
        } else {
            // Non-filesystem document providers use opaque IDs. Only their
            // child-query results are followed, via the selected tree URI.
            { true }
        }
        walkCoverTree(rootId, rootName, { id -> grantedChildren(context, tree, id) },
            allowed, checkActive = { ensureActive() }) { node, path ->
            val doc = node.value
            val kind = coverFileKind(doc.name) ?: return@walkCoverTree
            if (doc.size == 0L) return@walkCoverTree
            if (!seenFiles.add(tree.authority to doc.id)) return@walkCoverTree
            val uri = runCatching {
                DocumentsContract.buildDocumentUriUsingTree(tree, doc.id).buildUpon()
                    .appendQueryParameter("mtime", doc.changed.toString())
                    .appendQueryParameter("bytes", doc.size.toString()).build()
            }.getOrNull() ?: return@walkCoverTree
            all += ScopedCover(doc.name, kind, path, CoverFile(doc.name, uri, kind))
        }
    }
    if (all.isEmpty()) return@withContext LocalCoverIndex()
    val catalog = ScopedCoverCatalog(all)
    val sourceNames = HashMap<Long, String>()
    for (ids in songs.map(DeviceSong::id).distinct().chunked(300)) {
        ensureActive()
        runCatching {
            val markers = List(ids.size) { "?" }.joinToString(",")
            context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.Audio.Media._ID} IN ($markers)", ids.map(Long::toString).toTypedArray(), null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    ensureActive()
                    val id = cursor.getLong(0)
                    cursor.getString(1)?.takeIf(String::isNotBlank)?.let {
                        sourceNames[id] = it.substringBeforeLast('.')
                    }
                }
            }
        }
    }
    ensureActive()
    val track = LinkedHashMap<Long, LocalCoverFiles>()
    val album = LinkedHashMap<Long, LocalCoverFiles>()
    val artist = LinkedHashMap<String, CoverFile>()
    val matchedArtistRoutes = HashSet<String>()
    for (song in songs) {
        ensureActive()
        val sourceName = sourceNames[song.id].orEmpty()
        val albumArtist = song.albumArtist.takeUnless { it == song.missingLabels.artist }
        val trackMatch = catalog.match(listOf(song.title, sourceName), albumArtist)
        if (trackMatch.present) track[song.id] = LocalCoverFiles(trackMatch.image, trackMatch.video)
        if (song.albumId > 0 && song.albumId !in album && !song.albumTitleMissing) {
            val match = catalog.match(listOf(song.album), albumArtist)
            if (match.present) album[song.albumId] = LocalCoverFiles(match.image, match.video)
        }
        // Artist material is resolved exclusively by its actual artist name,
        // never used as an implicit track/album cover.
        for (name in song.artists + song.albumArtist) {
            if (name.isBlank() || name == song.missingLabels.artist) continue
            val route = "hubArtist:" + name.lowercase(Locale.ROOT)
            if (route in artist || route in matchedArtistRoutes) continue
            // A colliding song/album name is ambiguous; check another song
            // by that artist instead of taking a track cover as an artist photo.
            if (name == song.title || name == song.album || name == sourceName) continue
            matchedArtistRoutes.add(route)
            catalog.match(listOf(name), allowMotion = false).image?.let { artist[route] = it }
        }
    }
    LocalCoverIndex(track, album, artist)
}

@Composable
internal fun rememberLocalCoverIndex(context: Context, songs: List<DeviceSong>, revision: Int,
    coverTrees: List<Uri> = emptyList(), coverRevision: Int = 0): State<LocalCoverIndex> =
    // A changed root set immediately invalidates the previous override index,
    // before reading any new roots. Removing a folder cannot leave its old art.
    key(coverTrees) {
        produceState(LocalCoverIndex(), context, songs, revision, coverTrees, coverRevision) {
            value = buildLocalCoverIndex(context, songs, coverTrees)
        }
    }

private const val ExternalStorageDocuments = "com.android.externalstorage.documents"

/** Convert only actual ExternalStorageProvider paths. Exact path components
 * prevent confusing Music with Music2, or an adjacent ungranted folder. */
internal fun coverTreeRelativePath(treeDocumentId: String, folderPath: String): List<String>? {
    val colon = treeDocumentId.indexOf(':')
    if (colon <= 0) return null
    val volume = treeDocumentId.substring(0, colon)
    val relative = treeDocumentId.substring(colon + 1).trim('/').split('/').filter(String::isNotEmpty)
    val rootPath = when {
        volume.equals("primary", true) -> when {
            folderPath == "/sdcard" || folderPath.startsWith("/sdcard/") -> "/sdcard"
            folderPath == "/storage/self/primary" || folderPath.startsWith("/storage/self/primary/") -> "/storage/self/primary"
            folderPath.startsWith("/storage/emulated/") -> {
                val user = folderPath.removePrefix("/storage/emulated/").substringBefore('/')
                if (user.isEmpty() || !user.all(Char::isDigit)) return null
                "/storage/emulated/$user"
            }
            else -> return null
        }
        volume.matches(Regex("[a-fA-F0-9]{4}-[a-fA-F0-9]{4}")) -> "/storage/$volume"
        else -> return null
    }
    if (folderPath != rootPath && !folderPath.startsWith("$rootPath/")) return null
    val path = folderPath.removePrefix(rootPath).trim('/').split('/').filter(String::isNotEmpty)
    if ((relative + path).any { it == "." || it == ".." }) return null
    if (path.size < relative.size || path.take(relative.size) != relative) return null
    return path.drop(relative.size)
}

internal fun validCoverTree(uri: Uri): Boolean =
    uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
        runCatching { DocumentsContract.isTreeUri(uri) && DocumentsContract.getTreeDocumentId(uri).isNotBlank() }
            .getOrDefault(false)

/** ExternalStorageProvider identifiers describe paths. Reject any neighbor,
 * different volume, traversal, or malformed document even if a provider ever
 * returns one in its child listing. */
internal fun coverTreeContainsDocument(rootId: String, documentId: String): Boolean {
    fun split(value: String): Pair<String, List<String>>? {
        val colon = value.indexOf(':')
        if (colon <= 0) return null
        val volume = value.substring(0, colon)
        val path = value.substring(colon + 1).trim('/').split('/').filter(String::isNotEmpty)
        if (path.any { it == "." || it == ".." }) return null
        return volume to path
    }
    val (rootVolume, root) = split(rootId) ?: return false
    val (volume, path) = split(documentId) ?: return false
    return rootVolume.equals(volume, ignoreCase = true) && path.size >= root.size && path.take(root.size) == root
}

private data class CoverDocument(val id: String, val name: String, val mime: String, val changed: Long, val size: Long)

private fun grantedRootDisplayName(context: Context, tree: Uri, rootId: String): String? = runCatching {
    val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
    context.contentResolver.query(root, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull()

private fun grantedChildren(context: Context, tree: Uri, id: String): List<CoverTreeNode<CoverDocument>> {
    val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
    val identityColumns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
    fun query(cols: Array<String>): List<CoverTreeNode<CoverDocument>>? = runCatching {
        context.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
            val changedColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            buildList {
                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1).orEmpty()
                    val mime = cursor.getString(2).orEmpty()
                    val changed = if (changedColumn < 0 || cursor.isNull(changedColumn)) -1L else cursor.getLong(changedColumn)
                    val size = if (sizeColumn < 0 || cursor.isNull(sizeColumn)) -1L else cursor.getLong(sizeColumn)
                    val doc = CoverDocument(documentId, name, mime, changed, size)
                    add(CoverTreeNode(documentId, name, mime == DocumentsContract.Document.MIME_TYPE_DIR, doc))
                }
            }
        }
    }.getOrNull()
    // Optional metadata columns are absent on some document providers.
    // Retry with only required document identity columns in that case.
    return query(identityColumns + arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_SIZE)) ?: query(identityColumns).orEmpty()
}
