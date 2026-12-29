package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.MpegAudioUtil
import java.nio.ByteBuffer
import kotlin.math.roundToLong

/**
 * Writes MP3 files: the station's frames, one after the other.
 *
 * In front goes a silent frame that tells players how long the recording is, as ffmpeg and LAME add
 * it. Without one they guess from the first frame, which is wrong when the bitrate varies.
 */
@OptIn(UnstableApi::class)
internal class Mp3Muxer private constructor(private val sampleRate: Int, private val output: SeekableMuxerOutput) : Muxer {
    private val header = MpegAudioUtil.Header()
    private var lengthFrame: LengthFrame? = null
    private var seconds = 0.0
    private var updatedAtSeconds = 0.0

    override val durationUs: Long get() = (seconds * C.MICROS_PER_SECOND).roundToLong()

    /** Every frame says what it is, but Android leaves out those with another sample rate than the first. */
    override fun canContinueWith(format: Format) = getFileExtension(format) != null && format.sampleRate == sampleRate

    override fun writeSampleData(format: Format, data: ByteArray) {
        if (data.size < HEADER_SIZE || !header.setForHeaderData(ByteBuffer.wrap(data).int)) return
        if (output.size == 0L && header.mimeType == MimeTypes.AUDIO_MPEG) {
            lengthFrame = LengthFrame(ByteBuffer.wrap(data).int, header).also { output.write(it.data) }
        }
        lengthFrame?.onFrame(header.bitrate, seconds, output.size)
        output.write(data)
        seconds += header.samplesPerFrame.toDouble() / header.sampleRate
        if (seconds - updatedAtSeconds >= UPDATE_INTERVAL_SECONDS) updateLength()
    }

    override fun close() = updateLength()

    private fun updateLength() {
        updatedAtSeconds = seconds
        lengthFrame?.let { output.overwrite(it.tagPosition.toLong(), it.tag(seconds, output.size)) }
    }

    /** A frame like the station's own, but silent and with a table about the whole file, known as a Xing header. */
    private class LengthFrame(firstHeader: Int, private val first: MpegAudioUtil.Header) {
        val data: ByteArray
        val tagPosition: Int
        private val samplesPerFrame = first.samplesPerFrame
        private val sampleRate = first.sampleRate
        private val bitrate = first.bitrate
        private var isBitrateConstant = true

        /** Where in the file the audio is after every [interval], to tell players where to jump to. */
        private val positions = ArrayList<Long>()
        private var interval = 1.0

        init {
            val isMono = first.channels == 1
            val isVersion1 = firstHeader and VERSION_1 == VERSION_1
            tagPosition = HEADER_SIZE + if (isVersion1) (if (isMono) 17 else 32) else (if (isMono) 9 else 17)
            val plain = (firstHeader or NO_CHECKSUM) and PADDING.inv()
            // The station's bitrate, or the next one whose frames are big enough
            val header = generateSequence(plain) { it + (1 shl BITRATE_SHIFT) }
                .first { MpegAudioUtil.getFrameSize(it) >= tagPosition + TAG_SIZE }
            data = ByteArray(MpegAudioUtil.getFrameSize(header))
            ByteBuffer.wrap(data).putInt(header)
            tag(0.0, 0L).copyInto(data, tagPosition)
        }

        fun onFrame(bitrate: Int, seconds: Double, position: Long) {
            if (bitrate != this.bitrate) isBitrateConstant = false
            if (seconds < positions.size * interval) return
            positions += position
            if (positions.size == MAX_POSITIONS) {
                val everySecond = positions.filterIndexed { index, _ -> index % 2 == 0 }
                positions.clear()
                positions += everySecond
                interval *= 2
            }
        }

        fun tag(seconds: Double, size: Long): ByteArray {
            val tag = ByteBuffer.allocate(TAG_SIZE)
            tag.put((if (isBitrateConstant) "Info" else "Xing").toByteArray())
            tag.putInt(HAS_FRAMES or HAS_SIZE or HAS_POSITIONS)
            tag.putInt((seconds * sampleRate / samplesPerFrame).roundToLong().toInt())
            tag.putInt(size.toInt())
            for (percent in 0 until 100) {
                val position = positions.getOrNull((seconds * percent / 100 / interval).toInt()) ?: 0L
                tag.put(if (percent == 0 || size == 0L) 0 else (position * 256 / size).toByte())
            }
            return tag.array()
        }
    }

    companion object Factory : Muxer.Factory {
        private const val HEADER_SIZE = 4
        private const val UPDATE_INTERVAL_SECONDS = 1.0

        private const val VERSION_1 = 3 shl 19
        private const val NO_CHECKSUM = 1 shl 16
        private const val BITRATE_SHIFT = 12
        private const val PADDING = 1 shl 9

        private const val TAG_SIZE = 116
        private const val HAS_FRAMES = 1
        private const val HAS_SIZE = 2
        private const val HAS_POSITIONS = 4
        private const val MAX_POSITIONS = 1000

        override fun getFileExtension(format: Format): String? = when (format.sampleMimeType) {
            MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L1, MimeTypes.AUDIO_MPEG_L2 -> "mp3"
            else -> null
        }

        override fun create(format: Format, output: SeekableMuxerOutput): Muxer = Mp3Muxer(format.sampleRate, output)
    }
}
