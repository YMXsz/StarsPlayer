package mx.starsplayer.music

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ArtworkDisplaySettings(
    val fullScreenMode: FullScreenArtworkMode,
    val dynamicEnabled: Boolean,
    val folders: List<ArtworkFolderEntry>,
    val index: LocalCoverIndex,
    val onModeChange: (FullScreenArtworkMode) -> Unit,
    val onDynamicChange: (Boolean) -> Unit,
    val onAddFolder: () -> Unit,
    val onRemoveFolder: (String) -> Unit,
)

/** Keep the SAF lifecycle and preference bookkeeping out of the large player
 * scene so the actual player only observes the resulting settings and index. */
@Composable
internal fun rememberArtworkDisplaySettings(
    context: Context, libraryPreferences: SharedPreferences, uiLifecycle: Lifecycle,
    songs: List<DeviceSong>, mediaSnapshotRevision: Int,
): ArtworkDisplaySettings {
    val displayPreferences = remember(context) {
        context.getSharedPreferences("stars_player_display", Context.MODE_PRIVATE)
    }
    var fullScreenArtworkMode by remember(displayPreferences) {
        mutableStateOf(FullScreenArtworkMode.decode(
            displayPreferences.getString(FullScreenArtworkPreferenceKey, null)))
    }
    var dynamicArtworkEnabled by remember(displayPreferences) {
        mutableStateOf(displayPreferences.getBoolean(DynamicArtworkPreferenceKey, true))
    }
    fun readableArtworkTrees(): Set<String> = runCatching {
        context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }
            .map { it.uri.toString() }.toSet()
    }.getOrDefault(emptySet())
    var coverTrees by remember(displayPreferences, libraryPreferences) {
        mutableStateOf(readGrantedArtworkFolders(
            displayPreferences.getString(ArtworkFoldersPreferenceKey, null),
            libraryPreferences.getString(LegacyArtworkFolderPreferenceKey, null),
            readableArtworkTrees(),
        ).map(Uri::parse))
    }
    // Save the migration independently from the media catalogue. An explicit empty
    // list must not be repopulated by the previous single-folder preference.
    LaunchedEffect(displayPreferences, libraryPreferences) {
        displayPreferences.edit {
            putString(ArtworkFoldersPreferenceKey, encodeArtworkFolderList(coverTrees.map(Uri::toString)))
        }
        libraryPreferences.edit { remove(LegacyArtworkFolderPreferenceKey) }
    }
    fun persistArtworkTrees(trees: List<Uri>) {
        coverTrees = trees.distinct()
        displayPreferences.edit {
            putString(ArtworkFoldersPreferenceKey, encodeArtworkFolderList(coverTrees.map(Uri::toString)))
        }
    }
    var coverRevision by remember { mutableIntStateOf(0) }
    val coverTreeLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null && validCoverTree(uri)) {
            val granted = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (granted) {
                persistArtworkTrees(coverTrees + uri)
                coverRevision++
            }
        }
    }
    fun removeArtworkTree(id: String) {
        val uri = coverTrees.firstOrNull { it.toString() == id } ?: return
        persistArtworkTrees(coverTrees - uri)
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        coverRevision++
    }
    DisposableEffect(uiLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = readableArtworkTrees()
                val remaining = coverTrees.filter { it.toString() in granted }
                if (remaining != coverTrees) persistArtworkTrees(remaining)
                coverRevision++
            }
        }
        uiLifecycle.addObserver(observer)
        onDispose { uiLifecycle.removeObserver(observer) }
    }
    val fallbackArtworkFolders = remember(coverTrees) {
        coverTrees.map { uri ->
            val fallbackName = runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }
                .getOrNull()?.substringAfter(':')?.substringAfterLast('/')?.takeIf(String::isNotBlank)
                ?: uri.lastPathSegment.orEmpty()
            ArtworkFolderEntry(uri.toString(), fallbackName)
        }
    }
    val selectedArtworkTrees = coverTrees
    val artworkFolders by key(selectedArtworkTrees) {
        produceState(fallbackArtworkFolders, selectedArtworkTrees) {
            value = withContext(Dispatchers.IO) {
                selectedArtworkTrees.zip(fallbackArtworkFolders).map { (uri, fallback) ->
                    val name = runCatching {
                        val document = android.provider.DocumentsContract.buildDocumentUriUsingTree(uri,
                            android.provider.DocumentsContract.getTreeDocumentId(uri))
                        context.contentResolver.query(document,
                            arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                            null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull()?.takeIf(String::isNotBlank)
                    ArtworkFolderEntry(fallback.id, name ?: fallback.name)
                }
            }
        }
    }
    val localCoverIndex by rememberLocalCoverIndex(context, songs, mediaSnapshotRevision, coverTrees, coverRevision)
    return ArtworkDisplaySettings(
        fullScreenMode = fullScreenArtworkMode,
        dynamicEnabled = dynamicArtworkEnabled,
        folders = artworkFolders,
        index = localCoverIndex,
        onModeChange = { mode ->
            fullScreenArtworkMode = mode
            displayPreferences.edit { putString(FullScreenArtworkPreferenceKey, mode.storedValue) }
        },
        onDynamicChange = { enabled ->
            dynamicArtworkEnabled = enabled
            displayPreferences.edit { putBoolean(DynamicArtworkPreferenceKey, enabled) }
        },
        onAddFolder = { coverTreeLauncher.launch(coverTrees.lastOrNull()) },
        onRemoveFolder = ::removeArtworkTree,
    )
}
