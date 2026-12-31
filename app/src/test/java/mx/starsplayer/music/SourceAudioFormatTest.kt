package mx.starsplayer.music

import java.nio.ByteBuffer
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SourceAudioFormatTest {
    @get:Rule val temp = TemporaryFolder()
    private val cd = PlaybackAudioQuality.Lossless
    private val hi = PlaybackAudioQuality.HiResLossless

    private fun read(bytes: ByteArray): SourceAudioFormat? {
        // Extension is deliberately misleading; recognition must use content.
        val file = temp.newFile()
        file.writeBytes(bytes)
        return Files.newByteChannel(file.toPath()).use(::readSourceAudioFormat)
    }

    @Test fun flacReadsStreamInfoAcrossCommonLosslessSampleRates() {
        assertEquals(cd, read(flac(16, 44_100))?.quality)
        assertEquals(hi, read(flac(24, 96_000))?.quality)
        assertEquals(hi, read(flac(24, 192_000))?.quality)
        assertEquals(cd, read(flac(24, 48_000))?.quality)
        assertEquals(hi, read(flac(16, 96_000))?.quality)
        assertEquals(cd, read(flac(24, 44_100))?.quality)
        assertEquals(hi, read(flac(24, 88_200))?.quality)
        assertEquals(hi, read(flac(24, 176_400))?.quality)
        assertNull(read(flac(8, 44_100))?.quality)
    }

    @Test fun waveNeedsPcmAndHonorsValidBitsInsideExtensiblePcm() {
        assertEquals(cd, read(wave(1, 16, 44_100))?.quality)
        assertEquals(hi, read(wave(1, 24, 192_000))?.quality)
        assertNull(read(wave(3, 24, 96_000)))
        assertNull(read(wave(0x55, 16, 44_100)))
        val pcmExtension = bytes(22, 2, true) + bytes(24, 2, true) + ByteArray(4) +
            byteArrayOf(1, 0, 0, 0, 0, 0, 0x10, 0, 0x80.toByte(), 0, 0, 0xAA.toByte(), 0, 0x38, 0x9B.toByte(), 0x71)
        assertEquals(hi, read(wave(0xFFFE, 32, 96_000, pcmExtension))?.quality)
        val other = pcmExtension.copyOf().apply { this[8] = 3 }
        assertNull(read(wave(0xFFFE, 32, 96_000, other)))
    }

    @Test fun aiffReadsExtendedRateAndRejectsCompressedAifc() {
        assertEquals(cd, read(aiff(16, 44_100))?.quality)
        assertEquals(hi, read(aiff(24, 96_000, "sowt"))?.quality)
        assertEquals(hi, read(aiff(24, 192_000, "NONE"))?.quality)
        assertNull(read(aiff(24, 96_000, "ima4")))
    }

    @Test fun alacUsesTheMagicCookieRatherThanTheWrapperAndRejectsAac() {
        assertEquals(cd, read(mp4Alac(16, 44_100))?.quality)
        assertEquals(hi, read(mp4Alac(24, 96_000))?.quality)
        assertEquals(hi, read(mp4Alac(24, 192_000))?.quality)
        assertNull(read(mp4Alac(24, 96_000, "mp4a")))
        assertNull(read(mp4Alac(24, 96_000).dropLast(3).toByteArray()))
    }

    @Test fun realDsdHeadersCanQualifyWithoutUsingTheFilename() {
        val root = "DSD ".toByteArray() + bytes(28, 8, true) + ByteArray(16)
        val fmt = "fmt ".toByteArray() + bytes(52, 8, true) + bytes(1, 4, true) + bytes(0, 4, true) +
            bytes(2, 4, true) + bytes(2, 4, true) + bytes(5_644_800, 4, true) + bytes(8, 4, true) + ByteArray(16)
        assertEquals(hi, read(root + fmt)?.quality)
        assertNull(read(root + fmt.copyOf().apply { this[16] = 2 }))
        val group = "SND ".toByteArray() + chunk("FS  ", bytes(2_822_400, 4), 8) +
            chunk("CMPR", "DSD ".toByteArray(), 8)
        assertEquals(hi, read(chunk("FRM8", "DSD ".toByteArray() + chunk("PROP", group, 8), 8))?.quality)
    }

    @Test fun ignoresUnknownAndRejectsStructurallyIncompleteAudio() {
        assertNull(read("just a tagged track".toByteArray()))
        assertNull(read(flac(24, 96_000).copyOf(28)))
        assertNull(read(wave(1, 24, 192_000).copyOf(18)))
    }

    private fun bytes(n: Long, count: Int, little: Boolean = false): ByteArray =
        ByteArray(count) { i -> (n ushr ((if (little) i else count - i - 1) * 8)).toByte() }

    private fun flac(bits: Int, rate: Int): ByteArray {
        val packed = (rate.toLong() shl 44) or (1L shl 41) or ((bits - 1L) shl 36)
        return "fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) +
            ByteArray(10) + bytes(packed, 8) + ByteArray(16)
    }

    private fun chunk(tag: String, data: ByteArray, count: Int = 4, little: Boolean = false): ByteArray =
        tag.toByteArray() + bytes(data.size.toLong(), count, little) + data + ByteArray(data.size and 1)

    private fun wave(type: Int, bits: Int, rate: Int, extra: ByteArray = byteArrayOf()): ByteArray {
        val fmt = bytes(type.toLong(), 2, true) + bytes(2, 2, true) + bytes(rate.toLong(), 4, true) +
            bytes(rate.toLong() * 2 * (bits / 8), 4, true) + bytes(2L * (bits / 8), 2, true) +
            bytes(bits.toLong(), 2, true) + extra
        return chunk("RIFF", "WAVE".toByteArray() + chunk("JUNK", byteArrayOf(1), little = true) +
            chunk("fmt ", fmt, little = true) + chunk("data", ByteArray(32), little = true), little = true)
    }

    private fun aiff(bits: Int, rate: Int, compression: String? = null): ByteArray {
        val power = Integer.numberOfTrailingZeros(Integer.highestOneBit(rate))
        val extended = bytes((0x3FFF + power).toLong(), 2) + bytes(rate.toLong() shl (63 - power), 8)
        val fmt = bytes(2, 2) + bytes(42, 4) + bytes(bits.toLong(), 2) + extended +
            (compression?.toByteArray() ?: byteArrayOf())
        return chunk("FORM", (if (compression == null) "AIFF" else "AIFC").toByteArray() + chunk("COMM", fmt))
    }

    private fun atom(tag: String, data: ByteArray): ByteArray =
        bytes(data.size + 8L, 4) + tag.toByteArray() + data

    private fun mp4Alac(bits: Int, rate: Int, sampleEntry: String = "alac"): ByteArray {
        val config = ByteArray(24).apply {
            this[5] = bits.toByte()
            this[9] = 2
            ByteBuffer.wrap(this).putInt(20, rate)
        }
        val nested = atom("stsd", ByteArray(4) + bytes(1, 4) +
            atom(sampleEntry, ByteArray(28) + atom("alac", ByteArray(4) + config)))
        val moov = listOf("stbl", "minf", "mdia", "trak", "moov").fold(nested) { data, tag -> atom(tag, data) }
        return atom("ftyp", "M4A ".toByteArray()) + atom("mdat", ByteArray(128)) + moov
    }
}
