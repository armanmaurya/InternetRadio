package com.armanmaurya.internetradio.core.media.recorder.hls

import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Util
import androidx.media3.extractor.mp3.Mp3Extractor
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsExtractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.Extraction
import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.id3Tag
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
class HlsSegmentExtractorTest {

    private val extractor = HlsSegmentExtractor(AudioExtractorsFactory())
    private val found = Extraction()

    /** Returns whether there was audio in it. */
    private fun add(segment: ByteArray, initializationData: ByteArray? = null, position: Long = 0): Boolean = runBlocking {
        val output = extractor.extract(segment, initializationData, position)
        output.hasSampleData.also { output.drainTo(found) }
    }

    /** The frames of the pieces in `hls/`, as ffmpeg gets them. */
    private val aacFrames = extract(AdtsExtractor(), sampleFile("hls/ts_copy.aac")).frames
    private val mp3 = sampleFile("direct/plain.mp3")
    private val mp3Frames = extract(Mp3Extractor(Mp3Extractor.FLAG_DISABLE_ID3_METADATA), mp3).frames

    @Test
    fun `pieces in TS become whole again`() {
        assertTrue(add(sampleFile("hls/ts_0.ts")))
        assertTrue(add(sampleFile("hls/ts_1.ts")))
        assertEquals(aacFrames, found.frames)
        assertEquals("It's still the same audio", 1, found.formats.size)
    }

    @Test
    fun `pieces in MP4 become whole again`() {
        add(sampleFile("hls/aac_0.m4s"), sampleFile("hls/aac_init.mp4"))
        add(sampleFile("hls/aac_1.m4s"), sampleFile("hls/aac_init.mp4"))
        // In MP4 the frames have no headers
        assertEquals(extract(AdtsExtractor(), sampleFile("hls/mp4_copy.aac")).frames.map { it.drop(7) }, found.frames)
        assertEquals("The same header isn't a change", 1, found.formats.size)
    }

    @Test
    fun `pieces can be cut anywhere, also in the middle of a frame`() {
        for ((stream, frames) in listOf(mp3 to mp3Frames, sampleFile("hls/ts_copy.aac") to aacFrames)) {
            val start = stream.size - frames.sumOf { it.size }
            val middle = start + frames.take(8).sumOf { it.size }
            for (cut in middle - 5..middle + 5) {
                found.frames.clear()
                add(stream.copyOfRange(start + 50, cut))
                add(stream.copyOfRange(cut, stream.size))
                assertEquals("Cut at $cut", frames.drop(1), found.frames)
                extractor.reset()
            }
        }
    }

    @Test
    fun `an MP3 piece can start with a frame that only says how long it is`() {
        val frames = mp3Frames.map { it.toByteArray() }
        val info = frames[0].copyOf().also { frame ->
            frame.fill(0, 4)
            "Info".toByteArray().copyInto(frame, 36)
        }
        add(frames.take(8).fold(info) { piece, frame -> piece + frame })
        add(frames.drop(8).reduce { piece, frame -> piece + frame })
        assertEquals(mp3Frames, found.frames)
    }

    @Test
    fun `tags in front of the audio are left out, but not their titles`() {
        val (first, second) = sampleFile("hls/ts_copy.aac").asList().chunked(3_000).map { it.toByteArray() }
        add(id3Tag("TIT2" to "One") + id3Tag("TXXX" to "x") + first)
        add(id3Tag("TIT2" to "Two") + second)
        assertEquals(aacFrames, found.frames)
        assertEquals(listOf("One", "Two"), found.titles)
        assertEquals("Titles come before their audio", 0, found.titlePositions[0])
    }

    @Test
    fun `titles in the boxes of MP4 are found, and do no harm to the audio`() {
        add(titleBox("One") + sampleFile("hls/aac_0.m4s"), sampleFile("hls/aac_init.mp4"))
        add(titleBox("Two") + sampleFile("hls/aac_1.m4s"), sampleFile("hls/aac_init.mp4"))
        assertEquals(extract(AdtsExtractor(), sampleFile("hls/mp4_copy.aac")).frames.map { it.drop(7) }, found.frames)
        assertEquals(listOf("One", "Two"), found.titles)
        assertEquals("Titles come before their audio", 0, found.titlePositions[0])
    }

    /** An event message with an ID3 tag. */
    private fun titleBox(title: String): ByteArray {
        val texts = "https://aomedia.org/emsg/ID3\u0000\u0000".toByteArray()
        val tag = id3Tag("TIT2" to title)
        val size = 32 + texts.size + tag.size
        return ByteBuffer.allocate(size).putInt(size).put("emsg".toByteArray())
            .putInt(1 shl 24) // Version
            .putInt(1).putLong(0).putInt(0).putInt(0) // Units per second, time, duration and number
            .put(texts).put(tag).array()
    }

