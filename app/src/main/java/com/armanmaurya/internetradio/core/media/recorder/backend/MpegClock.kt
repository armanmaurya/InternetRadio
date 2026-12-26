package com.armanmaurya.internetradio.core.media.recorder.backend

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.MpegAudioUtil

/** The start of an MP3, MP2 or AAC frame: what it takes to copy the frame and to tell the time. */
@OptIn(UnstableApi::class)
internal class MpegFrameHeader private constructor(
    /** Of the whole frame, in bytes. */
    val size: Int,
    val samples: Int,
    val sampleRate: Int,
    val isAac: Boolean,
    /** The same in every frame of one stream. */
    val settings: Int
) {
    companion object {
        /** The most bytes needed to read one. */
        const val SIZE = 7
        private const val MP3_SETTINGS = 0xFFFE0C00.toInt()
        private const val AAC_SETTINGS = 0xFFF6FDC0.toInt()
        private val AAC_SAMPLE_RATES =
            intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        /** Null if there is no frame at [start] in [data]. */
        fun read(data: ByteArray, start: Int = 0): MpegFrameHeader? {
            if (start + SIZE > data.size) return null
            fun at(i: Int) = data[start + i].toInt() and 0xFF
            val bits = (at(0) shl 24) or (at(1) shl 16) or (at(2) shl 8) or at(3)
            if (bits ushr 20 != 0xFFF && bits ushr 21 != 0x7FF) return null
            if (at(1) and 0xF6 == 0xF0) {
                val sampleRate = AAC_SAMPLE_RATES.getOrNull((at(2) shr 2) and 0xF) ?: return null
                val size = ((at(3) and 3) shl 11) or (at(4) shl 3) or (at(5) shr 5)
                if (size <= SIZE) return null
                return MpegFrameHeader(size, 1024 * ((at(6) and 3) + 1), sampleRate, true, bits and AAC_SETTINGS)
            }
            val header = MpegAudioUtil.Header()
            if (!header.setForHeaderData(bits)) return null
            return MpegFrameHeader(header.frameSize, header.samplesPerFrame, header.sampleRate, false, bits and MP3_SETTINGS)
        }
    }
}

/** Tells the time of an MP3, MP2 or AAC recording from its frames; the bitrate can vary or be misstated. */
internal class MpegClock private constructor() : AudioClock {
    private var seconds = 0.0

    override val fileStart = ByteArray(0)
    override val positionMs: Long get() = (seconds * 1000).toLong()

    override fun add(frame: ByteArray): ByteArray? {
        val header = MpegFrameHeader.read(frame) ?: return null
        seconds += header.samples.toDouble() / header.sampleRate
        return frame
    }

    override fun lengthUpdate(): Pair<Long, ByteArray>? = null

    companion object {
        /** For a stream whose first frame is [frame]; null if that isn't one. */
        fun create(frame: ByteArray): MpegClock? = MpegFrameHeader.read(frame)?.let { MpegClock() }
    }
}
