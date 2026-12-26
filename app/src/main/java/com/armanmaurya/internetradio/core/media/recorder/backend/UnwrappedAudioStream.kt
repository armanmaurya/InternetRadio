package com.armanmaurya.internetradio.core.media.recorder.backend

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.flv.FlvExtractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.TsExtractor
import com.armanmaurya.internetradio.core.media.recorder.RecorderException
import java.io.InputStream
import java.io.PushbackInputStream

/** The plain audio out of a stream that comes wrapped in FLV or TS, as a few stations send it. */
@OptIn(UnstableApi::class)
internal class UnwrappedAudioStream private constructor(
    private val wrapped: InputStream,
    private val extractor: Extractor
) : InputStream() {
    private val input = DefaultExtractorInput(wrapped::read, 0, C.LENGTH_UNSET.toLong())
    private val seek = PositionHolder()
    private var adts: ((Int) -> ByteArray)? = null

    /** Audio not read yet; the first [used] bytes of the first part are gone already. */
    private val ready = ArrayDeque<ByteArray>()
    private var used = 0

    init {
        extractor.init(
            AudioOutput(
                onFormat = { format ->
                    if (format.sampleMimeType == MimeTypes.AUDIO_AAC) {
                        adts = adtsHeader(format) ?: throw RecorderException.UnsupportedFormatException(format.codecs)
                    }
                },
                onFrame = { frame ->
                    adts?.let { ready += it(frame.size) }
                    ready += frame
                }
            )
        )
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (ready.isEmpty()) {
            if (extractor.read(input, seek) != Extractor.RESULT_CONTINUE) return -1
        }
        val part = ready.first()
        val count = minOf(len, part.size - used)
        part.copyInto(b, off, used, used + count)
        used += count
        if (used == part.size) {
            ready.removeFirst()
            used = 0
        }
        return count
    }

    override fun read(): Int {
        val byte = ByteArray(1)
        return if (read(byte, 0, 1) == -1) -1 else byte[0].toInt() and 0xFF
    }

    override fun close() = wrapped.close()

    companion object {
        private const val PEEK_SIZE = 4096
        private const val TS_PACKET_SIZE = 188
        private const val TS_SYNC: Byte = 0x47

        /** [stream] itself, or only the audio in it if it comes wrapped. */
        fun unwrap(stream: PushbackInputStream): PushbackInputStream {
            val start = stream.peek(3)
            val extractor = when {
                start.decodeToString() == "FLV" -> FlvExtractor()
                start.firstOrNull() == TS_SYNC && stream.peek(TS_PACKET_SIZE + 1).getOrNull(TS_PACKET_SIZE) == TS_SYNC ->
                    TsExtractor(TsExtractor.MODE_SINGLE_PMT, SubtitleParser.Factory.UNSUPPORTED)
                else -> return stream
            }
            return PushbackInputStream(UnwrappedAudioStream(stream, extractor), PEEK_SIZE)
        }
    }
}
