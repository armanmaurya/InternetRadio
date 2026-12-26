package com.armanmaurya.internetradio.core.media.recorder.backend

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.TsExtractor
import com.armanmaurya.internetradio.core.media.recorder.RecorderException
import com.armanmaurya.internetradio.core.utils.AudioFormat
import com.armanmaurya.internetradio.core.utils.AudioFormatUtils
import java.io.ByteArrayOutputStream

/**
 * Turns the pieces of an HLS stream into one plain audio file, like ffmpeg's `-c copy`: the audio
 * itself is never changed, only taken out of its wrapping.
 *
 * Joined as they are, the pieces make a poor recording. They are stamped with the station's running
 * clock, so players can wait at 0:00 or show the wrong time and length.
 */
@OptIn(UnstableApi::class)
internal class HlsAudioCopier private constructor(
    private val mimeType: String,
    val extension: String,
    private val clock: AudioClock?
) {
    /** What the file has to start with. */
    val fileStart: ByteArray get() = clock?.fileStart ?: ByteArray(0)

    /** How much audio is in the file, or null when the audio itself doesn't tell. */
    val positionMs: Long? get() = clock?.positionMs

    /**
     * The audio in [piece], ready to add to the file. [init] is the header MP4 pieces come with.
     * Throws [RecorderException.AudioChangedException] if the station switched to audio that can't go in the same file.
     */
    fun copy(init: ByteArray?, piece: ByteArray): ByteArray {
        packedAudio(piece)?.let { (format, audio) ->
            checkSame(format)
            return audio
        }
        val frames = mutableListOf<ByteArray>()
        val format = readFrames(init, piece, frames::add) ?: return ByteArray(0)
        checkSame(format.sampleMimeType)
        val adts = if (mimeType == MimeTypes.AUDIO_AAC) {
            adtsHeader(format) ?: throw RecorderException.StreamReadException("Unsupported AAC")
        } else {
            null
        }
        val audio = ByteArrayOutputStream(piece.size)
        for (frame in frames) {
            adts?.let { audio.write(it(frame.size)) }
            audio.write(if (clock != null) clock.add(frame) ?: continue else frame)
        }
        return audio.toByteArray()
    }

    /** Bytes to put at a place in the file already written, so players know its length so far. */
    fun lengthUpdate(): Pair<Long, ByteArray>? = clock?.lengthUpdate()

    /** The next piece doesn't follow on from the last one: some were missed, or the station started something else. */
    fun cut() = Unit

    private fun checkSame(newMimeType: String?) {
        if (newMimeType != mimeType) {
            throw RecorderException.AudioChangedException("from $mimeType to $newMimeType")
        }
    }

    companion object {
        private const val TS_PACKET_SIZE = 188
        private const val ID3_HEADER_SIZE = 10

        /** Null when the audio in [piece] has no plain file of its own that the app can write. */
        fun create(init: ByteArray?, piece: ByteArray): HlsAudioCopier? {
            packedAudio(piece)?.let { (mimeType, _) ->
                return HlsAudioCopier(mimeType, if (mimeType == MimeTypes.AUDIO_AAC) "aac" else "mp3", null)
            }
            val format = try { readFrames(init, piece) {} } catch (_: Exception) { null } ?: return null
            return when (val mimeType = format.sampleMimeType) {
                MimeTypes.AUDIO_AAC -> adtsHeader(format)?.let { HlsAudioCopier(mimeType, "aac", null) }
                MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> HlsAudioCopier(mimeType, "mp3", null)
                MimeTypes.AUDIO_FLAC -> format.initializationData.firstOrNull()
                    ?.let(FlacClock::create)?.let { HlsAudioCopier(mimeType, "flac", it) }
                else -> null
            }
        }

        /** For pieces that are plain audio already: its type, and the audio without the tags in front. */
        private fun packedAudio(piece: ByteArray): Pair<String, ByteArray>? {
            fun at(i: Int) = piece[i].toInt() and 0xFF
            var start = 0
            while (piece.size >= start + ID3_HEADER_SIZE &&
                at(start) == 'I'.code && at(start + 1) == 'D'.code && at(start + 2) == '3'.code
            ) {
                val size = (at(start + 6) shl 21) or (at(start + 7) shl 14) or (at(start + 8) shl 7) or at(start + 9)
                start += ID3_HEADER_SIZE + size
            }
            if (start >= piece.size) return null
            val mimeType = when (AudioFormatUtils.audioFormatFromMagicBytes(piece.copyOfRange(start, minOf(start + 4, piece.size)))) {
                AudioFormat.AAC -> MimeTypes.AUDIO_AAC
                AudioFormat.MP3 -> MimeTypes.AUDIO_MPEG
                else -> return null
            }
            return mimeType to piece.copyOfRange(start, piece.size)
        }

        private fun isTs(piece: ByteArray) =
            piece.size > TS_PACKET_SIZE && piece[0] == 0x47.toByte() && piece[TS_PACKET_SIZE] == 0x47.toByte()

        /** Takes a TS or MP4 piece apart, giving each audio frame to [onFrame]. */
        private fun readFrames(init: ByteArray?, piece: ByteArray, onFrame: (ByteArray) -> Unit): Format? {
            val extractor = when {
                isTs(piece) -> TsExtractor(TsExtractor.MODE_HLS, SubtitleParser.Factory.UNSUPPORTED)
                init != null -> FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED)
                else -> return null
            }
            val data = if (init != null) init + piece else piece
            val output = AudioOutput(onFrame = onFrame)
            extractor.init(output)
            var position = 0
            val reader = DataReader { buffer, offset, length ->
                val count = minOf(length, data.size - position)
                if (count <= 0) {
                    C.RESULT_END_OF_INPUT
                } else {
                    data.copyInto(buffer, offset, position, position + count)
                    position += count
                    count
                }
            }
            var input = DefaultExtractorInput(reader, 0, data.size.toLong())
            val seek = PositionHolder()
            while (true) {
                when (extractor.read(input, seek)) {
                    Extractor.RESULT_END_OF_INPUT -> return output.format
                    Extractor.RESULT_SEEK -> {
                        position = seek.position.toInt()
                        input = DefaultExtractorInput(reader, seek.position, data.size.toLong())
                    }
                }
            }
        }
    }
}

