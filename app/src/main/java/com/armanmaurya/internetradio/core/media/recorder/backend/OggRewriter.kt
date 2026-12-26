package com.armanmaurya.internetradio.core.media.recorder.backend

import androidx.annotation.OptIn
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.VorbisUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Where an OGG recording is, kept while the connection comes and goes. */
internal class OggRemuxState {
    var initialSerialNumber: Int? = null
    var lastPageSequence: Long = -1L
    var lastGranulePosition: Long = 0L
    var isInitialStream: Boolean = true

    /** The headers the file has, which the audio after them needs. */
    var codec: OggCodec? = null

    /** The length of the parts before the current headers. */
    var earlierMs: Long = 0L

    val positionMs: Long get() = earlierMs + lastGranulePosition * 1000L / (codec?.sampleRate ?: OggCodec.DEFAULT_RATE)
}

/**
 * Saves an OGG stream as one recording that starts at 0:00 and keeps time; the audio stays the same.
 *
 * Most stations start a new section, with its own headers and clock, at every song, and so does
 * every reconnection. Players stop at a second section or lose track of time, so these are joined.
 */
internal object OggRewriter {
    private const val PAGE_HEADER_SIZE = 27
    private const val CONTINUES = 0x01
    private const val STARTS = 0x02

    // Standard Ogg CRC32 polynomial: 0x04c11db7
    private val crcTable = IntArray(256) { index ->
        var crc = index shl 24
        repeat(8) { crc = if (crc < 0) (crc shl 1) xor 0x04c11db7 else crc shl 1 }
        crc
    }

    private class Page(val header: ByteArray, val table: ByteArray, val data: ByteArray) {
        private val fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        var flags: Int
            get() = header[5].toInt()
            set(value) { header[5] = value.toByte() }
        var granule: Long
            get() = fields.getLong(6)
            set(value) { fields.putLong(6, value) }
        var serial: Int
            get() = fields.getInt(14)
            set(value) { fields.putInt(14, value) }
        var sequence: Int
            get() = fields.getInt(18)
            set(value) { fields.putInt(18, value) }
        var crc: Int
            get() = fields.getInt(22)
            set(value) { fields.putInt(22, value) }
        val size get() = header.size + table.size + data.size
    }

    /** What came in since the station last sent headers, or since it reconnected. */
    private class Section(var codec: OggCodec?, var readingHeaders: Boolean) {
        val headerPages = mutableListOf<Page>()
        val headerPackets = mutableListOf<ByteArray>()
        private val packet = ByteArrayOutputStream()
        private var skipping = false

        /** The station's time where this section starts, once known. */
        var startGranule: Long? = null
        /** Samples in the packets so far, or null when that can't be told. */
        var samples: Long? = 0L

        /** The packets that end on [page]. */
        fun packetsEndingOn(page: Page): List<ByteArray> {
            if (page.flags and CONTINUES != 0 && packet.size() == 0) skipping = true // Its start was missed
            val packets = mutableListOf<ByteArray>()
            var position = 0
            for (lace in page.table) {
                val length = lace.toInt() and 0xFF
                if (!skipping) packet.write(page.data, position, length)
                position += length
                if (length < 255) {
                    if (!skipping) packets += packet.toByteArray()
                    packet.reset()
                    skipping = false
                }
            }
            return packets
        }
    }

