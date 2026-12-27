package com.armanmaurya.internetradio.core.media.recorder.extractor

import android.util.SparseArray
import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.flv.FlvExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.PesReader
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import com.armanmaurya.internetradio.core.media.recorder.extractor.ogg.OggExtractor
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsExtractor
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsReader
import java.io.EOFException

/** Chooses the extractor for a stream by looking at how it starts. */
@OptIn(UnstableApi::class)
internal class AudioExtractorsFactory {

    /**
     * The extractor for [input], or null if there is none.
     *
     * [contentType] is what the station calls it, which is often wrong, so it only decides what to look for first.
     */
    fun createExtractor(input: ExtractorInput, contentType: String?): Extractor? {
        val likely = KEYWORDS.entries.find { (keyword, _) -> contentType?.contains(keyword, ignoreCase = true) == true }?.value
        // MP3 comes last, as telling that something isn't MP3 takes the most data
        val extractors = listOf(
            OggExtractor(),
            FlacExtractor(),
            FlvExtractor(),
            TsExtractor(
                TsExtractor.MODE_HLS, 0, SubtitleParser.Factory.UNSUPPORTED, TimestampAdjuster(0),
                TsReaders(), TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES
            ),
            FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED, FragmentedMp4Extractor.FLAG_ENABLE_EMSG_TRACK),
            AdtsExtractor(),
            // Otherwise a jingle that says how long it is would end the stream
            Mp3Extractor().apply { disableSeeking() }
        )
        return extractors.sortedByDescending { it.javaClass == likely }.find { it.recognizes(input) }?.let(::SafeExtractor)
    }

    private fun Extractor.recognizes(input: ExtractorInput): Boolean = try {
        sniff(input)
    } catch (_: EOFException) {
        false // It ends before this one can tell
    } catch (_: RuntimeException) {
        false
    } finally {
        input.resetPeekPosition()
    }

    /** Media3's extractors expect files without mistakes, and can throw anything when there are some. */
    private class SafeExtractor(private val extractor: Extractor) : Extractor by extractor {
        override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int = try {
            extractor.read(input, seekPosition)
        } catch (e: RuntimeException) {
            throw malformed(e)
        } catch (e: OutOfMemoryError) {
            // It asked for far too much, as a damaged size can be any number
            throw malformed(e)
        }

        private fun malformed(cause: Throwable) = ParserException.createForMalformedContainer("The audio is damaged", cause)

        override fun getUnderlyingImplementation(): Extractor = extractor
    }

    /** For the audio and tags in TS. Anything else in it, such as video, is left out. */
    private class TsReaders : TsPayloadReader.Factory {
        private val defaultReaders = DefaultTsPayloadReaderFactory()

        override fun createInitialPayloadReaders() = SparseArray<TsPayloadReader>()

        override fun createPayloadReader(streamType: Int, esInfo: TsPayloadReader.EsInfo): TsPayloadReader? =
            when (streamType) {
                TsExtractor.TS_STREAM_TYPE_AAC_ADTS -> PesReader(AdtsReader())
                TsExtractor.TS_STREAM_TYPE_AAC_LATM,
                TsExtractor.TS_STREAM_TYPE_MPA,
                TsExtractor.TS_STREAM_TYPE_MPA_LSF,
                TsExtractor.TS_STREAM_TYPE_ID3 -> defaultReaders.createPayloadReader(streamType, esInfo)
                else -> null
            }
    }

    private companion object {
        val KEYWORDS = mapOf(
            "ogg" to OggExtractor::class.java,
            "opus" to OggExtractor::class.java,
            "flac" to FlacExtractor::class.java,
            "flv" to FlvExtractor::class.java,
            "mp2t" to TsExtractor::class.java,
            "mp4" to FragmentedMp4Extractor::class.java,
            "aac" to AdtsExtractor::class.java,
            "mpeg" to Mp3Extractor::class.java,
            "mp3" to Mp3Extractor::class.java
        )
    }
}
