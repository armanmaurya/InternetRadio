package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

/**
 * Writes FLAC files that start at 0:00 and know their length.
 *
 * Every FLAC frame says where in the stream it is, which for a live station can be weeks in, and
 * starts again with every song or connection. This gives them new numbers; their audio stays the same.
 */
@OptIn(UnstableApi::class)
internal class FlacMuxer private constructor(format: Format, private val output: SeekableMuxerOutput) : Muxer {
    private val stationHeader = requireNotNull(headerOf(format))
    private val sampleRate = sampleRate(stationHeader)

    /**
     * Numbers can count frames or samples. Counting frames goes wrong after a shorter one, which every
     * song in OGG ends on.
     */
    private val countsSamples = format.containerMimeType == MimeTypes.AUDIO_OGG
    private val header = fileHeader(stationHeader, countsSamples)
    private var frames = 0L
    private var samples = 0L
    private var updatedAtSamples = 0L

    override val durationUs: Long get() = samples * C.MICROS_PER_SECOND / sampleRate

    init {
        output.write(header)
    }

    override fun canContinueWith(format: Format): Boolean {
        return headerOf(format)?.let(::settings) == settings(stationHeader)
    }

    override fun writeSampleData(format: Format, data: ByteArray) {
        val old = FrameHeader.read(data) ?: return
        if (crc16(data, data.size) != 0) return // Damaged, such as when the connection dropped

        val number = if (countsSamples || old.countsSamples) samples else frames
        val start = data.copyOfRange(0, FrameHeader.NUMBER_START) + encode(number) + data.copyOfRange(old.numberEnd, old.end)
        if (countsSamples) start[1] = (start[1].toInt() or FrameHeader.COUNTS_SAMPLES).toByte()
        val audioStart = old.end + CRC8_SIZE
        val audioEnd = data.size - CRC16_SIZE
        val frame = start.copyOf(start.size + CRC8_SIZE + (audioEnd - audioStart) + CRC16_SIZE)
        frame[start.size] = crc8(start).toByte()
        data.copyInto(frame, start.size + CRC8_SIZE, audioStart, audioEnd)
        val checksum = crc16(frame, frame.size - CRC16_SIZE)
        frame[frame.size - 2] = (checksum shr 8).toByte()
        frame[frame.size - 1] = checksum.toByte()

        output.write(frame)
        frames++
        samples += old.blockSize
        if (samples - updatedAtSamples >= sampleRate) updateLength()
    }

    override fun close() = updateLength()

    private fun updateLength() {
        updatedAtSamples = samples
        // 36 bits, of which the first 4 share a byte with the sample size
        val shared = (header[STREAM_INFO + LENGTH].toInt() and 0xF0) or ((samples shr 32).toInt() and 0xF)
        output.overwrite(
            (STREAM_INFO + LENGTH).toLong(),
            byteArrayOf(shared.toByte(), (samples shr 24).toByte(), (samples shr 16).toByte(), (samples shr 8).toByte(), samples.toByte())
        )
    }

    /** The start of a frame, as far as it's needed to give it a new number. */
    private class FrameHeader(
        val blockSize: Int,
        /** Whether the frame's number counts samples rather than frames. */
        val countsSamples: Boolean,
        val numberEnd: Int,
        /** Where the header's checksum is. */
        val end: Int
    ) {
        companion object {
            const val COUNTS_SAMPLES = 1
            const val NUMBER_START = 4
            private const val LONGEST = 16

            /** Null if [frame] doesn't start like a FLAC frame. */
            fun read(frame: ByteArray): FrameHeader? {
                if (frame.size < LONGEST + CRC16_SIZE) return null
                fun at(i: Int) = frame[i].toInt() and 0xFF
                if (at(0) != 0xFF || (at(1) and 0xFE) != 0xF8) return null
                // The number is written like a UTF-8 character: the first byte says how many follow
                val numberSize = Integer.numberOfLeadingZeros(at(NUMBER_START).inv() and 0xFF) - 24
                val numberEnd = NUMBER_START + numberSize.coerceAtLeast(1)
                val sizeCode = at(2) shr 4
                val blockSize = when (sizeCode) {
                    1 -> 192
                    in 2..5 -> 576 shl (sizeCode - 2)
                    6 -> at(numberEnd) + 1
                    7 -> ((at(numberEnd) shl 8) or at(numberEnd + 1)) + 1
                    in 8..15 -> 256 shl (sizeCode - 8)
                    else -> return null
                }
                val rateCode = at(2) and 0xF
                val extraSize = (if (sizeCode == 6) 1 else if (sizeCode == 7) 2 else 0) +
                    (if (rateCode == 12) 1 else if (rateCode == 13 || rateCode == 14) 2 else 0)
                return FrameHeader(blockSize, at(1) and COUNTS_SAMPLES != 0, numberEnd, numberEnd + extraSize)
            }
        }
    }

