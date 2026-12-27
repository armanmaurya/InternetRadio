package com.armanmaurya.internetradio.core.media.recorder.hls

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.Id3Peeker
import androidx.media3.extractor.PositionHolder
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput
import java.io.IOException

/** Gets the audio out of a station's pieces, which are one stream that was cut into parts. */
@OptIn(UnstableApi::class)
internal class HlsSegmentExtractor(private val extractorsFactory: AudioExtractorsFactory) {
    private var stream: Stream? = null
    private var initializationData: ByteArray? = null

    /**
     * The audio and titles in [data], if there are any.
     *
     * [initializationData] is what comes before it, for kinds of audio that need that. [position] is
     * where the piece starts in its file.
     */
    fun extract(data: ByteArray, initializationData: ByteArray?, position: Long): AudioTrackOutput {
        // The same one often comes back under a new address
        if (!initializationData.contentEquals(this.initializationData)) reset()
        this.initializationData = initializationData

        stream?.let {
            it.read(data, position)
            if (it.output.hasSampleData) return it.output
        }
        // Another kind of audio needs another extractor, and sometimes the same kind does too
        val newStream = Stream(initializationData)
        newStream.read(data, position)
        stream = newStream
        return newStream.output
    }

    /** Has to be called when the next piece doesn't go on from the last one. */
    fun reset() {
        stream = null
    }

    /** Pieces that go through one extractor. */
    private inner class Stream(private val initializationData: ByteArray?) {
        val output = AudioTrackOutput()
        private var extractor: Extractor? = null
        private var position = 0L

        /** The last few bytes, if they were too few to make sense of. */
        private var rest = ByteArray(0)

        fun read(data: ByteArray, segmentPosition: Long) {
            try {
                val input = inputOf(data, 0)
                // Only at the very start (0), as further on it's part of something else
                Id3Peeker().peekId3Data(input, null, 0)?.let(output::addTitle)
                val tagSize = input.peekPosition.toInt()
                val audio = rest + data.copyOfRange(tagSize, data.size)

                val extractor = extractor ?: open(audio) ?: return
                // Without initialization data the pieces are simply one stream
                val start = if (initializationData != null) segmentPosition + tagSize else position
                val count = extractor.read(audio, start)
                position += count
                rest = audio.copyOfRange(count, audio.size)
            } catch (_: IOException) {
                // It's damaged. What was found before that is good, but the next piece can't go on from it
                reset()
            }
        }

        /** The extractor for [audio], or null if there is none. */
        private fun open(audio: ByteArray): Extractor? {
            val start = initializationData ?: ByteArray(0)
            val extractor = extractorsFactory.createExtractor(inputOf(start + audio, 0), null) ?: return null
            extractor.init(output)
            if (initializationData != null) extractor.read(initializationData, 0)
            return extractor.also { this.extractor = it }
        }

        /** Returns how many bytes it took. */
        private fun Extractor.read(data: ByteArray, position: Long): Int {
            val input = inputOf(data, position)
            val seekPosition = PositionHolder()
            do {
                val result = read(input, seekPosition)
            } while (result == Extractor.RESULT_CONTINUE)
            return (input.position - position).toInt()
        }

        private fun inputOf(data: ByteArray, position: Long): ExtractorInput {
            val source = data.inputStream()
            return DefaultExtractorInput(source::read, position, position + data.size)
        }
    }
}
