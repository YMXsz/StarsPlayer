package mx.starsplayer.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricVoice
import io.github.zennmn.lyrickt.NativeLyricsView
import io.github.zennmn.lyrickt.TtmlLyricsParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset


private val lyricExtensions = listOf("ttml", "word.ttml", "lrc", "txt")

/** The tablet mini player can open lyrics before the full page is shown. */
internal fun playerLyricsLoadNeeded(
    songId: Long?, hasAudioPermission: Boolean, expanded: Boolean, tabletMini: Boolean,
): Boolean = songId != null && hasAudioPermission && (expanded || tabletMini)

/** A completed read can describe only the track whose source was parsed. */
internal fun playerLyricsBelongToSong(songId: Long?, completedSongId: Long?): Boolean =
    songId != null && songId == completedSongId

internal fun playerMediaUri(songId: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)

@Suppress("DEPRECATION")
internal fun playerAudioFile(context: Context, uri: Uri): File? =
    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        cursor.getString(0)?.takeIf(String::isNotBlank)?.let(::File)?.takeIf(File::isAbsolute)
    }

/** Only inspect same-name files next to the audio itself; never search other directories. */
internal fun sameFolderLyricFiles(audioFile: File, neighbors: SearchLyricNeighbors? = null): List<File> {
    val parent = audioFile.parentFile?.canonicalFile ?: return emptyList()
    val stem = audioFile.name.substringBeforeLast('.', audioFile.name)
    val names = if (neighbors == null) parent.list().orEmpty() else null
    return lyricExtensions.flatMap { extension ->
        val exact = "$stem.$extension"
        val matches = (neighbors?.names(parent, exact) ?: names.orEmpty().filter { it.equals(exact, ignoreCase = true) }).sortedBy { it != exact }
        matches.ifEmpty { listOf(exact) }.mapNotNull { name ->
            val candidate = File(parent, name)
            candidate.takeIf { it.isFile && it.canonicalFile.parentFile == parent }
        }
    }
}

private fun InputStream.readLyricText(): String {
    val bytes = use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            require(out.size() + count <= MaxLyricsBytes)
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
    val text = if (bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ||
            bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())) {
        bytes.toString(Charsets.UTF_16)
    } else {
        runCatching { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { bytes.toString(Charset.forName("GB18030")) }
    }
    return text.removePrefix("\uFEFF").trim()
}

/** Turn untimed lyrics into a reader, retaining authored paragraph breaks and credit lines. */
internal fun parsePlainPlayerLyrics(text: String): LyricSong {
    val lines = ArrayList<LyricLine>()
    var afterBlank = false
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isBlank()) {
            afterBlank = lines.isNotEmpty()
        } else {
            lines += LyricLine(begin = 0, end = 0, main = LyricVoice(text = line), sectionBreakBefore = afterBlank)
            afterBlank = false
            if (lines.size == 4096) break
        }
    }
    return LyricSong(timing = "None", lines = lines)
}

internal suspend fun parsePlayerLyricsDocument(
    text: String, durationMs: Long, allowPlain: Boolean, preferredLanguage: String = "zh-Hans",
): LyricSong? {
    if (text.isBlank()) return null
    val trimmed = text.trim().removePrefix("\uFEFF").trimStart()
    val candidate = if (trimmed.startsWith("<") && !hasPlayerLrcTimestampPrefix(trimmed)) {
        if (trimmed.contains("<!DOCTYPE", ignoreCase = true) || trimmed.contains("<!ENTITY", ignoreCase = true)) return null
        TtmlLyricsParser.parse(trimmed, preferredLanguage)
    } else {
        val timed = parsePlayerLrc(trimmed, durationMs, preferredLanguage)
        if (timed.lines.isNotEmpty() || !allowPlain) timed else parsePlainPlayerLyrics(trimmed)
    }
    return candidate.takeIf { it.lines.any { line -> line.main.text.isNotBlank() || line.main.tokens.isNotEmpty() } }
}

internal suspend fun findPlayerLyrics(context: Context, song: DeviceSong): NativeLyricsView.PreparedSong? =
    readPlayerLyrics(context, song, preferredLanguage = context.getString(R.string.lyric_translation_language_tag)) { NativeLyricsView.prepareSong(it, followAtLineStart = true) }

/** Shared decoded document entry point: also usable by a future standalone lyric viewer. */
internal suspend fun findPlayerLyricsDocument(
    context: Context,
    song: DeviceSong,
    indexedSidecars: List<File>? = null,
    preferredLanguage: String = context.getString(R.string.lyric_translation_language_tag),
): LyricSong? = readPlayerLyrics(context, song, indexedSidecars, preferredLanguage) { it }

private suspend fun <T> readPlayerLyrics(
    context: Context,
    song: DeviceSong,
    indexedSidecars: List<File>? = null,
    preferredLanguage: String = context.getString(R.string.lyric_translation_language_tag),
    transform: (LyricSong) -> T,
): T? {
    val uri = playerMediaUri(song.id)
    val sidecars = indexedSidecars ?: withContext(Dispatchers.IO) {
        runCatching { playerAudioFile(context, uri)?.let { sameFolderLyricFiles(it) } }.getOrNull().orEmpty()
    }
    suspend fun parse(text: String, plain: Boolean): T? = withContext(Dispatchers.Default) {
        try {
            parsePlayerLyricsDocument(text, song.durationMs, allowPlain = plain, preferredLanguage = preferredLanguage)?.let(transform)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    var audioStream: ParcelFileDescriptor.AutoCloseInputStream? = null
    var attemptedAudioOpen = false
    suspend fun embedded(reader: (java.nio.channels.SeekableByteChannel) -> String?): String? = withContext(Dispatchers.IO) {
        runCatching {
            if (!attemptedAudioOpen) {
                attemptedAudioOpen = true
                audioStream = context.contentResolver.openFileDescriptor(uri, "r")?.let { fd ->
                    ParcelFileDescriptor.AutoCloseInputStream(fd)
                }
            }
            audioStream?.channel?.let(reader)
        }.getOrNull()
    }
    return try {
        selectPlayerLyrics(
            sidecars = sidecars,
            readSidecar = { sidecar ->
                withContext(Dispatchers.IO) { runCatching { sidecar.inputStream().readLyricText() }.getOrNull() }
                    ?.let { it to !sidecar.extension.equals("ttml", ignoreCase = true) }
            },
            readTtml = { embedded(::readEmbeddedTtmlLyrics) },
            readOrdinary = { embedded(::readEmbeddedLyrics) },
            parse = ::parse,
        )
    } finally {
        audioStream?.let { stream ->
            withContext(NonCancellable + Dispatchers.IO) { runCatching { stream.close() } }
        }
    }
}
