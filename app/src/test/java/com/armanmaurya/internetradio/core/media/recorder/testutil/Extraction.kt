package com.armanmaurya.internetradio.core.media.recorder.testutil

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.PositionHolder
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput
import kotlinx.coroutines.runBlocking

/** What the recorder gets out of a stream. */
internal class Extraction : AudioTrackOutput.Listener {
    val frames = mutableListOf<List<Byte>>()
    val titles = mutableListOf<String>()

    /** A new one for every change. */
    val formats = mutableListOf<Format>()

    /** How many frames came before each of the [titles]. */
    val titlePositions = mutableListOf<Int>()

    override suspend fun onSampleData(format: Format, data: ByteArray) {
        if (format !== formats.lastOrNull()) formats += format
        frames += data.asList()
    }

    override suspend fun onTitle(title: String) {
        titles += title
        titlePositions += frames.size
    }
}

/** [stream] as an extractor reads it, in parts as small as [partSize], like they come from a network. */
internal fun extractorInput(stream: ByteArray, partSize: Int = 1400): ExtractorInput {
    val source = stream.inputStream()
    val reader = DataReader { buffer, offset, length -> source.read(buffer, offset, minOf(length, partSize)) }
    return DefaultExtractorInput(reader, 0, C.LENGTH_UNSET.toLong())
}

/** Runs [extractor] over a stream that comes in one or more [pieces]. */
internal fun extract(extractor: Extractor, vararg pieces: ByteArray): Extraction = runBlocking {
    val output = AudioTrackOutput()
    val extraction = Extraction()
    extractor.init(output)
    for (input in pieces.map(::extractorInput)) {
        while (extractor.read(input, PositionHolder()) == Extractor.RESULT_CONTINUE) output.drainTo(extraction)
        output.drainTo(extraction)
    }
    extraction
}
