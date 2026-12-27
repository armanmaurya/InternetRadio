package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.VorbisUtil
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes OGG files with Vorbis or Opus.
 *
 * Most stations start a new OGG stream, with its own headers and clock, for every song, and so does
 * every reconnection. Players stop at the second one or lose track of time, so all the audio goes
 * into a single stream that starts at 0:00.
 */
@OptIn(UnstableApi::class)
internal class OggMuxer private constructor(private val codec: Codec, private val output: SeekableMuxerOutput) : Muxer {
    /** How much audio is in the packets so far, which OGG calls the granule position. */
    private var samples = 0L

    // The page being filled
    private val table = ByteArrayOutputStream()
    private val data = ByteArrayOutputStream()
    private var pageGranule = NO_PACKET_ENDS
    private var pageStartSamples = 0L
    private var continuesPacket = false
    private var pageSequence = 0

    override val durationUs: Long get() = samples * C.MICROS_PER_SECOND / codec.sampleRate

    init {
        // The first header is on a page of its own, and the audio starts on a new one
        codec.headers.forEachIndexed { index, header ->
            addPacket(header)
            if (index == 0 || index == codec.headers.size - 1) writePage()
        }
    }

    override fun canContinueWith(format: Format) = Codec.create(format)?.settings == codec.settings

    override fun writeSampleData(format: Format, data: ByteArray) {
        if (data.isEmpty()) return
        samples += codec.samplesIn(data)
        addPacket(data)
        if (samples - pageStartSamples >= codec.sampleRate || this.data.size() >= FULL_PAGE_SIZE) writePage()
    }

    override fun close() {
        if (table.size() > 0) writePage(isLast = true)
    }

    private fun addPacket(packet: ByteArray) {
        var position = 0
        do {
            if (table.size() == MAX_TABLE_SIZE) {
                writePage()
                continuesPacket = position > 0
            }
            val length = minOf(packet.size - position, MAX_LACE)
            table.write(length)
            data.write(packet, position, length)
            position += length
        } while (length == MAX_LACE) // A shorter one, even of 0, ends the packet
        pageGranule = samples
    }

    private fun writePage(isLast: Boolean = false) {
        val page = ByteBuffer.allocate(HEADER_SIZE + table.size() + data.size()).order(ByteOrder.LITTLE_ENDIAN)
        page.put("OggS".toByteArray())
        page.put(0) // Version
        page.put(((if (continuesPacket) 1 else 0) or (if (pageSequence == 0) 2 else 0) or (if (isLast) 4 else 0)).toByte())
        page.putLong(pageGranule)
        page.putInt(SERIAL_NUMBER)
        page.putInt(pageSequence++)
        page.putInt(0) // The checksum, which is over the page as it is now
        page.put(table.size().toByte())
        page.put(table.toByteArray())
        page.put(data.toByteArray())
        page.putInt(CHECKSUM_POSITION, checksum(page.array()))
        output.write(page.array())

        table.reset()
        data.reset()
        pageGranule = NO_PACKET_ENDS
        pageStartSamples = samples
        continuesPacket = false
    }

    /** What the station's headers say about its audio. */
    private abstract class Codec(
        val sampleRate: Int,
        /** Has to be the same for audio to go on under the same headers. */
        val settings: List<Byte>,
        val headers: List<ByteArray>
    ) {
        /** How long [packet] plays after the one before it. */
        abstract fun samplesIn(packet: ByteArray): Int

        companion object {
            /** Null if [format] is something else, or its headers aren't whole. */
            fun create(format: Format): Codec? = try {
                when (format.sampleMimeType) {
                    MimeTypes.AUDIO_VORBIS -> Vorbis(format.initializationData[0], format.initializationData[1])
                    MimeTypes.AUDIO_OPUS -> Opus(format.initializationData[0])
                    else -> null
                }
            } catch (_: Exception) {
                null
            }

            /** The header for a song's title and the like, left empty as a recording is of many songs. */
            fun commentHeader(start: String, end: ByteArray = ByteArray(0)): ByteArray =
                start.toByteArray(Charsets.ISO_8859_1) + ByteArray(8) + end // No name of an encoder, and 0 comments
        }
    }

    private class Vorbis(identification: ByteArray, setup: ByteArray) : Codec(
        sampleRate = VorbisUtil.readVorbisIdentificationHeader(ParsableByteArray(identification)).sampleRate,
        // The bitrates in between only say what to expect
        settings = identification.take(16) + identification.drop(28) + setup.asList(),
        headers = listOf(identification, commentHeader("\u0003vorbis", end = byteArrayOf(1)), setup)
    ) {
        private val header = VorbisUtil.readVorbisIdentificationHeader(ParsableByteArray(identification))
        private val modes = VorbisUtil.readVorbisModes(ParsableByteArray(setup), header.channels)
        private var previousBlock = 0

        override fun samplesIn(packet: ByteArray): Int {
            val block = VorbisUtil.getPacketBlockSize(packet[0], header, modes)
            // Blocks overlap, so the first one only prepares the next
            val samples = VorbisUtil.getSampleCountInPacket(block, previousBlock, previousBlock != 0)
            previousBlock = block
            return samples
        }
    }

    private class Opus(head: ByteArray) : Codec(
        sampleRate = 48_000, // Always, whatever the original was
        // How much to skip at the start and the original's rate don't matter further on
        settings = head.asList().filterIndexed { index, _ -> index !in 10..15 },
        headers = listOf(head, commentHeader("OpusTags"))
    ) {
        init {
            require(head.size >= 19 && head.decodeToString(0, 8) == "OpusHead")
        }

        override fun samplesIn(packet: ByteArray): Int {
            val first = packet[0].toInt() and 0xFF
            val kind = first shr 3
            val frameSamples = when {
                kind < 12 -> intArrayOf(480, 960, 1920, 2880)[kind and 3]
                kind < 16 -> 480 shl (kind and 1)
                else -> 120 shl (kind and 3)
            }
            val frames = when (first and 3) {
                0 -> 1
                1, 2 -> 2
                else -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
            }
            return frameSamples * frames
        }
    }

    companion object Factory : Muxer.Factory {
        private const val HEADER_SIZE = 27
        private const val CHECKSUM_POSITION = 22
        private const val SERIAL_NUMBER = 1 // There is only one stream
        private const val MAX_TABLE_SIZE = 255
        private const val MAX_LACE = 255
        private const val FULL_PAGE_SIZE = 4096
        private const val NO_PACKET_ENDS = -1L

        private val checksumTable = IntArray(256) { index ->
            var crc = index shl 24
            repeat(8) { crc = if (crc < 0) (crc shl 1) xor 0x04c11db7 else crc shl 1 }
            crc
        }

        override fun getFileExtension(format: Format): String? = Codec.create(format)?.let { "ogg" }

        override fun create(format: Format, output: SeekableMuxerOutput): Muxer =
            OggMuxer(requireNotNull(Codec.create(format)), output)

        private fun checksum(page: ByteArray): Int =
            page.fold(0) { crc, byte -> (crc shl 8) xor checksumTable[((crc ushr 24) xor byte.toInt()) and 0xFF] }
    }
}
