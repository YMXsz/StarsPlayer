package mx.starsplayer.music

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.MediaStore
import android.util.Log
import io.github.zennmn.lyrickt.LyricSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

internal data class LyricIndexStatus(val refreshing: Boolean = false, val revision: Int = 0)

internal data class IndexedAudio(
    val file: File?,
    val modified: Long,
    val bytes: Long,
    val generation: Long,
)

internal data class LyricFileStamp(val absolutePath: String, val modified: Long, val bytes: Long)

internal fun lyricIndexLanguagePrefix(language: String): String = "ttml-v5:$language:"

internal fun lyricSourceFingerprint(
    audio: IndexedAudio?,
    audioFile: LyricFileStamp?,
    sidecars: List<LyricFileStamp>,
    preferredLanguage: String = "zh-Hans",
): String {
    val hash = MessageDigest.getInstance("SHA-256")
    fun part(value: String) {
        hash.update(value.length.toString().toByteArray())
        hash.update(58.toByte())
        hash.update(value.toByteArray())
    }
    fun addFile(file: LyricFileStamp?) {
        part(file?.absolutePath.orEmpty())
        part((file?.modified ?: 0L).toString())
        part((file?.bytes ?: 0L).toString())
    }
    // Invalidate derived text when the parser or index normalization changes.
    val languagePrefix = lyricIndexLanguagePrefix(preferredLanguage)
    part(languagePrefix)
    part((audio?.modified ?: 0L).toString())
    part((audio?.bytes ?: 0L).toString())
    part((audio?.generation ?: 0L).toString())
    addFile(audioFile)
    sidecars.forEach(::addFile)
    return languagePrefix + hash.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

internal fun foldLyricSearch(text: String): String = buildString(text.length) {
    text.forEach { append(it.uppercaseChar().lowercaseChar()) }
}

private fun File.stamp() = LyricFileStamp(absolutePath, lastModified(), length())

/** Device-local derived cache. Lookup never opens an audio file or a lyric sidecar. */
internal class LocalLyricsIndex(private val context: Context) : AutoCloseable {
    companion object {
        private var instance: LocalLyricsIndex? = null

        @Synchronized
        fun get(context: Context): LocalLyricsIndex =
            instance ?: LocalLyricsIndex(context.applicationContext).also { instance = it }
    }

    override fun close() = database.close()
    private val database = LyricIndexDatabase(context)
    private val refreshLock = Mutex()
    private val mutableStatus = MutableStateFlow(LyricIndexStatus())
    val status = mutableStatus.asStateFlow()

    /** Original parsed content, including timestamps, for a dedicated viewer or playback. */
    suspend fun loadDocument(song: DeviceSong): LyricSong? = findPlayerLyricsDocument(context, song)

    suspend fun refresh(
        songs: List<DeviceSong>, gate: CatalogBackgroundWorkGate? = null,
        preferredLanguage: String = context.getString(R.string.lyric_translation_language_tag),
    ) = refreshLock.withLock {
        mutableStatus.value = mutableStatus.value.copy(refreshing = true)
        try {
            withContext(Dispatchers.IO) { refreshCache(songs, gate, preferredLanguage) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("StarsPlayerLyrics", "Cannot refresh lyric index", error)
        } finally {
            mutableStatus.value = mutableStatus.value.copy(refreshing = false)
        }
    }

    private suspend fun <T> indexStep(gate: CatalogBackgroundWorkGate?, action: suspend () -> T): T =
        if (gate != null) gate.step(CatalogBackgroundWork.Lyrics, action) else action()

    private suspend fun refreshCache(songs: List<DeviceSong>, gate: CatalogBackgroundWorkGate?, preferredLanguage: String) {
        val db = indexStep(gate) { database.writableDatabase }
        val stamps = mutableMapOf<Long, String>()
        indexStep(gate) {
            db.query("lyrics", arrayOf("song_id", "signature"), null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    stamps[cursor.getLong(0)] = cursor.getString(1)
                }
            }
        }
        val ids = songs.mapTo(HashSet(songs.size)) { it.id }
        val removed = stamps.keys.filterNot(ids::contains)
        if (removed.isNotEmpty()) {
            indexStep(gate) {
                db.transaction {
                    removed.chunked(400).forEach { batch ->
                        db.delete("lyrics", "song_id IN (" + batch.joinToString(",") { "?" } + ")", batch.map(Long::toString).toTypedArray())
                    }
                }
                changed()
            }
        }
        if (songs.isEmpty()) return
        val sources = indexStep(gate) { readAudioSources(ids) }
        val neighbors = SearchLyricNeighbors()
        val pending = ArrayList<ContentValues>(24)
        var lastFlush = android.os.SystemClock.elapsedRealtime()

        fun flush() {
            if (pending.isEmpty()) return
            db.transaction {
                pending.forEach { values -> db.replaceOrThrow("lyrics", null, values) }
            }
            pending.clear()
            lastFlush = android.os.SystemClock.elapsedRealtime()
            changed()
        }

        for (song in songs.sortedByDescending(DeviceSong::dateAdded)) {
            currentCoroutineContext().ensureActive()
            val source = sources[song.id] ?: continue
            val needsPacing = indexStep(gate) {
                val sidecars = source.file?.let { sameFolderLyricFiles(it, neighbors) }.orEmpty()
                val signature = lyricSourceFingerprint(source, source.file?.stamp(), sidecars.map(File::stamp), preferredLanguage)
                if (stamps[song.id] == signature) return@indexStep false
                val document = findPlayerLyricsDocument(context, song, indexedSidecars = sidecars, preferredLanguage = preferredLanguage)
                // Keep the searchable snapshot below Android's cursor-row limits.
                val lines = document?.let(::searchableLyricLines).orEmpty()
                val body = buildString {
                    for (line in lines) {
                        val available = 500_000 - length
                        if (available <= 0) break
                        if (isNotEmpty()) append('\n')
                        if (line.length >= available) {
                            val end = available.coerceAtMost(line.length)
                            append(line, 0, if (end < line.length && line[end].isLowSurrogate()) end - 1 else end)
                            break
                        }
                        append(line)
                    }
                }
                pending += ContentValues(4).apply {
                    put("song_id", song.id)
                    put("signature", signature)
                    put("body", body)
                    put("folded", foldLyricSearch(body))
                }
                if (pending.size >= 24 || android.os.SystemClock.elapsedRealtime() - lastFlush >= 550L) flush()
                true
            }
            if (needsPacing) gate?.pace(CatalogBackgroundWork.Lyrics)
        }
        indexStep(gate) { flush() }
    }

    private fun changed() {
        val previous = mutableStatus.value
        mutableStatus.value = previous.copy(revision = previous.revision + 1)
    }

    @Suppress("DEPRECATION")
    private suspend fun readAudioSources(ids: Set<Long>): Map<Long, IndexedAudio> {
        val result = HashMap<Long, IndexedAudio>(ids.size)
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.GENERATION_MODIFIED)
        val cursor = context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            columns, null, null, null) ?: return result
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val id = it.getLong(0)
                if (id in ids) {
                    val file = it.getString(1)?.takeIf(String::isNotBlank)?.let(::File)?.takeIf(File::isAbsolute)
                    result[id] = IndexedAudio(file, it.getLong(2), it.getLong(3), it.getLong(4))
                }
            }
        }
        return result
    }

    suspend fun search(query: String, allowedIds: Set<Long>): Map<Long, String> = withContext(Dispatchers.IO) {
        val terms = query.searchTerms().map(::foldLyricSearch).distinct().take(32)
        if (terms.isEmpty() || allowedIds.isEmpty()) return@withContext emptyMap()
        try {
            val db = database.readableDatabase
            val results = LinkedHashMap<Long, String>()
            // During a locale change the index refresh is incremental. Never show
            // stale translation excerpts from the previous UI language.
            val languagePrefix = lyricIndexLanguagePrefix(context.getString(R.string.lyric_translation_language_tag))
            val where = "signature LIKE ? AND " + terms.joinToString(" AND ") { "instr(folded, ?) > 0" }
            val args = (listOf(languagePrefix + "%") + terms).toTypedArray()
            db.query("lyrics", arrayOf("song_id", "body"), where, args, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val id = cursor.getLong(0)
                    if (id !in allowedIds) continue
                    findLyricExcerpt(cursor.getString(1).lines(), query)?.let { results[id] = it }
                }
            }
            results
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("StarsPlayerLyrics", "Cannot query lyric index", error)
            emptyMap()
        }
    }
}

private class LyricIndexDatabase(context: Context) : SQLiteOpenHelper(
    context, File(context.noBackupFilesDir, "player-lyrics-index.db").absolutePath, null, 1,
) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE lyrics (
                song_id INTEGER PRIMARY KEY,
                signature TEXT NOT NULL,
                body TEXT NOT NULL,
                folded TEXT NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS lyrics")
        onCreate(db)
    }
}

private inline fun SQLiteDatabase.transaction(block: () -> Unit) {
    beginTransactionNonExclusive()
    try {
        block()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}
