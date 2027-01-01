package mx.starsplayer.music

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.util.Locale
import java.time.LocalDate

internal const val MaxLyricsBytes = 2 * 1024 * 1024

/** Read only metadata bytes, never load or copy the audio payload. */
internal fun readEmbeddedLyrics(channel: SeekableByteChannel): String? = readEmbeddedText(channel, EmbeddedText.Lyrics)

/** Read only the explicitly named TTML metadata field, never ordinary lyrics. */
internal fun readEmbeddedTtmlLyrics(channel: SeekableByteChannel): String? = readEmbeddedText(channel, EmbeddedText.TtmlLyrics)

private val ttmlRootTag = Regex("<(?:[A-Za-z_][\\w.-]*:)?tt(?=[\\s>/])")

/** Resolve sources lazily, so a valid sidecar never opens the audio file and a
 * valid TTMLLYRICS tag never reads lower-priority ordinary lyrics. */
internal suspend fun <S, T> selectPlayerLyrics(
    sidecars: List<S>,
    readSidecar: suspend (S) -> Pair<String, Boolean>?,
    readTtml: suspend () -> String?,
    readOrdinary: suspend () -> String?,
    parse: suspend (String, Boolean) -> T?,
): T? {
    for (sidecar in sidecars) {
        val (text, allowPlain) = readSidecar(sidecar) ?: continue
        parse(text, allowPlain)?.let { return it }
    }
    readTtml()?.trim()?.removePrefix("\uFEFF")?.trimStart()?.let { text ->
        if (text.startsWith('<') && ttmlRootTag.containsMatchIn(text)) parse(text, false)?.let { return it }
    }
    return readOrdinary()?.let { parse(it, true) }
}

internal fun readEmbeddedCopyright(channel: SeekableByteChannel): String? =
    readEmbeddedText(channel, EmbeddedText.Copyright)?.trimMetadataText()?.take(1024)

internal fun readEmbeddedReleaseDate(channel: SeekableByteChannel): LocalDate? =
    parseAlbumReleaseDate(readEmbeddedText(channel, EmbeddedText.ReleaseDate))
        ?: parseAlbumReleaseDate(readEmbeddedText(channel, EmbeddedText.AlbumDate))

