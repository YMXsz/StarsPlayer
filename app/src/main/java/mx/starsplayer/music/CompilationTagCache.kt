package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore

internal data class CatalogCompilationRequest(
    val id: Long,
    val modified: Long,
    val size: Long,
    val generation: Long,
) {
    fun fingerprint(version: String): String? =
        if (version.isNotEmpty() && modified > 0 && size > 0 && generation > 0)
            "$version:$modified:$size:$generation:" else null
}

/** Only derived booleans are stored. No audio or artwork is cached; edited files are rechecked. */
internal class CompilationTagCache(private val context: Context) {
    private val preferences = context.getSharedPreferences("compilation_tags_v1", Context.MODE_PRIVATE)
    private val cached = preferences.all
    private val editor = preferences.edit()
    private val version = runCatching { MediaStore.getVersion(context) }.getOrDefault("")

    fun cached(request: CatalogCompilationRequest): Boolean? {
        val fingerprint = request.fingerprint(version) ?: return null
        val previous = cached[request.id.toString()] as? String ?: return null
        if (!previous.startsWith(fingerprint)) return null
        return when (previous.removePrefix(fingerprint)) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    /** Null is unread/failed, not the absence of an embedded compilation tag. */
    fun read(request: CatalogCompilationRequest): Boolean? {
        cached(request)?.let { return it }
        val value = runCatching {
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, request.id)
            context.contentResolver.openFileDescriptor(uri, "r")?.let { fd ->
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { stream ->
                    readEmbeddedCompilation(stream.channel)
                }
            }
        }.getOrNull() ?: return null
        request.fingerprint(version)?.let { fingerprint ->
            editor.putString(request.id.toString(), fingerprint + if (value) "1" else "0")
        }
        return value
    }

    fun finish(ids: Set<Long>) {
        cached.keys.forEach { key ->
            if (key.toLongOrNull() !in ids) editor.remove(key)
        }
        editor.apply()
    }
}