    fun remuxStream(
        input: InputStream,
        output: OutputStream,
        scope: CoroutineScope,
        job: Job?,
        state: OggRemuxState = OggRemuxState(),
        onTrackMetadata: (String) -> Unit = {},
        onTrackMetadataWithOffset: ((String, Long) -> Unit)? = null,
        onAudioProgress: (Long) -> Unit = {},
        onBytesWritten: (Int) -> Unit
    ) {
        var section = Section(state.codec, readingHeaders = false)
        var baseGranule = state.lastGranulePosition

        fun write(page: Page, flags: Int) {
            page.flags = flags
            page.serial = state.initialSerialNumber ?: page.serial.also { state.initialSerialNumber = it }
            page.sequence = (++state.lastPageSequence).toInt()
            page.crc = 0
            page.crc = crcOf(page)
            output.write(page.header)
            output.write(page.table)
            output.write(page.data)
            onBytesWritten(page.size)
        }

        try {
            while (scope.isActive && (job == null || job.isActive)) {
                val page = readPage(input) ?: return

                extractOggTrackTitle(page.data, page.data.size)?.let { title ->
                    onTrackMetadata(title)
                    onTrackMetadataWithOffset?.invoke(title, state.positionMs)
                }

                if (page.flags and STARTS != 0) {
                    section = Section(null, readingHeaders = true)
                    baseGranule = state.lastGranulePosition
                }

                if (section.readingHeaders) {
                    section.headerPages += page
                    section.headerPackets += section.packetsEndingOn(page)
                    val codec = OggCodec.fromHeaders(section.headerPackets) ?: continue
                    section.readingHeaders = false
                    section.codec = codec
                    val current = state.codec
                    if (current == null || !current.canContinueWith(codec)) {
                        if (current != null) {
                            // The sound settings changed: a new part of the file, as OGG allows
                            state.earlierMs = state.positionMs
                            state.initialSerialNumber = null
                            state.lastPageSequence = -1L
                            state.lastGranulePosition = 0L
                            baseGranule = 0L
                        }
                        section.headerPages.forEachIndexed { index, headerPage ->
                            if (index == 0) codec.clearLength(headerPage.data)
                            write(headerPage, (headerPage.flags and CONTINUES) or (if (index == 0) STARTS else 0))
                        }
                    } else {
                        codec.continueFrom(current)
                    }
                    state.codec = codec
                    section.headerPages.clear()
                    continue
                }

                for (packet in section.packetsEndingOn(page)) {
                    val count = section.codec?.samplesIn(packet)
                    section.samples = section.samples?.let { sum -> count?.let { sum + it } }
                }
                val granule = page.granule
                if (granule != -1L) { // -1 when no packet ends on this page
                    val start = section.startGranule
                        ?: (granule - (section.samples ?: 0L)).also { section.startGranule = it }
                    state.lastGranulePosition = (baseGranule + granule - start).coerceAtLeast(state.lastGranulePosition)
                    page.granule = state.lastGranulePosition
                }
                // Players stop at an end mark, and there may always be another section
                write(page, page.flags and CONTINUES)
                if (state.lastGranulePosition > 0) onAudioProgress(state.positionMs)
            }
        } finally {
            state.isInitialStream = false
        }
    }

    /** The next page, skipping anything that isn't one, or null at the end of the stream. */
    private fun readPage(input: InputStream): Page? {
        var last4 = 0
        while (last4 != 0x4F676753) { // "OggS"
            val byte = input.read()
            if (byte == -1) return null
            last4 = (last4 shl 8) or byte
        }
        val header = ByteArray(PAGE_HEADER_SIZE)
        "OggS".toByteArray().copyInto(header)
        if (!readFully(input, header, 4)) return null
        val table = ByteArray(header[26].toInt() and 0xFF)
        if (!readFully(input, table)) return null
        val data = ByteArray(table.sumOf { it.toInt() and 0xFF })
        if (!readFully(input, data)) return null
        return Page(header, table, data)
    }

    private fun readFully(input: InputStream, buffer: ByteArray, from: Int = 0): Boolean {
        var position = from
        while (position < buffer.size) {
            val count = input.read(buffer, position, buffer.size - position)
            if (count == -1) return false
            position += count
        }
        return true
    }

    private fun crcOf(page: Page): Int {
        var crc = 0
        for (part in arrayOf(page.header, page.table, page.data)) {
            for (byte in part) crc = (crc shl 8) xor crcTable[((crc ushr 24) xor byte.toInt()) and 0xFF]
        }
        return crc
    }

