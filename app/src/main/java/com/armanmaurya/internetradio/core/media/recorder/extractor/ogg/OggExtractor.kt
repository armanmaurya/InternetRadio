package com.armanmaurya.internetradio.core.media.recorder.extractor.ogg

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.VorbisUtil
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Takes the audio out of OGG streams with Vorbis, Opus or FLAC.
 *
 * Most stations start a new stream, with its own headers, for every song. Media3's extractor reads
 * only the first; this one gives each its own format, with the song's title in the metadata.
 */
@OptIn(UnstableApi::class)
internal class OggExtractor : Extractor {
    private lateinit var output: TrackOutput

    /** The stream with the audio. There can be others at the same time. */
    private var stream: LogicalStream? = null

    /** Streams at the same time all start before any of them goes on. */
    private var isAmongStarts = false

    override fun sniff(input: ExtractorInput): Boolean {
        val start = ByteArray(CAPTURE_PATTERN.size)
        return input.peekFully(start, 0, start.size, true) && start.contentEquals(CAPTURE_PATTERN)
    }

    override fun init(output: ExtractorOutput) {
        this.output = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
        output.seekMap(SeekMap.Unseekable(C.TIME_UNSET))
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        try {
            input.resetPeekPosition()
            val page = Page.peek(input)
            if (page == null) {
                input.skipFully(1)
            } else {
                input.skipFully(page.size)
                read(page)
            }
            return Extractor.RESULT_CONTINUE
        } catch (_: EOFException) {
            return Extractor.RESULT_END_OF_INPUT
        }
    }

    override fun seek(position: Long, timeUs: Long) {
        stream = null
    }

    override fun release() = Unit

    private fun read(page: Page) {
        if (page.startsStream) {
            if (!isAmongStarts || stream == null) stream = Codec.of(page)?.let { LogicalStream(page.serial, it) }
        }
        isAmongStarts = page.startsStream
        stream?.takeIf { it.serial == page.serial }?.read(page)
    }

