@file:android.annotation.SuppressLint("UnsafeOptInUsageError")

package io.github.anilbeesetti.nextlib.media3ext.ffdecoder

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ContentDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DummyTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.Mp4Extractor
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Analysis-only bridge to the same already packaged software decoder used by playback.
 * No player, AudioTrack, microphone, permissions, or audio focus are involved.
 */
internal fun decodeLocalMp4Pcm(
    context: Context,
    uri: Uri,
    checkActive: () -> Unit,
    outputFloat:Boolean=false,
    stopAfterUs:Long=Long.MAX_VALUE,
    onPcm: (ByteBuffer, Long, Int, Int) -> Unit,
) {
    val extractor = Mp4Extractor()
    val source = ContentDataSource(context)
    val track = AnalysisSampleTrack(checkActive, onPcm, outputFloat, stopAfterUs)
    try {
        var audioId: Int? = null
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput {
                if (type != C.TRACK_TYPE_AUDIO) return DummyTrackOutput()
                if (audioId == null) audioId = id
                return if (id == audioId) track else DummyTrackOutput()
            }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        fun open(position: Long): DefaultExtractorInput {
            val length = source.open(DataSpec.Builder().setUri(uri).setPosition(position).build())
            return DefaultExtractorInput(source, position, if (length < 0) C.LENGTH_UNSET.toLong() else length + position)
        }

        var input = open(0L)
        val next = PositionHolder()
        while (true) {
            checkActive()
            if(track.finishedRegion)break
            when (extractor.read(input, next)) {
                Extractor.RESULT_END_OF_INPUT -> break
                Extractor.RESULT_SEEK -> {
                    source.close()
                    input = open(next.position)
                }
            }
        }
        if(!track.finishedRegion)track.finish()
    } finally {
        extractor.release()
        try { source.close() } finally { track.close() }
    }
}

private class AnalysisSampleTrack(
    private val checkActive: () -> Unit,
    private val onPcm: (ByteBuffer, Long, Int, Int) -> Unit,
    private val outputFloat:Boolean,
    private val stopAfterUs:Long,
) : TrackOutput {
    private var decoder: FfmpegAudioDecoder? = null
    var finishedRegion=false; private set
    private var packet = ByteArray(16_384)
    private var used = 0

    override fun format(format: Format) {
        val mime = format.sampleMimeType ?: return
        require(format.drmInitData == null && FfmpegLibrary.supportsFormat(mime))
        if (decoder == null) decoder = FfmpegAudioDecoder(format, 4, 4, 16_384, outputFloat)
    }

    private fun reserve(length: Int) {
        val size = used + length
        require(size <= 2 * 1024 * 1024)
        if (size > packet.size) packet = packet.copyOf(maxOf(size, packet.size * 2))
    }

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        reserve(length)
        val read = input.read(packet, used, length)
        if (read < 0 && !allowEndOfInput) throw EOFException()
        if (read > 0) used += read
        return read
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        reserve(length)
        data.readBytes(packet, used, length)
        used += length
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        require(cryptoData == null)
        val decoder = checkNotNull(decoder)
        val start = used - offset - size
        require(start >= 0)
        val input = nextInput(decoder)
        input.clear()
        input.ensureSpaceForWrite(size)
        checkNotNull(input.data).put(packet, start, size)
        input.timeUs = timeUs
        input.flip()
        decoder.queueInputBuffer(input)
        if (offset > 0) packet.copyInto(packet, 0, used - offset, used)
        used = offset
        while (drain(decoder) == 1) Unit
    }

    private fun nextInput(decoder: FfmpegAudioDecoder): androidx.media3.decoder.DecoderInputBuffer {
        while (true) {
            checkActive()
            decoder.dequeueInputBuffer()?.let { return it }
            if (drain(decoder) == 0) Thread.sleep(1)
        }
    }

    // 0 = waiting, 1 = PCM, 2 = end of stream.
    private fun drain(decoder: FfmpegAudioDecoder): Int {
        val output = decoder.dequeueOutputBuffer() ?: return 0
        return try {
            if (output.isEndOfStream) 2
            else {
                output.data?.let { onPcm(it.order(ByteOrder.LITTLE_ENDIAN), output.timeUs, decoder.sampleRate, decoder.channelCount) }
                if(output.timeUs>=stopAfterUs)finishedRegion=true
                1
            }
        } finally {
            output.release()
        }
    }

    fun finish() {
        val decoder = decoder ?: return
        val input = nextInput(decoder)
        input.clear()
        input.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
        decoder.queueInputBuffer(input)
        while (true) {
            checkActive()
            when (drain(decoder)) {
                0 -> Thread.sleep(1)
                2 -> return
            }
        }
    }

    fun close() { decoder?.release() }
}