    internal fun extractOggTrackTitle(data: ByteArray, length: Int): String? {
        if (length < 16) return null
        val commentOffset = when {
            length >= 15 &&
                data[0] == 0x03.toByte() &&
                data[1] == 'v'.code.toByte() &&
                data[2] == 'o'.code.toByte() &&
                data[3] == 'r'.code.toByte() &&
                data[4] == 'b'.code.toByte() &&
                data[5] == 'i'.code.toByte() &&
                data[6] == 's'.code.toByte() -> 7
            length >= 16 &&
                data[0] == 'O'.code.toByte() &&
                data[1] == 'p'.code.toByte() &&
                data[2] == 'u'.code.toByte() &&
                data[3] == 's'.code.toByte() &&
                data[4] == 'T'.code.toByte() &&
                data[5] == 'a'.code.toByte() &&
                data[6] == 'g'.code.toByte() &&
                data[7] == 's'.code.toByte() -> 8
            else -> return null
        }

        return try {
            val buf = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN)
            buf.position(commentOffset)
            if (buf.remaining() < 4) return null
            val vendorLen = buf.int
            if (vendorLen < 0 || buf.remaining() < vendorLen + 4) return null
            buf.position(buf.position() + vendorLen)

            val commentCount = buf.int
            if (commentCount <= 0 || commentCount > 256) return null

            var title: String? = null
            var artist: String? = null

            for (i in 0 until commentCount) {
                if (buf.remaining() < 4) break
                val cLen = buf.int
                if (cLen < 0 || buf.remaining() < cLen) break
                val comment = String(data, buf.position(), cLen, Charsets.UTF_8)
                buf.position(buf.position() + cLen)

                when {
                    comment.startsWith("TITLE=", ignoreCase = true) -> {
                        title = comment.substring(6).trim().takeIf { it.isNotBlank() }
                    }
                    comment.startsWith("ARTIST=", ignoreCase = true) -> {
                        artist = comment.substring(7).trim().takeIf { it.isNotBlank() }
                    }
                }
            }

            when {
                !artist.isNullOrBlank() && !title.isNullOrBlank() -> "$artist - $title"
                !title.isNullOrBlank() -> title
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** What an OGG section's headers say about its audio. */
@OptIn(UnstableApi::class)
internal class OggCodec private constructor(
    private val kind: Kind,
    /** Has to be the same for audio to go on under the same headers. */
    private val settings: List<Byte>,
    val sampleRate: Long,
    private val vorbis: Vorbis? = null
) {
    private enum class Kind { VORBIS, OPUS, FLAC, OTHER }

    private class Vorbis(val header: VorbisUtil.VorbisIdHeader, val modes: Array<VorbisUtil.Mode>) {
        var previousBlock = 0
    }

    fun canContinueWith(other: OggCodec) = kind == other.kind && (kind == Kind.OTHER || settings == other.settings)

    /** For audio that comes right after that of [earlier], under its headers. */
    fun continueFrom(earlier: OggCodec) {
        vorbis?.previousBlock = earlier.vorbis?.previousBlock ?: 0
    }

    /** How long [packet] plays after the one before it, in samples, or null if unknown. */
    fun samplesIn(packet: ByteArray): Long? {
        if (packet.isEmpty()) return 0L
        val first = packet[0].toInt() and 0xFF
        return when (kind) {
            Kind.OPUS -> {
                val config = first shr 3
                val frameSamples = when {
                    config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
                    config < 16 -> 480 shl (config and 1)
                    else -> 120 shl (config and 3)
                }
                val frames = when (first and 3) {
                    0 -> 1
                    1, 2 -> 2
                    else -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
                }
                (frameSamples * frames).toLong()
            }
            Kind.FLAC -> FlacFrameHeader.read(packet)?.blockSize?.toLong()
            Kind.VORBIS -> vorbis?.run {
                val block = VorbisUtil.getPacketBlockSize(packet[0], header, modes)
                // Blocks overlap, so the first one only prepares the next
                val samples = VorbisUtil.getSampleCountInPacket(block, previousBlock, previousBlock != 0)
                previousBlock = block
                samples.toLong()
            }
            Kind.OTHER -> null
        }
    }

    /** FLAC can name the length of one song, which is wrong for a recording; 0 means unknown. */
    fun clearLength(firstPage: ByteArray) {
        if (kind != Kind.FLAC) return
        FlacClock.clearLength(firstPage, FLAC_STREAM_INFO)
    }

    companion object {
        const val DEFAULT_RATE = 48_000L
        private const val FLAC_STREAM_INFO = 17
        private const val OTHER_HEADERS = 3

        /** Null until [packets] has all the headers. */
        fun fromHeaders(packets: List<ByteArray>): OggCodec? {
            val first = packets.firstOrNull() ?: return null
            return when {
                first.startsWith("\u0001vorbis") && first.size >= 30 -> if (packets.size >= 3) vorbis(first, packets[2]) else null
                first.startsWith("OpusHead") && first.size >= 19 -> if (packets.size >= 2) {
                    // How much to skip at the start and the original rate don't matter further on
                    OggCodec(Kind.OPUS, first.asList().filterIndexed { i, _ -> i !in 10..15 }, DEFAULT_RATE)
                } else {
                    null
                }
                first.startsWith("\u007FFLAC") && first.size >= FLAC_STREAM_INFO + 34 -> {
                    // The last of FLAC's headers is marked
                    val lastHeader = if (packets.size == 1) first[FLAC_STREAM_INFO - 4] else packets.last().firstOrNull() ?: 0
                    if (lastHeader >= 0) return null
                    fun at(i: Int) = first[FLAC_STREAM_INFO + i].toInt() and 0xFF
                    val rate = (at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)
                    val settings = listOf(0, 1, 2, 3, 10, 11, 12).map { at(it).toByte() } + (at(13) and 0xF0).toByte()
                    OggCodec(Kind.FLAC, settings, rate.toLong().coerceAtLeast(1))
                }
                else -> if (packets.size >= OTHER_HEADERS) OggCodec(Kind.OTHER, emptyList(), DEFAULT_RATE) else null
            }
        }

        private fun vorbis(first: ByteArray, setup: ByteArray): OggCodec {
            val settings = first.asList() + setup.asList()
            return try {
                val header = VorbisUtil.readVorbisIdentificationHeader(ParsableByteArray(first))
                val modes = VorbisUtil.readVorbisModes(ParsableByteArray(setup), header.channels)
                OggCodec(
                    Kind.VORBIS, settings, header.sampleRate.toLong().coerceAtLeast(1),
                    Vorbis(header, modes)
                )
            } catch (_: Exception) {
                OggCodec(Kind.VORBIS, settings, DEFAULT_RATE)
            }
        }

        private fun ByteArray.startsWith(text: String) =
            size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }
    }
}