    private inner class LogicalStream(val serial: Int, private val codec: Codec) {
        private val headers = mutableListOf<ByteArray>()
        private var hasFormat = false
        private val packet = ByteArrayOutputStream()
        private var nextSequence: Int? = null

        fun read(page: Page) {
            // Without its start a packet is useless, and so is one whose rest never came
            var isPacketWhole = !page.continuesPacket || (packet.size() > 0 && page.sequence == nextSequence)
            if (!page.continuesPacket || !isPacketWhole) packet.reset()
            nextSequence = page.sequence + 1
            page.forEachPart { data, start, length, endsPacket ->
                packet.write(data, start, length)
                if (endsPacket) {
                    if (isPacketWhole && packet.size() > 0) onPacket(packet.toByteArray())
                    packet.reset()
                    isPacketWhole = true
                }
            }
            if (!isPacketWhole) packet.reset()
        }

        private fun onPacket(packet: ByteArray) {
            if (!hasFormat && codec.isHeader(packet, headers.size)) {
                headers += packet
                return
            }
            if (!hasFormat) {
                output.format(codec.format(headers) ?: return)
                hasFormat = true
            }
            output.sampleData(ParsableByteArray(packet), packet.size)
            output.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, packet.size, 0, null)
        }
    }

    /** What OGG streams are made of: some packets of audio, or parts of them. */
    private class Page(private val bytes: ByteArray) {
        private val flags = bytes[FLAGS].toInt()
        private val tableSize = bytes[TABLE_SIZE].toInt() and 0xFF
        val serial = fieldAt(SERIAL)
        val sequence = fieldAt(SEQUENCE)
        val size get() = bytes.size
        val continuesPacket get() = flags and 1 != 0
        val startsStream get() = flags and 2 != 0

        /** Whether the data starts with [text]. */
        fun startsWith(text: String): Boolean {
            val start = HEADER_SIZE + tableSize
            return size - start >= text.length && text.indices.all { bytes[start + it] == text[it].code.toByte() }
        }

        inline fun forEachPart(action: (data: ByteArray, start: Int, length: Int, endsPacket: Boolean) -> Unit) {
            var position = HEADER_SIZE + tableSize
            for (i in 0 until tableSize) {
                val length = bytes[HEADER_SIZE + i].toInt() and 0xFF
                action(bytes, position, length, length < MAX_LACE)
                position += length
            }
        }

        private fun fieldAt(position: Int) = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(position)

        private fun isIntact(): Boolean {
            var crc = 0
            bytes.forEachIndexed { index, byte ->
                val value = if (index in CHECKSUM until CHECKSUM + 4) 0 else byte.toInt()
                crc = (crc shl 8) xor checksumTable[((crc ushr 24) xor value) and 0xFF]
            }
            return crc == fieldAt(CHECKSUM)
        }

        companion object {
            private const val FLAGS = 5
            private const val SERIAL = 14
            private const val SEQUENCE = 18
            private const val CHECKSUM = 22
            private const val TABLE_SIZE = 26
            private const val HEADER_SIZE = 27
            private const val MAX_LACE = 255

            private val checksumTable = IntArray(256) { index ->
                var crc = index shl 24
                repeat(8) { crc = if (crc < 0) (crc shl 1) xor 0x04c11db7 else crc shl 1 }
                crc
            }

            /** The page that starts here, or null if none does. */
            fun peek(input: ExtractorInput): Page? {
                val header = ByteArray(HEADER_SIZE)
                input.peekFully(header, 0, HEADER_SIZE)
                if (CAPTURE_PATTERN.indices.any { header[it] != CAPTURE_PATTERN[it] }) return null
                val table = ByteArray(header[TABLE_SIZE].toInt() and 0xFF)
                input.peekFully(table, 0, table.size)
                val data = ByteArray(table.sumOf { it.toInt() and 0xFF })
                input.peekFully(data, 0, data.size)
                return Page(header + table + data).takeIf { it.isIntact() }
            }
        }
    }

    private enum class Codec(private val start: String) {
        VORBIS("\u0001vorbis") {
            override fun isHeader(packet: ByteArray, count: Int) = packet[0].toInt() and 1 == 1
            override fun format(headers: List<ByteArray>): Format? {
                if (headers.size < 3) return null
                return format(MimeTypes.AUDIO_VORBIS, listOf(headers[0], headers[2]), comments(headers[1], 7))
            }
        },
        OPUS("OpusHead") {
            override fun isHeader(packet: ByteArray, count: Int) = count < 2
            override fun format(headers: List<ByteArray>) =
                format(MimeTypes.AUDIO_OPUS, listOf(headers[0]), comments(headers[1], 8))
        },
        FLAC("\u007FFLAC") {
            override fun isHeader(packet: ByteArray, count: Int) = packet[0] != 0xFF.toByte()
            override fun format(headers: List<ByteArray>): Format? {
                if (headers[0].size < FLAC_HEADER_END) return null
                // From "fLaC" on it's what a plain FLAC file starts with, except that more headers follow
                val header = headers[0].copyOfRange(FLAC_HEADER_START, FLAC_HEADER_END)
                header[FLAC_BLOCK_TYPE] = (header[FLAC_BLOCK_TYPE].toInt() or 0x80).toByte()
                val comments = headers.find { it[0].toInt() and 0x7F == FLAC_COMMENTS }
                return format(MimeTypes.AUDIO_FLAC, listOf(header), comments?.let { comments(it, 4) })
            }
        };

        /** Whether [packet] comes before the audio, after [count] others. */
        abstract fun isHeader(packet: ByteArray, count: Int): Boolean

        /** Null if a header is missing. */
        abstract fun format(headers: List<ByteArray>): Format?

        protected fun format(mimeType: String, initializationData: List<ByteArray>, metadata: Metadata?): Format =
            Format.Builder()
                .setContainerMimeType(MimeTypes.AUDIO_OGG)
                .setSampleMimeType(mimeType)
                .setInitializationData(initializationData)
                .setMetadata(metadata)
                .build()

        /** The title and the like, from [start] on in [packet]. Null if they can't be read, as the audio is still good. */
        protected fun comments(packet: ByteArray, start: Int): Metadata? = try {
            val data = ParsableByteArray(packet)
            data.skipBytes(start)
            data.skipBytes(data.readLittleEndianUnsignedIntToInt()) // The name of the encoder
            val count = data.readLittleEndianUnsignedIntToInt().coerceAtMost(data.bytesLeft() / Int.SIZE_BYTES)
            VorbisUtil.parseVorbisComments(List(count) { data.readString(data.readLittleEndianUnsignedIntToInt()) })
        } catch (_: RuntimeException) {
            null
        }

        companion object {
            private const val FLAC_HEADER_START = 9
            private const val FLAC_HEADER_END = 51
            private const val FLAC_BLOCK_TYPE = 4
            private const val FLAC_COMMENTS = 4

            /** Null if the stream that starts with [page] is something else. */
            fun of(page: Page): Codec? = entries.find { page.startsWith(it.start) }
        }
    }

    private companion object {
        val CAPTURE_PATTERN = "OggS".toByteArray()
    }
}
