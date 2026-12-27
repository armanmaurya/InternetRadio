package com.armanmaurya.internetradio.core.media.recorder.testutil

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.ByteArrayOutputStream

/** A recording from src/test/resources, such as `direct/plain.mp3`. */
internal fun sampleFile(name: String): ByteArray = Samples::class.java.getResource("/$name")!!.readBytes()

/** What one of Media3's extractors, which players use, finds in a file. */
internal class Samples private constructor() : ExtractorOutput, TrackOutput {
    lateinit var format: Format
    val frames = mutableListOf<List<Byte>>()
    val timesUs = mutableListOf<Long>()

    /** Which of the [frames] don't need the ones before them. */
    val keyFrames = mutableListOf<Int>()
    var durationUs = C.TIME_UNSET
    private val data = ByteArrayOutputStream()

    override fun track(id: Int, type: Int) = if (type == C.TRACK_TYPE_AUDIO) this else DiscardingTrackOutput()
    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) { durationUs = seekMap.durationUs }
    override fun format(format: Format) { this.format = format }

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        val buffer = ByteArray(length)
        return input.read(buffer, 0, length).also { if (it > 0) data.write(buffer, 0, it) }
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        this.data.write(ByteArray(length).also { data.readBytes(it, 0, length) })
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        val all = data.toByteArray()
        if (flags and C.BUFFER_FLAG_KEY_FRAME != 0) keyFrames += frames.size
        frames += all.copyOfRange(all.size - offset - size, all.size - offset).asList()
        timesUs += timeUs
        data.reset()
        data.write(all, all.size - offset, offset)
    }

    companion object {
        fun read(file: ByteArray, extractor: Extractor): Samples {
            val samples = Samples()
            val source = ByteArrayDataSource(file)
            extractor.init(samples)
            val seek = PositionHolder()
            fun openAt(position: Long): DefaultExtractorInput {
                source.open(DataSpec(Uri.EMPTY, position, C.LENGTH_UNSET.toLong()))
                return DefaultExtractorInput(source, position, file.size.toLong())
            }
            var input = openAt(0)
            while (true) {
                when (extractor.read(input, seek)) {
                    Extractor.RESULT_END_OF_INPUT -> return samples
                    Extractor.RESULT_SEEK -> input = openAt(seek.position)
                }
            }
        }
    }
}
