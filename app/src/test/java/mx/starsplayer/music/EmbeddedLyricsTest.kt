package mx.starsplayer.music

import androidx.compose.ui.unit.TextUnit
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EmbeddedLyricsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun readsMp3UnsynchronizedLyrics() {
        val payload = byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(0) + "line one\nline two".toByteArray()
        val frame = "USLT".toByteArray() + number(payload.size) + byteArrayOf(0, 0) + payload
        val tag = "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, frame.size.toByte()) + frame
        assertEquals("line one\nline two", read(tag))
    }

    @Test fun readsFlacTimedCommentBeforePlainComment() {
        val comment = comments("LYRICS=plain", "SYNCEDLYRICS=[00:00.50]synchronized")
        val metadata = byteArrayOf(0x84.toByte()) + number(comment.size).copyOfRange(1, 4) + comment
        assertEquals("[00:00.50]synchronized", read("fLaC".toByteArray() + metadata))
    }

    @Test fun readsMp4LyricsWithoutReadingAudioData() {
        val text = "embedded"
        val data = atom("data", number(1) + number(0) + text.toByteArray())
        val item = atom("\u00a9lyr", data)
        val table = atom("moov", atom("udta", atom("meta", number(0) + atom("ilst", item))))
        assertEquals(text, read(atom("ftyp", "M4A ".toByteArray()) + atom("mdat", ByteArray(300)) + table))
        assertNull(read(atom("ftyp", "M4A ".toByteArray()) + atom("moov", atom("ilst", atom("abcd", data)))))
    }

    @Test fun readsOpusCommentPacket() {
        val payload = "OpusTags".toByteArray() + comments("LYRICS=hello")
        val head = ByteArray(27).apply { "OggS".toByteArray().copyInto(this); this[26] = 1 }
        assertEquals("hello", read(head + byteArrayOf(payload.size.toByte()) + payload))
    }

    private val syntheticTtml = "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><p begin=\"1s\" end=\"2s\">Sample</p></body></tt>"
    private val syntheticLrc = "[00:01.00]Ordinary sample"

    @Test fun flacAndOpusKeepTtmlAndOrdinaryLyricsIndependent() {
        val comment = comments("LYRICS=$syntheticLrc", "ttmllyrics=$syntheticTtml")
        val metadata = byteArrayOf(0x84.toByte()) + number(comment.size).copyOfRange(1, 4) + comment
        val flac = "fLaC".toByteArray() + metadata
        assertEquals(syntheticTtml, readTtml(flac))
        assertEquals(syntheticLrc, read(flac))
        val opusPacket = "OpusTags".toByteArray() + comment
        val head = ByteArray(27).apply { "OggS".toByteArray().copyInto(this); this[26] = 1 }
        val opus = head + byteArrayOf(opusPacket.size.toByte()) + opusPacket
        assertEquals(syntheticTtml, readTtml(opus))
        assertEquals(syntheticLrc, read(opus))
        val plainOnly = comments("LYRICS=$syntheticLrc")
        assertNull(readTtml("fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + number(plainOnly.size).copyOfRange(1, 4) + plainOnly))
    }

    private fun id3Custom(key: String, value: String): ByteArray {
        val payload = byteArrayOf(3) + "$key\u0000$value".toByteArray()
        return "TXXX".toByteArray() + number(payload.size) + byteArrayOf(0, 0) + payload
    }

    private fun id3Tag(vararg frames: ByteArray): ByteArray {
        val payload = frames.fold(ByteArray(0)) { bytes, frame -> bytes + frame }
        val syncSafeSize = ByteArray(4) { i -> ((payload.size ushr ((3-i)*7)) and 0x7f).toByte() }
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncSafeSize + payload
    }

    @Test fun id3NamedFieldsAndWaveId3StayDistinct() {
        val tag = id3Tag(id3Custom("LYRICS", syntheticLrc), id3Custom("TTMLLYRICS", syntheticTtml))
        assertEquals(syntheticTtml, readTtml(tag))
        assertEquals(syntheticLrc, read(tag))
        val chunk = "id3 ".toByteArray() + number(tag.size, true) + tag + ByteArray(tag.size and 1)
        val riff = "RIFF".toByteArray() + number(4 + chunk.size, true) + "WAVE".toByteArray() + chunk
        assertEquals(syntheticTtml, readTtml(riff))
        assertEquals(syntheticLrc, read(riff))
        assertNull(readTtml(id3Tag(id3Custom("DESCRIPTION", syntheticTtml), id3Custom("LYRICS", syntheticLrc))))
    }

    @Test fun mp4FreeformTtmlSupportsFullDocumentAndDoesNotReplaceOrdinaryLyrics() {
        fun freeform(name: String, value: String) = atom("----",
            atom("mean", number(0) + "com.apple.iTunes".toByteArray()) +
                atom("name", number(0) + name.toByteArray()) + atom("data", number(1) + number(0) + value.toByteArray()))
        val fullTtml = syntheticTtml.replace("Sample", "s".repeat(4000))
        val ordinary = atom("\u00a9lyr", atom("data", number(1) + number(0) + syntheticLrc.toByteArray()))
        val table = atom("moov", atom("ilst", ordinary + freeform("TTMLLYRICS", fullTtml)))
        assertEquals(fullTtml, readTtml(table))
        assertEquals(syntheticLrc, read(table))
        assertEquals(syntheticLrc, read(atom("moov", atom("ilst", freeform("LYRICS", syntheticLrc)))))
        assertNull(readTtml(atom("moov", atom("ilst", freeform("LYRICS", fullTtml)))))
    }

    @Test fun readsOnlyRealCopyrightFieldsFromFlacAndMp3() {
        val raw = "\u2117 2019 label"
        val comment = comments("LYRICS=not a copyright", "COPYRIGHT=$raw")
        val metadata = byteArrayOf(0x84.toByte()) + number(comment.size).copyOfRange(1, 4) + comment
        assertEquals(raw, read("fLaC".toByteArray() + metadata, copyright = true))
        val payload = byteArrayOf(3) + raw.toByteArray() + byteArrayOf(0)
        val frame = "TCOP".toByteArray() + number(payload.size) + byteArrayOf(0, 0) + payload
        val tag = "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, frame.size.toByte()) + frame
        assertEquals(raw, read(tag, copyright = true))
        assertNull(read(tag))
    }

    @Test fun readsMp4CopyrightAndIgnoresLyrics() {
        val raw = "2019 rights holder"
        val data = atom("data", number(1) + number(0) + raw.toByteArray())
        val table = atom("moov", atom("ilst", atom("cprt", data)))
        assertEquals(raw, read(table, copyright = true))
        assertNull(read(atom("moov", atom("ilst", atom("\u00a9lyr", data))), copyright = true))
    }

    @Test fun releaseTimeInItunesFreeformWinsOverGenericYear() {
        val yearOnly = atom("\u00a9day", atom("data", number(1) + number(0) + "2019".toByteArray()))
        val releaseTime = atom("----", atom("mean", number(0) + "com.apple.iTunes".toByteArray()) +
            atom("name", number(0) + "RELEASETIME".toByteArray()) +
            atom("data", number(1) + number(0) + "2019-05-16".toByteArray()))
        val file = tmp.newFile()
        file.writeBytes(atom("moov", atom("udta", atom("meta", number(0) + atom("ilst", yearOnly + releaseTime)))))
        assertEquals(LocalDate.of(2019, 5, 16), Files.newByteChannel(file.toPath()).use(::readEmbeddedReleaseDate))
        file.writeBytes(atom("moov", atom("ilst", yearOnly)))
        assertNull(Files.newByteChannel(file.toPath()).use(::readEmbeddedReleaseDate))
        assertEquals(LocalDate.of(2024, 2, 29), parseAlbumReleaseDate("2024-02-29T17:00:00Z"))
        assertNull(parseAlbumReleaseDate("2023-02-29"))
        assertNull(parseAlbumReleaseDate("2024-02"))
    }

    @Test fun albumDatesUseTabularDigitsWithoutChangingLocalizedText() {
        val formatted = "2019年5月16日"
        val rendered = albumTimeText(formatted)
        assertEquals("2019\u200a年\u200a5\u200a月\u200a16\u200a日", rendered.text)
        assertEquals(formatted, rendered.text.replace("\u200a", ""))
        assertEquals(listOf("2019", "5", "16"), rendered.spanStyles.map { rendered.text.substring(it.start, it.end) })
        assertEquals("1\u200a首歌，5\u200a分钟", albumTimeText("1首歌，5分钟").text)
        assertEquals("℗ 2019 Rights Holder", albumTimeText("℗ 2019 Rights Holder").text)
        assertEquals(listOf("tnum", "tnum", "tnum"), rendered.spanStyles.map { it.item.fontFeatureSettings })
        assertEquals(List(3) { TextUnit.Unspecified }, rendered.spanStyles.map { it.item.letterSpacing })
        assertEquals(emptyList<Any>(), albumTimeText("无损").spanStyles)
    }

    @Test fun readsExplicitCompilationInMp4FlacAndId3() {
        fun taggedMp4(value: Int) = atom("moov", atom("ilst", atom("cpil",
            atom("data", number(21) + number(0) + byteArrayOf(value.toByte())))))
        fun flac(vararg fields: String): ByteArray {
            val comment = comments(*fields)
            return "fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + number(comment.size).copyOfRange(1, 4) + comment
        }
        fun id3(name: String, text: String): ByteArray {
            val body = byteArrayOf(3) + text.toByteArray()
            val frame = name.toByteArray() + number(body.size) + byteArrayOf(0, 0) + body
            return "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, frame.size.toByte()) + frame
        }
        fun explicit(bytes: ByteArray): Boolean {
            val file = tmp.newFile()
            file.writeBytes(bytes)
            return Files.newByteChannel(file.toPath()).use(::readEmbeddedCompilation)
        }
        org.junit.Assert.assertTrue(explicit(taggedMp4(1)))
        org.junit.Assert.assertFalse(explicit(taggedMp4(0)))
        org.junit.Assert.assertTrue(explicit(flac("COMPILATION=1")))
        org.junit.Assert.assertTrue(explicit(flac("COMPILATION=0", "RELEASETYPE=album;compilation")))
        org.junit.Assert.assertFalse(explicit(flac("COMPILATION=0", "ARTIST=Various Artists")))
        org.junit.Assert.assertTrue(explicit(id3("TCMP", "1")))
        org.junit.Assert.assertTrue(explicit(id3("TXXX", "MusicBrainz Album Type\u0000album;compilation")))
        org.junit.Assert.assertFalse(explicit(id3("TCMP", "0")))
        org.junit.Assert.assertFalse(explicit(id3("TXXX", "DESCRIPTION\u0000compilation")))
        val freeform = atom("----", atom("mean", number(0) + "com.apple.iTunes".toByteArray()) +
            atom("name", number(0) + "MusicBrainz Album Type".toByteArray()) +
            atom("data", number(1) + number(0) + "album;compilation".toByteArray()))
        org.junit.Assert.assertTrue(explicit(atom("moov", atom("ilst", freeform))))
    }

    private fun read(bytes: ByteArray, copyright: Boolean = false): String? {
        val file = tmp.newFile()
        file.writeBytes(bytes)
        return Files.newByteChannel(file.toPath()).use { if (copyright) readEmbeddedCopyright(it) else readEmbeddedLyrics(it) }
    }

    private fun readTtml(bytes: ByteArray): String? {
        val file = tmp.newFile()
        file.writeBytes(bytes)
        return Files.newByteChannel(file.toPath()).use(::readEmbeddedTtmlLyrics)
    }

    private fun number(n: Int, little: Boolean = false): ByteArray =
        ByteBuffer.allocate(4).order(if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN).putInt(n).array()

    private fun atom(name: String, bytes: ByteArray) =
        number(8 + bytes.size) + name.toByteArray(Charsets.ISO_8859_1) + bytes

    private fun comments(vararg fields: String): ByteArray =
        fields.fold(number(0, true) + number(fields.size, true)) { out, field ->
            val b = field.toByteArray()
            out + number(b.size, true) + b
        }
}
