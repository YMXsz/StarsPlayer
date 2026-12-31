package mx.starsplayer.music

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import kotlin.math.roundToInt

internal enum class PlaybackAudioQuality { Lossless, HiResLossless }
internal enum class PlaybackCodec(val label: String) { Flac("FLAC"), Alac("ALAC"), Pcm("PCM"), Dsd("DSD"), Dst("DST") }
internal data class SourceAudioFormat(val codec: PlaybackCodec, val bits: Int, val sampleRate: Int) {
    val quality: PlaybackAudioQuality?
        get() = when {
            codec == PlaybackCodec.Dsd || codec == PlaybackCodec.Dst ->
                if (sampleRate in dsdRates && bits == 1) PlaybackAudioQuality.HiResLossless else null
            bits in 16..32 && sampleRate in 44_100..48_000 -> PlaybackAudioQuality.Lossless
            bits in 16..32 && sampleRate in 48_001..384_000 -> PlaybackAudioQuality.HiResLossless
            else -> null
        }
}

private val dsdRates = setOf(2_822_400, 5_644_800, 11_289_600, 22_579_200, 3_072_000, 6_144_000, 12_288_000, 24_576_000)
private val pcmSubformat = byteArrayOf(1, 0, 0, 0, 0, 0, 0x10, 0, 0x80.toByte(), 0, 0, 0xAA.toByte(), 0, 0x38, 0x9B.toByte(), 0x71)
private val mp4ContainerPath = setOf("moov", "trak", "mdia", "minf", "stbl")
private val aiffPcmTypes = setOf("NONE", "sowt", "twos", "in24", "in32")

/** Read source headers rather than a decoder's output PCM format or the file extension. */
internal fun readSourceAudioFormat(channel: SeekableByteChannel): SourceAudioFormat? {
    val input = AudioHeaderInput(channel)
    val signature = input.read(0, 12) ?: return null
    return when {
        signature.tag(0) == "fLaC" -> readFlacAudio(input, 0)
        signature.tag(0).startsWith("ID3") -> {
            val length = (6..9).fold(0L) { acc, i -> (acc shl 7) or (signature[i].toLong() and 127L) }
            val footer = if (signature[5].toInt() and 0x10 != 0) 10 else 0
            readFlacAudio(input, 10 + length + footer)
        }
        signature.tag(0) in setOf("RIFF", "RF64") && signature.tag(8) == "WAVE" ->
            readWaveAudio(input, signature)
        signature.tag(0) == "FORM" && signature.tag(8) in setOf("AIFF", "AIFC") ->
            readAiffAudio(input, signature)
        signature.tag(0) == "DSD " -> readDsfAudio(input)
        signature.tag(0) == "FRM8" -> readDffAudio(input)
        signature.tag(4) in setOf("ftyp", "moov", "mdat", "free", "wide", "skip") ->
            readAlacAudio(input, 0, input.size, 0)
        else -> null
    }
}

private class AudioHeaderInput(private val channel: SeekableByteChannel) {
    val size = channel.size()
    private var budget = 1_024
    fun read(offset: Long, count: Int): ByteArray? {
        if (offset < 0 || count < 0 || count > size || offset > size - count || budget-- <= 0) return null
        val buffer = ByteBuffer.allocate(count)
        channel.position(offset)
        while (buffer.hasRemaining()) if (channel.read(buffer) <= 0) return null
        return buffer.array()
    }
}

private fun ByteArray.tag(i: Int) = String(this, i, 4, Charsets.US_ASCII)
private fun ByteArray.u(i: Int, count: Int, little: Boolean = false): Long {
    var value = 0L
    for (n in 0 until count) {
        val at = if (little) i + count - n - 1 else i + n
        value = (value shl 8) or (this[at].toLong() and 255)
    }
    return value
}
private fun ByteArray.byte(i: Int) = this[i].toInt() and 255

