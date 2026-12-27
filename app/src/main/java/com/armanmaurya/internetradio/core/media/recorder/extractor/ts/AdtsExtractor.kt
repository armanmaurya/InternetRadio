package com.armanmaurya.internetradio.core.media.recorder.extractor.ts

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.ts.TsPayloadReader
import androidx.media3.extractor.ts.AdtsExtractor as PlayerAdtsExtractor

/** Takes the frames out of plain AAC streams, with their headers. */
@OptIn(UnstableApi::class)
internal class AdtsExtractor : Extractor {
    private val reader = AdtsReader()
    private val buffer = ParsableByteArray(BUFFER_SIZE)

    override fun sniff(input: ExtractorInput): Boolean = PlayerAdtsExtractor().sniff(input)

    override fun init(output: ExtractorOutput) {
        reader.createTracks(output, TsPayloadReader.TrackIdGenerator(0, 1))
        output.endTracks()
        output.seekMap(SeekMap.Unseekable(C.TIME_UNSET))
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val count = input.read(buffer.data, 0, BUFFER_SIZE)
        if (count == C.RESULT_END_OF_INPUT) return Extractor.RESULT_END_OF_INPUT
        buffer.position = 0
        buffer.setLimit(count)
        reader.consume(buffer)
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) = reader.seek()

    override fun release() = Unit

    private companion object {
        const val BUFFER_SIZE = 2048
    }
}
