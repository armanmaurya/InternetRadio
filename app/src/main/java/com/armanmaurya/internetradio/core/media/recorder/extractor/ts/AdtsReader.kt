package com.armanmaurya.internetradio.core.media.recorder.extractor.ts

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.TsPayloadReader

/**
 * Finds the frames in plain AAC, in which each has its own (ADTS) header.
 *
 * Media3's reader is for playing, so it takes these headers off. A copy needs them as they are.
 */
@OptIn(UnstableApi::class)
internal class AdtsReader : ElementaryStreamReader {
    private lateinit var output: TrackOutput

    /** What hasn't been used yet: at most a frame and the start of the next one. */
    private var data = ByteArray(0)

    /** What all frames have in common, once two in a row have shown where they start. */
    private var settings: Int? = null

    override fun createTracks(extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        idGenerator.generateNewId()
        output = extractorOutput.track(idGenerator.trackId, C.TRACK_TYPE_AUDIO)
    }

    override fun consume(data: ParsableByteArray) {
        val start = this.data.size
        this.data = this.data.copyOf(start + data.bytesLeft())
        data.readBytes(this.data, start, data.bytesLeft())

        var position = 0
        while (position + HEADER_SIZE <= this.data.size) {
            val size = frameSizeAt(position)
            if (size == null) {
                settings = null
                position++
                continue
            }
            if (settingsAt(position) != settings) {
                // Audio can look like a header by chance, but then no other follows in the right place
                val next = position + size
                if (next + HEADER_SIZE > this.data.size) break
                if (frameSizeAt(next) == null || settingsAt(next) != settingsAt(position)) {
                    position++
                    continue
                }
                settings = settingsAt(position)
                output.format(formatAt(position))
            }
            if (position + size > this.data.size) break
            output.sampleData(ParsableByteArray(this.data.copyOfRange(position, position + size)), size)
            output.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
            position += size
        }
        this.data = this.data.copyOfRange(position, this.data.size)
    }

    override fun seek() {
        data = ByteArray(0)
        settings = null
    }

    override fun packetStarted(pesTimeUs: Long, flags: Int) = Unit

    /** Null if no frame can start at [position]. */
    private fun frameSizeAt(position: Int): Int? {
        if (byteAt(position) != 0xFF || byteAt(position + 1) and 0xF6 != 0xF0) return null
        if (sampleRateIndexAt(position) >= SAMPLE_RATES.size) return null
        val size = ((byteAt(position + 3) and 3) shl 11) or (byteAt(position + 4) shl 3) or (byteAt(position + 5) shr 5)
        return size.takeIf { it > HEADER_SIZE }
    }

    /** The profile, sample rate and channels. */
    private fun settingsAt(position: Int): Int = ((byteAt(position + 2) shl 8) or byteAt(position + 3)) and 0xFDC0

    private fun formatAt(position: Int): Format {
        val channels = ((byteAt(position + 2) and 1) shl 2) or (byteAt(position + 3) shr 6)
        return Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setSampleRate(SAMPLE_RATES[sampleRateIndexAt(position)])
            .setChannelCount(channels)
            .build()
    }

    private fun sampleRateIndexAt(position: Int) = (byteAt(position + 2) shr 2) and 0xF

    private fun byteAt(position: Int) = data[position].toInt() and 0xFF

    private companion object {
        const val HEADER_SIZE = 7
        val SAMPLE_RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
    }
}
