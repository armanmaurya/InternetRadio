package com.armanmaurya.internetradio.core.media.recorder.backend

/** The start of a FLAC frame, as far as it's needed to give it a new place in time. */
internal class FlacFrameHeader private constructor(
    val blockSize: Int,
    /** Whether the frame's number counts samples rather than frames. */
    val countsSamples: Boolean,
    val numberEnd: Int,
    /** Where the header's checksum is. */
    val end: Int
) {
    companion object {
        const val NUMBER_START = 4

        /** Null if [frame] doesn't start with a FLAC frame. */
        fun read(frame: ByteArray): FlacFrameHeader? {
            if (frame.size < 18) return null // The longest header, and the checksum at the end
            fun at(i: Int) = frame[i].toInt() and 0xFF
            if (at(0) != 0xFF || (at(1) and 0xFE) != 0xF8) return null
            // The number is written like a UTF-8 character: the first byte says how many follow
            val numberSize = Integer.numberOfLeadingZeros(at(4).inv() and 0xFF) - 24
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
            return FlacFrameHeader(blockSize, at(1) and 1 == 1, numberEnd, numberEnd + extraSize)
        }
    }
}

/**
 * Makes a FLAC recording start at 0:00 and know its length.
 *
 * Every FLAC frame says where in the stream it is, which for a live station can be weeks in. This
 * renumbers them from 0; the audio in the frames stays the same.
 */
internal class FlacClock private constructor(override val fileStart: ByteArray) : AudioClock {
    private var frames = 0L
    private var samples = 0L
    private val sampleRate = run {
        fun at(i: Int) = fileStart[STREAM_INFO + i].toInt() and 0xFF
        ((at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)).coerceAtLeast(1)
    }

    override val positionMs: Long get() = samples * 1000L / sampleRate

    /** [frame] with its new number, or null if it's damaged, such as when the connection dropped. */
    override fun add(frame: ByteArray): ByteArray? {
        val old = FlacFrameHeader.read(frame) ?: return null
        if (crc16(frame, frame.size) != 0) return null

        val header = frame.copyOfRange(0, FlacFrameHeader.NUMBER_START) +
            encodeNumber(if (old.countsSamples) samples else frames) +
            frame.copyOfRange(old.numberEnd, old.end)
        val restSize = frame.size - 2 - (old.end + 1)
        val result = header.copyOf(header.size + 1 + restSize + 2)
        result[header.size] = crc8(header).toByte()
        frame.copyInto(result, header.size + 1, old.end + 1, frame.size - 2)
        val check = crc16(result, result.size - 2)
        result[result.size - 2] = (check shr 8).toByte()
        result[result.size - 1] = check.toByte()
        frames++
        samples += old.blockSize
        return result
    }

    /** Whether audio with [header] can go on in this file. */
    fun canContinueWith(header: ByteArray): Boolean {
        val other = create(header) ?: return false
        // The sample rate, channels and sample size
        return (10..13).all { other.fileStart[STREAM_INFO + it] == fileStart[STREAM_INFO + it] }
    }

    override fun lengthUpdate(): Pair<Long, ByteArray> {
        val position = STREAM_INFO + LENGTH
        // 36 bits, of which the first 4 share a byte with the sample size
        val shared = (fileStart[position].toInt() and 0xF0) or ((samples shr 32).toInt() and 0xF)
        return position.toLong() to byteArrayOf(
            shared.toByte(), (samples shr 24).toByte(), (samples shr 16).toByte(), (samples shr 8).toByte(), samples.toByte()
        )
    }

    companion object {
        private const val STREAM_INFO = 8 // After "fLaC" and the block's own header
        private const val STREAM_INFO_SIZE = 34
        private const val SMALLEST_FRAME = 4
        private const val LENGTH = 13
        private const val MD5 = 18

        /** From the FLAC header the station sends: "fLaC", then its stream info. */
        fun create(header: ByteArray): FlacClock? {
            if (header.size < STREAM_INFO + STREAM_INFO_SIZE || header.decodeToString(0, 4) != "fLaC") return null
            return FlacClock(header.copyOf().also { clearLength(it, STREAM_INFO) })
        }

        /** Clears what describes the station's stream and not the recording; 0 means unknown. */
        fun clearLength(data: ByteArray, streamInfo: Int) {
            if (data.size < streamInfo + STREAM_INFO_SIZE) return
            data.fill(0, streamInfo + SMALLEST_FRAME, streamInfo + SMALLEST_FRAME + 3)
            data[streamInfo + LENGTH] = (data[streamInfo + LENGTH].toInt() and 0xF0).toByte()
            data.fill(0, streamInfo + LENGTH + 1, streamInfo + LENGTH + 5)
            data.fill(0, streamInfo + MD5, streamInfo + MD5 + 16)
        }

        private fun encodeNumber(number: Long): ByteArray {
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
