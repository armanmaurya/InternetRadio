package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import kotlin.math.roundToLong

/**
 * Writes plain AAC files, in which every frame has its own (ADTS) header.
 *
 * Most stations send it like that. Out of MP4 and the like it comes without these headers and with a
 * setup for all frames instead, from which this makes them.
 */
@OptIn(UnstableApi::class)
internal class AacMuxer private constructor(format: Format, private val output: SeekableMuxerOutput) : Muxer {
    private val settings = settingsOf(format)
    private var seconds = 0.0
    private var headerFormat: Format? = null
    private var header: AdtsHeader? = null

    override val durationUs: Long get() = (seconds * C.MICROS_PER_SECOND).roundToLong()

    /** Every frame says what it is, but players only look at the first, and would play others at the wrong speed. */
    override fun canContinueWith(format: Format) = getFileExtension(format) != null && settingsOf(format) == settings

    override fun writeSampleData(format: Format, data: ByteArray) {
        if (format !== headerFormat) {
            headerFormat = format
            header = AdtsHeader.create(format)
        }
        val frame = header?.let { it.forFrame(data.size) + data } ?: data
        if (frame.size < AdtsHeader.SIZE) return
        output.write(frame)
        val sampleRate = SAMPLE_RATES.getOrNull((frame[2].toInt() shr 2) and 0xF) ?: return
        val blocks = (frame[6].toInt() and 3) + 1
        seconds += blocks * SAMPLES_PER_BLOCK / sampleRate
    }

    override fun close() = Unit

    private class AdtsHeader(private val profile: Int, val sampleRateIndex: Int, val channels: Int) {
        fun forFrame(dataSize: Int): ByteArray {
            val size = dataSize + SIZE
            return byteArrayOf(
                0xFF.toByte(),
                0xF1.toByte(),
                ((profile shl 6) or (sampleRateIndex shl 2) or (channels shr 2)).toByte(),
                (((channels and 3) shl 6) or (size shr 11)).toByte(),
                (size shr 3).toByte(),
                (((size and 7) shl 5) or 0x1F).toByte(),
                0xFC.toByte()
            )
        }

        companion object {
            const val SIZE = 7

            /** Null if [format] has no setup, or one that such a header can't describe. */
            fun create(format: Format): AdtsHeader? {
                val setup = format.initializationData.firstOrNull()?.takeIf { it.size >= 2 } ?: return null
                val bits = ((setup[0].toInt() and 0xFF) shl 8) or (setup[1].toInt() and 0xFF)
                val profile = when (val type = bits shr 11) {
                    in 1..4 -> type - 1
                    5, 29 -> 1 // The plain AAC inside HE-AAC; players find the rest by themselves
                    else -> return null // Such as xHE-AAC
                }
                val sampleRateIndex = (bits shr 7) and 0xF
                val channels = (bits shr 3) and 0xF
                if (sampleRateIndex >= SAMPLE_RATES.size || channels !in 1..7) return null
                return AdtsHeader(profile, sampleRateIndex, channels)
            }
        }
    }

    companion object Factory : Muxer.Factory {
        private const val SAMPLES_PER_BLOCK = 1024.0
        private val SAMPLE_RATES =
            intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        override fun getFileExtension(format: Format): String? {
            if (format.sampleMimeType != MimeTypes.AUDIO_AAC) return null
            return "aac".takeIf { format.initializationData.isEmpty() || AdtsHeader.create(format) != null }
        }

        override fun create(format: Format, output: SeekableMuxerOutput): Muxer = AacMuxer(format, output)

        /** The sample rate and channels that the headers in the file say. */
        private fun settingsOf(format: Format): Pair<Int, Int> =
            AdtsHeader.create(format)?.let { SAMPLE_RATES[it.sampleRateIndex] to it.channels } ?: (format.sampleRate to format.channelCount)
    }
}