private fun readFlacAudio(input: AudioHeaderInput, offset: Long): SourceAudioFormat? {
    val h = input.read(offset, 42) ?: return null
    if (h.tag(0) != "fLaC" || h.byte(4) and 127 != 0 || h.u(5, 3) != 34L) return null
    val packed = h.u(18, 8)
    val rate = ((packed ushr 44) and 0xFFFFF).toInt()
    val bits = ((packed ushr 36) and 31).toInt() + 1
    return SourceAudioFormat(PlaybackCodec.Flac, bits, rate)
}

private data class AudioChunk(val type: String, val start: Long, val end: Long)

private fun audioChunks(
    input: AudioHeaderInput, from: Long, end: Long, sizeBytes: Int, little: Boolean,
): Sequence<AudioChunk> = sequence {
    var pos = from
    val header = sizeBytes + 4
    while (pos >= 0 && pos <= end - header) {
        val h = input.read(pos, header) ?: break
        val size = h.u(4, sizeBytes, little)
        val start = pos + header
        if (size < 0 || size > end - start) break
        val next = start + size
        yield(AudioChunk(h.tag(0), start, next))
        if (next == Long.MAX_VALUE) break
        pos = next + (size and 1L)
    }
}

private fun readWaveAudio(input: AudioHeaderInput, signature: ByteArray): SourceAudioFormat? {
    val end = if (signature.tag(0) == "RF64") input.size else minOf(input.size, signature.u(4, 4, true) + 8)
    val fmt = audioChunks(input, 12, end, 4, true).firstOrNull { it.type == "fmt " } ?: return null
    if (fmt.end - fmt.start < 16) return null
    val h = input.read(fmt.start, 16) ?: return null
    val encoding = h.u(0, 2, true).toInt()
    val storedBits = h.u(14, 2, true).toInt()
    val bits = when (encoding) {
        1 -> storedBits
        0xFFFE -> {
            if (fmt.end - fmt.start < 40) return null
            val extra = input.read(fmt.start + 16, 24) ?: return null
            if (extra.u(0, 2, true) < 22 || !extra.copyOfRange(8, 24).contentEquals(pcmSubformat)) return null
            extra.u(2, 2, true).toInt().takeIf { it in 1..storedBits } ?: return null
        }
        else -> return null
    }
    val rate = h.u(4, 4, true).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt() ?: return null
    return SourceAudioFormat(PlaybackCodec.Pcm, bits, rate)
}

private fun readAiffAudio(input: AudioHeaderInput, signature: ByteArray): SourceAudioFormat? {
    val end = minOf(input.size, signature.u(4, 4) + 8)
    val common = audioChunks(input, 12, end, 4, false).firstOrNull { it.type == "COMM" } ?: return null
    val aifc = signature.tag(8) == "AIFC"
    val count = if (aifc) 22 else 18
    if (common.end - common.start < count) return null
    val h = input.read(common.start, count) ?: return null
    if (aifc && h.tag(18) !in aiffPcmTypes) return null
    val exponent = h.u(8, 2).toInt()
    val hi = h.u(10, 4)
    if (exponent !in 0x3FFF..0x401F || hi < 0x80000000L) return null
    val significand = hi / 2_147_483_648.0 + h.u(14, 4) / 9_223_372_036_854_775_808.0
    val rate = Math.scalb(significand, exponent - 0x3FFF)
    if (rate > Int.MAX_VALUE || rate != rate.roundToInt().toDouble()) return null
    return SourceAudioFormat(PlaybackCodec.Pcm, h.u(6, 2).toInt(), rate.toInt())
}