    companion object Factory : Muxer.Factory {
        private const val CRC8_SIZE = 1
        private const val CRC16_SIZE = 2

        // The header: "fLaC", the start of a block, then these in its stream info
        private const val STREAM_INFO = 8
        private const val STREAM_INFO_SIZE = 34
        private const val SMALLEST_BLOCK = 0
        private const val FRAME_SIZES = 4
        private const val SAMPLE_RATE = 10
        private const val LENGTH = 13
        private const val MD5 = 18
        private const val SHORTEST_BLOCK_ALLOWED: Byte = 16

        override fun getFileExtension(format: Format): String? = headerOf(format)?.let { "flac" }

        override fun create(format: Format, output: SeekableMuxerOutput): Muxer = FlacMuxer(format, output)

        private fun fileHeader(stationHeader: ByteArray, countsSamples: Boolean): ByteArray {
            val header = stationHeader.copyOf()
            // These are about the station's stream and not the recording; 0 means unknown
            header.fill(0, STREAM_INFO + FRAME_SIZES, STREAM_INFO + FRAME_SIZES + 6)
            header[STREAM_INFO + LENGTH] = (header[STREAM_INFO + LENGTH].toInt() and 0xF0).toByte()
            header.fill(0, STREAM_INFO + LENGTH + 1, STREAM_INFO + LENGTH + 5)
            header.fill(0, STREAM_INFO + MD5, STREAM_INFO + MD5 + 16)
            if (countsSamples) {
                header[STREAM_INFO + SMALLEST_BLOCK] = 0
                header[STREAM_INFO + SMALLEST_BLOCK + 1] = SHORTEST_BLOCK_ALLOWED
            }
            return header
        }

        /** Block sizes, sample rate, channels and sample size: what has to be the same in one file. */
        private fun settings(header: ByteArray): List<Byte> =
            header.slice(STREAM_INFO + SMALLEST_BLOCK until STREAM_INFO + FRAME_SIZES) +
                header.slice(STREAM_INFO + SAMPLE_RATE until STREAM_INFO + LENGTH) +
                (header[STREAM_INFO + LENGTH].toInt() and 0xF0).toByte()

        private fun headerOf(format: Format): ByteArray? {
            if (format.sampleMimeType != MimeTypes.AUDIO_FLAC) return null
            return format.initializationData.firstOrNull()?.takeIf {
                it.size >= STREAM_INFO + STREAM_INFO_SIZE && it.decodeToString(0, 4) == "fLaC" && sampleRate(it) > 0
            }
        }

        private fun sampleRate(header: ByteArray): Int {
            fun at(i: Int) = header[STREAM_INFO + i].toInt() and 0xFF
            return (at(SAMPLE_RATE) shl 12) or (at(SAMPLE_RATE + 1) shl 4) or (at(SAMPLE_RATE + 2) shr 4)
        }

        /** [number] the way FLAC writes it, which is how UTF-8 writes characters. */
        private fun encode(number: Long): ByteArray {
            if (number < 0x80) return byteArrayOf(number.toByte())
            // Each byte after the first holds 6 bits, and each one added takes a bit from the first
            var more = 1
            while (number shr (6 * more) >= (1L shl (6 - more))) more++
            val lead = (0xFF00 shr (more + 1)) and 0xFF
            return ByteArray(more + 1) { i ->
                val part = (number shr (6 * (more - i))).toInt()
                (if (i == 0) lead or part else 0x80 or (part and 0x3F)).toByte()
            }
        }

        private fun crc8(data: ByteArray): Int = data.fold(0) { start, byte ->
            var crc = start xor (byte.toInt() and 0xFF)
            repeat(8) { crc = if (crc and 0x80 != 0) ((crc shl 1) xor 0x07) and 0xFF else crc shl 1 }
            crc
        }

        private val crc16Table = IntArray(256) { index ->
            var crc = index shl 8
            repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x8005) and 0xFFFF else crc shl 1 }
            crc
        }

        /** Over a whole frame, checksum included, this is 0 if the frame is intact. */
        private fun crc16(data: ByteArray, size: Int): Int {
            var crc = 0
            for (i in 0 until size) {
                crc = ((crc shl 8) and 0xFFFF) xor crc16Table[(crc shr 8) xor (data[i].toInt() and 0xFF)]
            }
            return crc
        }
    }
}
