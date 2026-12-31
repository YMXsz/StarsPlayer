package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore

/** Only derived booleans are stored. No audio or artwork is cached; edited files are rechecked. */
internal class CompilationTagCache(private val context: Context) {
    private val preferences = context.getSharedPreferences("compilation_tags_v1", Context.MODE_PRIVATE)
    private val cached = preferences.all
    private val editor = preferences.edit()
    private val version = runCatching { MediaStore.getVersion(context) }.getOrDefault("")

    fun read(id: Long, modified: Long, size: Long, generation: Long): Boolean {
        val key = id.toString()
        val fingerprint = "$version:$modified:$size:$generation:"
        val cacheable = version.isNotEmpty() && modified > 0 && size > 0 && generation > 0
        val previous = cached[key] as? String
        if (cacheable && previous?.startsWith(fingerprint) == true)
            return previous.removePrefix(fingerprint) == "1"

        val value = runCatching {
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            context.contentResolver.openFileDescriptor(uri, "r")?.let { fd ->
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { stream ->
                    readEmbeddedCompilation(stream.channel)
                }
            }
        }.getOrNull() ?: return false
        if (cacheable) editor.putString(key, fingerprint + if (value) "1" else "0")
        return value
    }

    fun finish(ids: Set<Long>) {
        cached.keys.forEach { key ->
            if (key.toLongOrNull() !in ids) editor.remove(key)
        }
        editor.apply()
    }
}