/** Makes the ADTS header each AAC frame needs in a file, from its AudioSpecificConfig. */
@OptIn(UnstableApi::class)
internal fun adtsHeader(format: Format): ((Int) -> ByteArray)? {
    val setup = format.initializationData.firstOrNull()?.takeIf { it.size >= 2 } ?: return null
    val bits = ((setup[0].toInt() and 0xFF) shl 8) or (setup[1].toInt() and 0xFF)
    // For HE-AAC these are of the plain AAC inside it; players find the rest by themselves
    val profile = when (val type = bits shr 11) {
        in 1..4 -> type - 1
        5, 29 -> 1
        else -> return null // Such as xHE-AAC, which ADTS can't hold
    }
    val sampleRateIndex = (bits shr 7) and 0xF
    val channels = (bits shr 3) and 0xF
    if (sampleRateIndex > 12 || channels !in 1..7) return null
    return { frameSize ->
        val size = frameSize + 7
        byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),
            ((profile shl 6) or (sampleRateIndex shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (size shr 11)).toByte(),
            (size shr 3).toByte(),
            (((size and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte()
        )
    }
}

/** Keeps the first audio track and ignores anything else. */
@OptIn(UnstableApi::class)
internal class AudioOutput(
    private val onFormat: (Format) -> Unit = {},
    private val onFrame: (ByteArray) -> Unit
) : ExtractorOutput, TrackOutput {
    var format: Format? = null
        private set
    private var audioTrack: Int? = null
    private val pending = ByteArrayOutputStream()

    override fun track(id: Int, type: Int): TrackOutput {
        if (type != C.TRACK_TYPE_AUDIO || (audioTrack ?: id) != id) return DiscardingTrackOutput()
        audioTrack = id
        return this
    }

    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) = Unit

    override fun format(format: Format) {
        this.format = format
        onFormat(format)
    }

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        val buffer = ByteArray(length)
        val count = input.read(buffer, 0, length)
        if (count > 0) pending.write(buffer, 0, count)
        return count
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        val buffer = ByteArray(length)
        data.readBytes(buffer, 0, length)
        pending.write(buffer)
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        val data = pending.toByteArray()
        val end = data.size - offset
        onFrame(data.copyOfRange(end - size, end))
        pending.reset()
        pending.write(data, end, offset)
    }
}
