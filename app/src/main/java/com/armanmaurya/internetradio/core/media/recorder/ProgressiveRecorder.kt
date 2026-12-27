package com.armanmaurya.internetradio.core.media.recorder

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.IcyDataSource
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput
import java.io.EOFException

/** Records stations that send all their audio over one connection, as most do. */
@OptIn(UnstableApi::class)
internal class ProgressiveRecorder(private val extractorsFactory: AudioExtractorsFactory) : Recorder {

    override suspend fun record(stream: ResolvedStream, listener: AudioTrackOutput.Listener) = stream.dataSource.use { source ->
        val output = AudioTrackOutput()
        val input = DefaultExtractorInput(withoutTitles(source, output), 0, C.LENGTH_UNSET.toLong())
        val extractor = extractorsFactory.createExtractor(input, source.responseHeader("Content-Type"))
            ?: throw ParserException.createForMalformedContainer("There is no audio", null)
        extractor.init(output)

        val seekPosition = PositionHolder()
        var audioPosition = 0L
        do {
            val result = extractor.read(input, seekPosition)
            if (output.hasSampleData) audioPosition = input.position
            if (input.position - audioPosition > MAX_BYTES_WITHOUT_AUDIO) {
                throw ParserException.createForMalformedContainer("There is no more audio", null)
            }
            output.drainTo(listener)
        } while (result == Extractor.RESULT_CONTINUE)
        if (!isFile(source)) throw EOFException("The station ended the connection")
    }

    private fun withoutTitles(source: DataSource, output: AudioTrackOutput): DataSource {
        val interval = source.responseHeader("icy-metaint")?.toIntOrNull() ?: 0
        return if (interval > 0) IcyDataSource(source, interval, output::addTitle) else source
    }

    /** Whether it wasn't live, so that connecting again would only give the same audio again. */
    private fun isFile(source: DataSource): Boolean =
        source.responseHeader("Content-Length") != null && source.responseHeader("Accept-Ranges") == "bytes" &&
            (source.responseHeader("ETag") ?: source.responseHeader("Last-Modified")) != null

    private companion object {
        /** Enough for a few seconds of video. */
        const val MAX_BYTES_WITHOUT_AUDIO = 4L * 1024 * 1024
    }
}