private val fullReleaseDate = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?=$|[Tt ])""")

internal fun parseAlbumReleaseDate(value: String?): LocalDate? {
    val (year, month, day) = fullReleaseDate.find(value?.trimMetadataText().orEmpty())?.destructured ?: return null
    return runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }
        .getOrNull()?.takeIf { it.year in 1000..9999 }
}

/** True only for explicit compilation metadata, including a MusicBrainz secondary release type. */
internal fun readEmbeddedCompilation(channel: SeekableByteChannel): Boolean =
    readEmbeddedText(channel, EmbeddedText.Compilation) == "1"

private val compilationFields = setOf("COMPILATION", "RELEASETYPE", "MUSICBRAINZ ALBUM TYPE", "MUSICBRAINZ_ALBUMTYPE")
private fun explicitCompilation(key: String, value: String): String? {
    val yes = if (key == "COMPILATION") isCompilationFlag(value)
        else value.split(';', ',', '\u0000', '/').any { it.trim().equals("compilation", true) }
    return "1".takeIf { yes }
}

private enum class EmbeddedText {
    Lyrics, TtmlLyrics, Copyright, ReleaseDate, AlbumDate, Compilation;
    val date get() = this == ReleaseDate || this == AlbumDate
    val lyrics get() = this == Lyrics || this == TtmlLyrics
}

private val releaseDateFields = setOf("RELEASETIME", "RELEASEDATE", "RELEASE DATE", "RELEASE TIME")
private val albumDateFields = setOf("DATE", "ORIGINALDATE", "ORIGINAL DATE")

private fun String.trimMetadataText(): String? =
    trim('\u0000', '\uFEFF', ' ', '\r', '\n', '\t').takeIf(String::isNotBlank)

private val copyrightFields = setOf("COPYRIGHT", "COPYRIGHT NOTICE", "PHONOGRAM", "PHONOGRAM COPYRIGHT")
private val ordinaryLyricFields = setOf("SYNCEDLYRICS", "SYNCED LYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")
private val ttmlLyricFields = setOf("TTMLLYRICS")

private fun readEmbeddedText(channel: SeekableByteChannel, field: EmbeddedText): String? {
    val input = TagInput(channel)
    val header = input.at(0, minOf(12L, input.length).toInt())
    return when {
        header.ascii(0, 3) == "ID3" -> {
            val offset = if (header.size >= 10) 10L + header.number(6, 4, bits = 7) +
                if (header[3].toInt() == 4 && header[5].toInt() and 0x10 != 0) 10L else 0L else 0L
            if (field.lyrics && offset in 10L..(input.length - 4) && input.at(offset, 4).ascii(0, 4) == "fLaC")
                flacLyrics(input, field, offset) ?: id3Lyrics(input, 0, offset, field)
            else id3Lyrics(input, 0, input.length, field)
        }
        header.ascii(0, 4) == "fLaC" -> flacLyrics(input, field)
        header.ascii(0, 4) == "OggS" -> oggLyrics(input, field)
        header.ascii(0, 4) == "RIFF" && header.ascii(8, 4) == "WAVE" -> waveLyrics(input, field)
        header.ascii(4, 4) in setOf("ftyp", "moov", "mdat", "free", "wide") -> mp4Lyrics(input, 0, input.length, 0, field)
        else -> null
    }
}

private class TagInput(private val channel: SeekableByteChannel) {
    val length = channel.size()
    fun at(offset: Long, count: Int): ByteArray {
        require(offset >= 0 && count in 0..MaxLyricsBytes && offset <= length - count)
        val buffer = ByteBuffer.allocate(count)
        channel.position(offset)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer) <= 0) error("Incomplete metadata")
        }
        return buffer.array()
    }
}

private fun ByteArray.ascii(start: Int, count: Int): String =
    if (start < 0 || start > size - count) "" else String(this, start, count, Charsets.ISO_8859_1)

private fun ByteArray.number(start: Int, count: Int, little: Boolean = false, bits: Int = 8): Long {
    require(start >= 0 && start <= size - count && count <= 8)
    var value = 0L
    for (i in 0 until count) {
        val b = this[start + if (little) count - i - 1 else i].toInt() and ((1 shl bits) - 1)
        value = (value shl bits) or b.toLong()
    }
    return value
}

private fun flacLyrics(input: TagInput, field: EmbeddedText, offset: Long = 0L): String? {
    var start = offset + 4L
    repeat(128) {
        if (start > input.length - 4) return null
        val header = input.at(start, 4)
        val flags = header[0].toInt() and 255
        val size = header.number(1, 3).toInt()
        start += 4
        if (size > input.length - start) return null
        if (flags and 127 == 4 && size <= MaxLyricsBytes) return vorbisLyrics(input.at(start, size), 0, field)
        start += size
        if (flags and 128 != 0) return null
    }
    return null
}

private fun vorbisLyrics(data: ByteArray, offset: Int, field: EmbeddedText): String? {
    var index = offset
    fun nextInt(): Int {
        val n = data.number(index, 4, little = true)
        index += 4
        require(n <= Int.MAX_VALUE)
        return n.toInt()
    }
    val vendorBytes = nextInt()
    if (vendorBytes > data.size - index) return null
    index += vendorBytes
    val count = nextInt()
    val fields = mutableMapOf<String, String>()
    val keys = when (field) {
        EmbeddedText.Lyrics -> ordinaryLyricFields
        EmbeddedText.TtmlLyrics -> ttmlLyricFields
        EmbeddedText.Copyright -> copyrightFields
        EmbeddedText.ReleaseDate -> releaseDateFields
        EmbeddedText.AlbumDate -> albumDateFields
        EmbeddedText.Compilation -> compilationFields
    }
    repeat(minOf(count, 4096)) {
        if (index > data.size - 4) return@repeat
        val size = nextInt()
        if (size > data.size - index) return null
        val entry = String(data, index, size, Charsets.UTF_8)
        val key = entry.substringBefore('=').uppercase(Locale.ROOT)
        if (key in keys && '=' in entry) {
            val value = entry.substringAfter('=').trim()
            if (field == EmbeddedText.Compilation) {
                explicitCompilation(key, value)?.let { return it }
            } else if (value.isNotBlank()) fields.putIfAbsent(key, value)
        }
        index += size
    }
    return keys.firstNotNullOfOrNull { key -> fields[key]?.takeIf { !field.date || parseAlbumReleaseDate(it) != null } }
}

private fun oggLyrics(input: TagInput, field: EmbeddedText): String? {
    var start = 0L
    val packet = ByteArrayOutputStream()
    var serial: Long? = null
    repeat(128) {
        if (start > input.length - 27) return null
        val head = input.at(start, 27)
        if (head.ascii(0, 4) != "OggS") return null
        val pageSerial = head.number(14, 4, little = true)
        if (serial == null) serial = pageSerial
        val segments = input.at(start + 27, head[26].toInt() and 255)
        start += 27L + segments.size
        if (pageSerial != serial) {
            start += segments.sumOf { it.toInt() and 255 }
            return@repeat
        }
        for (part in segments) {
            val size = part.toInt() and 255
            if (packet.size() + size > MaxLyricsBytes) return null
            packet.write(input.at(start, size))
            start += size
            if (size < 255) {
                val data = packet.toByteArray()
                packet.reset()
                when {
                    data.ascii(0, 8) == "OpusTags" -> return vorbisLyrics(data, 8, field)
                    data.ascii(0, 7) == "\u0003vorbis" -> return vorbisLyrics(data, 7, field)
                }
            }
        }
    }
    return null
}

private fun mp4Lyrics(input: TagInput, start: Long, end: Long, depth: Int, field: EmbeddedText, textData: Boolean = false): String? {
    if (depth > 8) return null
    var pos = start
    repeat(4096) {
        if (pos > end - 8) return null
        val head = input.at(pos, 8)
        val kind = head.ascii(4, 4)
        val shortSize = head.number(0, 4)
        val headerSize = if (shortSize == 1L) 16 else 8
        val size = when (shortSize) {
            0L -> end - pos
            1L -> if (pos <= end - 16) input.at(pos + 8, 8).number(0, 8) else return null
            else -> shortSize
        }
        if (size < headerSize || size > end - pos) return null
        val payload = pos + headerSize
        val next = pos + size
        val value = when (kind) {
            "moov", "udta", "ilst" -> mp4Lyrics(input, payload, next, depth + 1, field)
            "meta" -> mp4Lyrics(input, payload + 4, next, depth + 1, field)
            "\u00a9lyr" -> if (field == EmbeddedText.Lyrics) mp4Lyrics(input, payload, next, depth + 1, field, true) else null
            "\u00a9day" -> if (field == EmbeddedText.AlbumDate) mp4Lyrics(input, payload, next, depth + 1, field, true) else null
            "cpil" -> if (field == EmbeddedText.Compilation) mp4Lyrics(input, payload, next, depth + 1, field, true) else null
            "----" -> if (field.date || field.lyrics || field == EmbeddedText.Compilation) mp4FreeformDate(input, payload, next, field) else null
            "cprt", "\u00a9cpy" -> if (field == EmbeddedText.Copyright) {
                val size = (next - payload).toInt()
                mp4Lyrics(input, payload, next, depth + 1, field, true) ?: if (size in 7..4096 && kind == "cprt" &&
                    input.at(payload, 4).number(0, 4) == 0L) {
                    val raw = input.at(payload + 6, size - 6)
                    String(raw, if (raw.size >= 2 && raw.number(0, 2) == 0xfeffL) Charsets.UTF_16 else Charsets.UTF_8)
                        .trimMetadataText()
                } else null
            } else null
            "data" -> if (textData && next - payload in 9..MaxLyricsBytes.toLong()) {
                val flags = input.at(payload, 8).number(0, 4) and 0xffffff
                val bytes = input.at(payload + 8, (next - payload - 8).toInt())
                if (field == EmbeddedText.Compilation) {
                    "1".takeIf { bytes.size in 1..8 && bytes.number(0, bytes.size) == 1L }
                } else String(bytes, if (flags == 2L) Charsets.UTF_16BE else Charsets.UTF_8)
                    .trim('\u0000', '\uFEFF', ' ', '\r', '\n', '\t').takeIf(String::isNotBlank)
            } else null
            else -> null
        }
        if (value != null && (!field.date || parseAlbumReleaseDate(value) != null)) return value
        pos = next
    }
    return null
}

private fun mp4FreeformDate(input: TagInput, start: Long, end: Long, field: EmbeddedText): String? {
    val keys = when (field) {
        EmbeddedText.Lyrics -> ordinaryLyricFields
        EmbeddedText.TtmlLyrics -> ttmlLyricFields
        EmbeddedText.ReleaseDate -> releaseDateFields
        EmbeddedText.Compilation -> compilationFields
        else -> albumDateFields
    }
    fun matched(key: String?, value: String?): String? {
        if (key == null || value == null || key !in keys) return null
        return if (field == EmbeddedText.Compilation) explicitCompilation(key, value) else value
    }
    var key: String? = null
    var value: String? = null
    var pos = start
    repeat(32) {
        if (pos > end - 8) return matched(key, value)
        val head = input.at(pos, 8)
        val size = head.number(0, 4)
        if (size < 8 || size > end - pos) return null
        when (head.ascii(4, 4)) {
            "name" -> if (size in 13..256) {
                key = String(input.at(pos + 12, (size - 12).toInt()), Charsets.UTF_8)
                    .trimMetadataText()?.uppercase(Locale.ROOT)
            }
            "data" -> if (size in 17..(if (field.lyrics) MaxLyricsBytes.toLong() + 16 else 1024L)) {
                val type = input.at(pos + 8, 4).number(0, 4) and 0xffffff
                value = String(input.at(pos + 16, (size - 16).toInt()),
                    if (type == 2L) Charsets.UTF_16BE else Charsets.UTF_8).trimMetadataText()
            }
        }
        pos += size
    }
    return matched(key, value)
}

private fun waveLyrics(input: TagInput, field: EmbeddedText): String? {
    var pos = 12L
    repeat(256) {
        if (pos > input.length - 8) return null
        val head = input.at(pos, 8)
        val size = head.number(4, 4, little = true)
        val start = pos + 8
        if (size > input.length - start) return null
        if (head.ascii(0, 4).equals("id3 ", ignoreCase = true)) {
            id3Lyrics(input, start, start + size, field)?.let { return it }
        }
        if (field == EmbeddedText.Copyright && head.ascii(0, 4) == "LIST" && size >= 4 && input.at(start, 4).ascii(0, 4) == "INFO") {
            var field = start + 4L
            val end = start + size
            repeat(256) {
                if (field > end - 8) return@repeat
                val sub = input.at(field, 8)
                val count = sub.number(4, 4, little = true)
                if (count > end - field - 8) return null
                if (sub.ascii(0, 4) == "ICOP" && count in 1..4096) {
                    String(input.at(field + 8, count.toInt()), Charsets.UTF_8).trimMetadataText()?.let { return it }
                }
                field += 8 + count + (count and 1)
            }
        }
        pos = start + size + (size and 1)
    }
    return null
}

private fun removeUnsync(input: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(input.size)
    var i = 0
    while (i < input.size) {
        val value = input[i++].toInt() and 255
        out.write(value)
        if (value == 255 && i < input.size && input[i].toInt() == 0) i++
    }
    return out.toByteArray()
}

private fun id3Lyrics(input: TagInput, start: Long, end: Long, field: EmbeddedText): String? {
    if (end - start < 10) return null
    val header = input.at(start, 10)
    val version = header.number(3, 1).toInt()
    val flags = header.number(5, 1).toInt()
    val size = header.number(6, 4, bits = 7).toInt()
    if (header.ascii(0, 3) != "ID3" || version !in 2..4 || size !in 1..MaxLyricsBytes || size > end - start - 10) return null
    if (version == 2 && flags and 64 != 0) return null
    val bytes = input.at(start + 10, size)
    val tag = if (version < 4 && flags and 128 != 0) removeUnsync(bytes) else bytes
    var pos = if (version >= 3 && flags and 64 != 0) {
        val extended = tag.number(0, 4, bits = if (version == 4) 7 else 8)
        if (extended > tag.size) return null
        extended.toInt() + if (version == 3) 4 else 0
    } else 0
    val headerSize = if (version == 2) 6 else 10
    val nameSize = if (version == 2) 3 else 4
    var plain: String? = null
    while (pos <= tag.size - headerSize) {
        val name = tag.ascii(pos, nameSize)
        if (!name.all { it in 'A'..'Z' || it in '0'..'9' }) break
        val frameSize = tag.number(pos + nameSize, if (version == 2) 3 else 4, bits = if (version == 4) 7 else 8)
        val format = if (version >= 3) tag.number(pos + 9, 1).toInt() else 0
        val payload = pos + headerSize
        if (frameSize <= 0 || frameSize > tag.size - payload) break
        val next = payload + frameSize.toInt()
        val blockedFlags = if (version == 4) 0x4D else 0xE0
        val matches = when (field) {
            EmbeddedText.Copyright -> name in setOf("TCOP", "TCR", "TXXX", "TXX")
            EmbeddedText.Lyrics -> name in setOf("ULT", "USLT", "SLT", "SYLT", "TXXX", "TXX")
            EmbeddedText.TtmlLyrics -> name in setOf("TXXX", "TXX")
            EmbeddedText.ReleaseDate -> name in setOf("TDRL", "TXXX", "TXX")
            EmbeddedText.AlbumDate -> name in setOf("TDOR", "TXXX", "TXX")
            EmbeddedText.Compilation -> name in setOf("TCMP", "TCP", "TXXX", "TXX")
        }
        if (format and blockedFlags == 0 && matches) {
            val slice = tag.copyOfRange(payload, next)
            val frame = if (version == 4 && (format and 2 != 0 || flags and 128 != 0)) removeUnsync(slice) else slice
            val customText = name == "TXXX" || name == "TXX"
            if ((field != EmbeddedText.Lyrics || customText) && frame.isNotEmpty()) {
                val charset = when (frame[0].toInt()) {
                    0 -> Charsets.ISO_8859_1
                    1 -> Charsets.UTF_16
                    2 -> Charsets.UTF_16BE
                    3 -> Charsets.UTF_8
                    else -> null
                }
                charset?.let {
                    val decoded = String(frame, 1, frame.size - 1, it)
                    val keys = when (field) {
                        EmbeddedText.Lyrics -> ordinaryLyricFields
                        EmbeddedText.TtmlLyrics -> ttmlLyricFields
                        EmbeddedText.ReleaseDate -> releaseDateFields
                        EmbeddedText.AlbumDate -> albumDateFields
                        EmbeddedText.Compilation -> compilationFields
                        else -> copyrightFields
                    }
                    if (field == EmbeddedText.Compilation) {
                        val custom = name == "TXXX" || name == "TXX"
                        val key = if (custom) decoded.substringBefore('\u0000').trim().uppercase(Locale.ROOT) else "COMPILATION"
                        val raw = if (custom) decoded.substringAfter('\u0000', "") else decoded
                        if (key in compilationFields) explicitCompilation(key, raw.trimMetadataText().orEmpty())?.let { return it }
                    }
                    val value = if (name == "TXXX" || name == "TXX") {
                        if (decoded.substringBefore('\u0000').trim().uppercase(Locale.ROOT) in keys) {
                            decoded.substringAfter('\u0000', "").trimMetadataText()
                        } else null
                    } else decoded.trimMetadataText()
                    if (field == EmbeddedText.Lyrics) {
                        if (plain == null) plain = value
                    } else if (field != EmbeddedText.Compilation && value != null && (!field.date || parseAlbumReleaseDate(value) != null)) return value
                }
            } else if (name == "SLT" || name == "SYLT") {
                id3Text(frame, timed = true)?.let { return it }
            } else if (field == EmbeddedText.Lyrics && plain == null) plain = id3Text(frame, timed = false)
        }
        pos = next
    }
    return plain
}

private fun id3Text(frame: ByteArray, timed: Boolean): String? {
    if (frame.size < if (timed) 8 else 5) return null
    val encoding = frame.number(0, 1).toInt()
    val charset = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> return null
    }
    val unit = if (encoding == 1 || encoding == 2) 2 else 1
    fun terminator(from: Int): Int {
        var i = from
        while (i <= frame.size - unit) {
            if (frame[i] == 0.toByte() && (unit == 1 || frame[i + 1] == 0.toByte())) return i
            i += unit
        }
        return frame.size
    }
    val descriptionStart = if (timed) 6 else 4
    var pos = terminator(descriptionStart) + unit
    if (pos >= frame.size) return null
    if (!timed) return String(frame, pos, frame.size - pos, charset).trim('\u0000', '\uFEFF', ' ', '\r', '\n', '\t').takeIf(String::isNotBlank)
    if (frame[4].toInt() != 2) return null // MPEG-frame timestamps need codec timing.
    return buildString {
        while (pos < frame.size) {
            val stop = terminator(pos)
            val timestamp = stop + unit
            if (timestamp > frame.size - 4) break
            val ms = frame.number(timestamp, 4)
            val text = String(frame, pos, stop - pos, charset).trim()
            if (text.isNotEmpty()) append(String.format(Locale.ROOT, "[%02d:%02d.%03d]%s\n", ms / 60_000, ms / 1000 % 60, ms % 1000, text))
            pos = timestamp + 4
        }
    }.takeIf(String::isNotBlank)
}

