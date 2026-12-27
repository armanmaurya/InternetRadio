package com.armanmaurya.internetradio.core.media.recorder.extractor

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.MpegAudioUtil
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.emsg.EventMessageDecoder
import androidx.media3.extractor.metadata.id3.Id3Decoder
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.nio.ByteBuffer

/**
 * Keeps the audio frames and song titles that an extractor finds, in their order, until they are
 * asked for. Of several audio tracks it takes the first.
 */
@OptIn(UnstableApi::class)
internal class AudioTrackOutput : ExtractorOutput {

    interface Listener {
        /** [data] is one frame of audio. */
        suspend fun onSampleData(format: Format, data: ByteArray)

        /** The song that starts here, which may be the same one as before. */
        suspend fun onTitle(title: String)
    }

    private sealed interface Item
    private class SampleData(val format: Format, val data: ByteArray) : Item
    private class Title(val text: String) : Item

    private val items = ArrayDeque<Item>()
    private val audioTrack = AudioTrack()
    private var audioTrackId: Int? = null

    val hasSampleData: Boolean get() = items.any { it is SampleData }
    val hasTitle: Boolean get() = items.any { it is Title }

    override fun track(id: Int, type: Int): TrackOutput = when {
        type == C.TRACK_TYPE_METADATA -> MetadataTrack()
        type == C.TRACK_TYPE_AUDIO && (audioTrackId ?: id) == id -> {
            audioTrackId = id
            audioTrack
        }
        else -> DiscardingTrackOutput()
    }

    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) = Unit

    /** Adds a title that was found elsewhere. */
    fun addTitle(title: String) {
        items += Title(title)
    }

    /** Adds the title in [metadata], if there is one. */
    fun addTitle(metadata: Metadata) {
        val song = MediaMetadata.Builder().populateFromMetadata(metadata).build()
        val title = song.title?.trim()
        if (title.isNullOrEmpty()) return
        val artist = song.artist?.trim()
        addTitle(if (artist.isNullOrEmpty()) "$title" else "$artist - $title")
    }

    suspend fun drainTo(listener: Listener) {
        while (items.isNotEmpty()) {
            when (val item = items.removeFirst()) {
                is SampleData -> listener.onSampleData(item.format, item.data)
                is Title -> listener.onTitle(item.text)
            }
        }
    }

    fun clear() = items.clear()

    private inner class AudioTrack : Track() {
        private lateinit var format: Format
        private val mpegHeader = MpegAudioUtil.Header()

        override fun format(format: Format) {
            this.format = format
            format.metadata?.let(::addTitle)
        }

        override fun onSample(data: ByteArray) {
            if (format.sampleMimeType in MPEG_AUDIO) updateSampleRate(data)
            items += SampleData(format, data)
        }

        /** Extractors only tell the one of the first frame, but adverts can have another. */
        private fun updateSampleRate(frame: ByteArray) {
            if (frame.size < Int.SIZE_BYTES || !mpegHeader.setForHeaderData(ByteBuffer.wrap(frame).int)) return
            if (mpegHeader.sampleRate != format.sampleRate) format = format.buildUpon().setSampleRate(mpegHeader.sampleRate).build()
        }
    }

    private inner class MetadataTrack : Track() {
        /** MP4 has tags in messages, and everything else has them as they are. */
        private var isEventMessage = false

        override fun format(format: Format) {
            isEventMessage = format.sampleMimeType == MimeTypes.APPLICATION_EMSG
        }

        override fun onSample(data: ByteArray) {
            val tag = if (isEventMessage) EventMessageDecoder().decode(ParsableByteArray(data)).wrappedMetadataBytes else data
            if (tag != null) Id3Decoder().decode(tag, tag.size)?.let(::addTitle)
        }
    }

    /** Puts samples together from the parts that extractors give them in. */
    private abstract class Track : TrackOutput {
        private val pending = ByteArrayOutputStream()

        abstract fun onSample(data: ByteArray)

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val part = ByteArray(length)
            val count = input.read(part, 0, length)
            if (count == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return count
                throw EOFException()
            }
            pending.write(part, 0, count)
            return count
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            val part = ByteArray(length)
            data.readBytes(part, 0, length)
            pending.write(part, 0, length)
        }

        /** The sample is the last [size] bytes, except for [offset] bytes that are the start of the next one. */
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            val data = pending.toByteArray()
            val end = data.size - offset
            pending.reset()
            pending.write(data, end, offset)
            onSample(data.copyOfRange(end - size, end))
        }
    }

    private companion object {
        val MPEG_AUDIO = setOf(MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L1, MimeTypes.AUDIO_MPEG_L2)
    }
}
