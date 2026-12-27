package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.UnstableApi

/** What the setup of xHE-AAC says about its frames (ISO 14496-3 and 23003-3). */
@OptIn(UnstableApi::class)
internal class XheAacSetup private constructor(val samplesPerFrame: Int, private val hasPreRoll: Boolean) {

    /**
     * Whether players can start at [frame]. The first bit says that it can be decoded without the ones
     * before it. Some also bring the sound from just before (a pre-roll), which the second bit says,
     * and only those sound right from their start. Where a station has them, the others don't count.
     */
    fun isKeyFrame(frame: ByteArray): Boolean {
        val needed = if (hasPreRoll) 0xC0 else 0x80
        return frame[0].toInt() and needed == needed
    }

    companion object {
        private const val XHE_AAC = 42
        private const val EXTENSION = 3
        private const val PRE_ROLL = 3

        /** By the number in the setup. */
        private val SAMPLES_PER_FRAME = intArrayOf(768, 1024, 2048, 2048, 4096)

        /** Long enough for all numbers up to the samples in a frame, which everything needs. */
        private const val MIN_SIZE = 4

        /** More than is read here, so that a setup that is cut off reads as zeros. */
        private const val PADDING = 32

        /** Null if [format] is something else. */
        fun create(format: Format): XheAacSetup? {
            if (format.sampleMimeType != MimeTypes.AUDIO_AAC) return null
            val setup = format.initializationData.firstOrNull()?.takeIf { it.size >= MIN_SIZE } ?: return null
            val bits = ParsableBitArray(setup.copyOf(setup.size + PADDING))
            if (bits.readNumber(5, 6, offset = 1) != XHE_AAC) return null
            bits.readNumber(4, 24) // The sample rate
            bits.skipBits(4) // The channels
            bits.readNumber(5, 24) // The sample rate again
            val samplesPerFrame = SAMPLES_PER_FRAME.getOrNull(bits.readBits(3)) ?: return null
            val hasUsualChannels = bits.readBits(5) != 0
            bits.readNumber(4, 8, 16) // How many elements a frame has
            val startsWithPreRoll = bits.readBits(2) == EXTENSION && bits.readNumber(4, 8, 16) == PRE_ROLL
            return XheAacSetup(samplesPerFrame, hasPreRoll = hasUsualChannels && startsWithPreRoll)
        }

        /** The highest number of a size means that more comes in the next size. */
        private fun ParsableBitArray.readNumber(vararg sizes: Int, offset: Int = 0): Int {
            var number = 0
            for (size in sizes) {
                val part = readBits(size)
                number += part
                if (part != (1 shl size) - 1) return number
                number += offset
            }
            return number
        }
    }
}