    @Test
    fun `it recognizes when the audio changes`() {
        add(sampleFile("hls/ts_0.ts"))
        add(mp3)
        add(sampleFile("hls/aac_0.m4s"), sampleFile("hls/aac_init.mp4"))
        add(sampleFile("hls/flac_1.m4s"), sampleFile("hls/flac_init.mp4"))
        add(sampleFile("hls/ts_copy.aac"))
        assertEquals(
            listOf(MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_AAC),
            found.formats.map { it.sampleMimeType }
        )
    }

    @Test
    fun `it finds the audio again when it moves to another place in the stream`() {
        add(sampleFile("hls/ts_0.ts"))
        assertTrue(add(moveAudio(sampleFile("hls/ts_1.ts"))))
        assertEquals(aacFrames, found.frames)
    }

    /** Gives the audio in a TS piece the next number, and changes the table that says which one it has. */
    private fun moveAudio(ts: ByteArray): ByteArray {
        val packets = ts.asList().chunked(188).map { it.toByteArray() }
        fun ByteArray.id(at: Int) = (this[at].toInt() and 0x1F shl 8) or (this[at + 1].toInt() and 0xFF)
        val table = packets.first { it.id(1) == 4096 }
        val sectionStart = 5
        val sectionEnd = sectionStart + 3 + (table.id(sectionStart + 1) and 0xFFF)
        val audioId = table.id(sectionStart + 13)
        for (packet in packets.filter { it.id(1) == audioId }) packet[2]++
        for (packet in packets.filter { it.id(1) == 4096 }) {
            packet[sectionStart + 14]++
            val checksum = Util.crc32(packet, sectionStart, sectionEnd - 4, -1)
            for (i in 0..3) packet[sectionEnd - 4 + i] = (checksum shr (24 - 8 * i)).toByte()
        }
        return packets.flatMap { it.asList() }.toByteArray()
    }

    @Test
    fun `after a gap it doesn't put the ends together`() {
        val (first, _, third) = mp3.asList().chunked(2_050).map { it.toByteArray() }
        add(first)
        extractor.reset()
        add(third)
        assertTrue("Every frame is one of the station's", mp3Frames.containsAll(found.frames))
    }

    @Test
    fun `a damaged piece gives what is still good, and doesn't harm the next`() {
        val damaged = sampleFile("hls/ts_0.ts").also { it.fill(1, 188 * 10) }
        assertTrue(add(damaged))
        val count = found.frames.size
        assertEquals(aacFrames.take(count), found.frames)
        assertTrue(add(sampleFile("hls/ts_1.ts")))
        assertEquals(aacFrames.takeLast(10), found.frames.takeLast(10))
    }

    @Test
    fun `without audio there is nothing`() {
        for (nothing in listOf(ByteArray(0), ByteArray(5_000), "ID3".toByteArray() + ByteArray(7) { 100 }, "<html></html>".toByteArray())) {
            assertFalse(add(nothing))
            assertFalse(add(nothing, sampleFile("hls/aac_init.mp4")))
            assertFalse(add(sampleFile("hls/aac_0.m4s"), nothing))
        }
        assertTrue(add(sampleFile("hls/ts_0.ts")))
    }

    @Test
    fun `pieces can say where the audio is by its position in a file`() {
        // With a base-data-offset, which the pieces here don't have, positions count from the start of the file
        val header = sampleFile("hls/aac_init.mp4")
        val piece = sampleFile("hls/aac_0.m4s")
        assertTrue(add(withBaseDataOffset(piece, position = 10_000), header, position = 10_000))
        assertEquals(aacFrames.take(found.frames.size).map { it.drop(7) }, found.frames)
    }

    /** Lets the first track fragment say that its audio is found from [position] on. */
    private fun withBaseDataOffset(piece: ByteArray, position: Long): ByteArray {
        fun find(type: String, from: Int = 0) = (from until piece.size - 4).first { i -> type.indices.all { piece[i + it] == type[it].code.toByte() } } - 4
        fun ByteArray.addToSize(at: Int, change: Int) {
            val size = (0..3).fold(0) { sum, i -> (sum shl 8) or (this[at + i].toInt() and 0xFF) } + change
            for (i in 0..3) this[at + i] = (size shr (24 - 8 * i)).toByte()
        }
        val moof = find("moof")
        val traf = find("traf")
        val tfhd = find("tfhd")
        val trun = find("trun")
        val result = piece.copyOf()
        for (box in listOf(moof, traf, tfhd)) result.addToSize(box, 8)
        result.addToSize(trun + 16, 8) // The audio is 8 bytes further now
        result[tfhd + 11] = (result[tfhd + 11].toInt() or 1).toByte() // Has a base-data-offset
        result[tfhd + 9] = (result[tfhd + 9].toInt() and 1.inv()).toByte() // Positions don't count from here
        val offset = ByteArray(8) { ((position + moof) shr (56 - 8 * it)).toByte() }
        return result.copyOf(tfhd + 16) + offset + result.copyOfRange(tfhd + 16, result.size)
    }
}