private fun isoAudioBoxes(input: AudioHeaderInput, from: Long, end: Long): Sequence<AudioChunk> = sequence {
    var pos = from
    while (pos >= 0 && pos <= end - 8) {
        val h = input.read(pos, 8) ?: break
        val shortSize = h.u(0, 4)
        val header = if (shortSize == 1L) 16 else 8
        if (pos > end - header) break
        val size = when (shortSize) {
            0L -> end - pos
            1L -> input.read(pos + 8, 8)?.u(0, 8) ?: break
            else -> shortSize
        }
        if (size < header || size > end - pos) break
        yield(AudioChunk(h.tag(4), pos + header, pos + size))
        pos += size
    }
}

private fun readAlacAudio(input: AudioHeaderInput, from: Long, end: Long, level: Int): SourceAudioFormat? {
    if (level > 5) return null
    for (box in isoAudioBoxes(input, from, end)) {
        if (box.type in mp4ContainerPath) {
            readAlacAudio(input, box.start, box.end, level + 1)?.let { return it }
        } else if (box.type == "stsd" && level == 5 && box.end - box.start >= 8) {
            val header = input.read(box.start, 8) ?: continue
            val entries = header.u(4, 4).coerceAtMost(128).toInt()
            for (entry in isoAudioBoxes(input, box.start + 8, box.end).take(entries)) {
                if (entry.type != "alac" || entry.end - entry.start < 28) continue
                val v = input.read(entry.start + 8, 2)?.u(0, 2) ?: continue
                val fields = when (v) {
                    0L -> 28
                    1L -> 44
                    2L -> 64
                    else -> continue
                }
                if (entry.end - entry.start < fields) continue
                val children = isoAudioBoxes(input, entry.start + fields, entry.end)
                val configs = children.flatMap { leaf ->
                    if (leaf.type == "wave") isoAudioBoxes(input, leaf.start, leaf.end) else sequenceOf(leaf)
                }
                for (atom in configs) {
                    if (atom.type != "alac" || atom.end - atom.start < 28) continue
                    val config = input.read(atom.start + 4, 24) ?: continue
                    if (config.byte(4) != 0 || config.byte(9) !in 1..8) continue
                    val rate = config.u(20, 4).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt() ?: continue
                    return SourceAudioFormat(PlaybackCodec.Alac, config.byte(5), rate)
                }
            }
        }
    }
    return null
}

private fun readDsfAudio(input: AudioHeaderInput): SourceAudioFormat? {
    val root = input.read(0, 28) ?: return null
    val start = root.u(4, 8, true)
    if (start != 28L) return null
    val fmt = input.read(start, 52) ?: return null
    if (fmt.tag(0) != "fmt " || fmt.u(4, 8, true) < 52 || fmt.u(16, 4, true) != 0L ||
        fmt.u(24, 4, true) !in 1L..8L || fmt.u(32, 4, true) !in setOf(1L, 8L)) return null
    val rate = fmt.u(28, 4, true).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt() ?: return null
    return SourceAudioFormat(PlaybackCodec.Dsd, 1, rate)
}

private fun readDffAudio(input: AudioHeaderInput): SourceAudioFormat? {
    val root = input.read(0, 16) ?: return null
    val size = root.u(4, 8)
    if (size < 4 || size > input.size - 12 || root.tag(12) != "DSD ") return null
    val property = audioChunks(input, 16, 12 + size, 8, false).firstOrNull { it.type == "PROP" } ?: return null
    if (property.end - property.start < 4 || input.read(property.start, 4)?.tag(0) != "SND ") return null
    var sampleRate = 0
    var codec: PlaybackCodec? = null
    for (chunk in audioChunks(input, property.start + 4, property.end, 8, false)) {
        if (chunk.end - chunk.start < 4) continue
        val data = input.read(chunk.start, 4) ?: continue
        when (chunk.type) {
            "FS  " -> sampleRate = data.u(0, 4).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt() ?: 0
            "CMPR" -> codec = when (data.tag(0)) {
                "DSD " -> PlaybackCodec.Dsd
                "DST " -> PlaybackCodec.Dst
                else -> null
            }
        }
    }
    return codec?.let { SourceAudioFormat(it, 1, sampleRate) }
}
