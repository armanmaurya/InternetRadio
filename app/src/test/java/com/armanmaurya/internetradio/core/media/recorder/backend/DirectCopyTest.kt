package com.armanmaurya.internetradio.core.media.recorder.backend

import android.net.Uri
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.flac.FlacExtractor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Stations that send OGG or FLAC: the same audio has to come out, as one file that keeps time. */
@RunWith(RobolectricTestRunner::class)
class DirectCopyTest {

    private class Page(val flags: Int, val granule: Long, val table: List<Int>, val data: ByteArray)

    private fun file(name: String) = javaClass.getResource("/direct/$name")!!.readBytes()

    /** Like a connection that drops in the middle of the data. */
    private fun ByteArray.dropped() = copyOf(size * 8 / 10 + 13)

    private fun pages(ogg: ByteArray): List<Page> {
        val buffer = ByteBuffer.wrap(ogg).order(ByteOrder.LITTLE_ENDIAN)
        val pages = mutableListOf<Page>()
        while (buffer.remaining() >= 27) {
            val start = buffer.position()
            assertEquals("OggS", String(ogg, start, 4))
            val table = List(ogg[start + 26].toInt() and 0xFF) { ogg[start + 27 + it].toInt() and 0xFF }
            val data = start + 27 + table.size
            if (data + table.sum() > ogg.size) break
            pages += Page(ogg[start + 5].toInt(), buffer.getLong(start + 6), table, ogg.copyOfRange(data, data + table.sum()))
            buffer.position(data + table.sum())
        }
        return pages
    }

    private fun packets(ogg: ByteArray): List<List<Byte>> {
        val packets = mutableListOf<List<Byte>>()
        var packet = emptyList<Byte>()
        for (page in pages(ogg)) {
            if (page.flags and 1 == 0) packet = emptyList()
            var position = 0
            for (length in page.table) {
                packet = packet + page.data.asList().subList(position, position + length)
                position += length
                if (length < 255) {
                    packets += packet
                    packet = emptyList()
                }
            }
        }
        return packets
    }

    private fun recordOgg(vararg connections: ByteArray): ByteArray = runBlocking {
        val state = OggRemuxState()
        val output = ByteArrayOutputStream()
        for (connection in connections) {
            OggRewriter.remuxStream(connection.inputStream(), output, this, null, state) {}
        }
        output.toByteArray()
    }

    private fun checkOgg(codec: String, headers: Int) {
        val first = file("${codec}_1.ogg")
        val second = file("${codec}_2.ogg")
        val cut = first.dropped()

        // Two songs, then the connection drops and comes back
        val saved = recordOgg(first + second + cut, second)

        val audio = listOf(first, second, cut, second).flatMap { packets(it).drop(headers) }
        assertEquals(packets(first).drop(1).take(headers - 1), packets(saved).drop(1).take(headers - 1))
        assertTrue("The audio changed", audio == packets(saved).drop(headers))

        val pages = pages(saved)
        assertEquals("Only one start", listOf(0), pages.indices.filter { pages[it].flags and 2 != 0 })
        assertTrue("No end in the middle", pages.none { it.flags and 4 != 0 })
        val times = pages.map { it.granule }.filter { it != -1L }
        assertEquals(times.sorted(), times)
        // 3 songs of 1 s and the part before the drop, at 48 kHz
        assertTrue("${times.last()} samples", times.last() in 150_000L..192_000L)
    }

    @Test
    fun `Vorbis songs and reconnections become one recording`() = checkOgg("vorbis", headers = 3)

    @Test
    fun `Opus songs and reconnections become one recording`() = checkOgg("opus", headers = 2)

    @Test
    fun `FLAC in OGG becomes one recording`() = checkOgg("flac", headers = 2)

    @Test
    fun `OGG starts at 0 when the station has been on for days`() {
        val song = file("opus_1.ogg")
        val days = 48_000L * 60 * 60 * 24 * 3
        val running = song.copyOf()
        val buffer = ByteBuffer.wrap(running).order(ByteOrder.LITTLE_ENDIAN)
        var position = 0
        for (page in pages(song)) {
            if (page.granule > 0) buffer.putLong(position + 6, page.granule + days)
            position += 27 + page.table.size + page.data.size
        }
        assertEquals(pages(recordOgg(song)).map { it.granule }, pages(recordOgg(running)).map { it.granule })
    }

    /** The frames of [flac], without the numbers and checksums around the audio, and their times. */
    private fun flacFrames(flac: ByteArray): Pair<List<List<Byte>>, List<Long>> {
        val frames = mutableListOf<List<Byte>>()
        val times = mutableListOf<Long>()
        val output = AudioOutput { frame ->
            val header = FlacFrameHeader.read(frame) ?: return@AudioOutput
            frames += frame.asList().subList(header.end + 1, frame.size - 2)
            times += header.blockSize.toLong()
        }
        val extractor = FlacExtractor()
        extractor.init(output)
        val source = ByteArrayDataSource(flac).apply { open(DataSpec(Uri.EMPTY)) }
        val input = DefaultExtractorInput(source, 0, flac.size.toLong())
        val seek = PositionHolder()
        while (extractor.read(input, seek) == Extractor.RESULT_CONTINUE) Unit
        return frames to times
    }

    @Test
    fun `plain FLAC goes on after a reconnection and knows its length`() {
        val station = file("plain.flac")
        val saved = ByteArrayOutputStream()
        var length = 0L
        val copier = FlacStreamCopier(saved) { position, bytes ->
            assertEquals(21, position)
            length = bytes.fold(0L) { sum, byte -> (sum shl 8) or (byte.toLong() and 0xFF) } and 0xFFFFFFFFF
        }
        copier.copy(station.dropped().inputStream(), { true }) {}
        val beforeDrop = flacFrames(saved.toByteArray()).first
        copier.copy(station.inputStream(), { true }) {}

        val (frames, sizes) = flacFrames(saved.toByteArray())
        val stationFrames = flacFrames(station).first
        assertTrue(beforeDrop.size in 10..stationFrames.size)
        assertTrue("The audio changed", beforeDrop + stationFrames == frames)
        assertEquals(sizes.sum(), length)
        assertEquals("One header", 1, String(saved.toByteArray(), Charsets.ISO_8859_1).split("fLaC").size - 1)
    }
}
