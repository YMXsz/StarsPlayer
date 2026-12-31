package mx.starsplayer.music

import android.content.ContentResolver
import android.content.ContentValues
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LyricsIndexQueryTest {
    @Test fun queryCanReadPersistedLyricsWithoutAnyMediaSource() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = Files.createTempDirectory(app.cacheDir.toPath(), "lyrics-index-test").toFile()
        val isolated = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = dir
            override fun getContentResolver(): ContentResolver = error("Search must not read the media provider")
        }
        try {
            LocalLyricsIndex(isolated).use { index ->
                assertEquals(emptyMap<Long, String>(), index.search("moon", setOf(3L)))
            }
            val file = File(dir, "player-lyrics-index.db")
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                val body = "一轮月亮\nBlue Moon"
                db.insertOrThrow("lyrics", null, ContentValues().apply {
                    put("song_id", 3L)
                    put("signature", "test")
                    put("body", body)
                    put("folded", foldLyricSearch(body))
                })
            }
            LocalLyricsIndex(isolated).use { index ->
                assertEquals(mapOf(3L to "Blue Moon"), index.search("moon", setOf(3L)))
                assertEquals(mapOf(3L to "一轮月亮"), index.search("月", setOf(3L)))
                assertEquals(emptyMap<Long, String>(), index.search("moon", setOf(4L)))
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
