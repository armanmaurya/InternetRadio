package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.mp3.Mp3Extractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeMuxerOutput
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Mp3MuxerTest {

    private val mp3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()
    private val output = FakeMuxerOutput("mp3")

    /** The frames of a recording, whose own length header the extractor leaves out. */
    private val frames = Samples.read(sampleFile("direct/plain.mp3"), Mp3Extractor()).frames.map { it.toByteArray() }

    private fun mux(frames: List<ByteArray>, close: Boolean = true): Muxer = Mp3Muxer.create(mp3, output).also { muxer ->
        frames.forEach { muxer.writeSampleData(mp3, it) }
        if (close) muxer.close()
    }

    /** A Layer 3 frame of silence with a given bitrate, 44.1 kHz stereo. */
    private fun frame(bitrateIndex: Int, size: Int) = ByteArray(size).also {
        it[0] = 0xFF.toByte()
        it[1] = 0xFB.toByte()
        it[2] = (bitrateIndex shl 4).toByte()
    }

    @Test
    fun `the station's frames are saved as they are, after one that tells the length`() {
        mux(frames)
        assertTrue(frames.size > 20)
        val saved = Samples.read(output.bytes, Mp3Extractor())
        assertEquals(frames.map { it.asList() }, saved.frames)
        val audio = frames.reduce(ByteArray::plus)
        assertArrayEquals(audio, output.bytes.copyOfRange(output.bytes.size - audio.size, output.bytes.size))
    }

    @Test
    fun `players see how long it is`() {
        val muxer = mux(frames)
        val saved = Samples.read(output.bytes, Mp3Extractor())
        assertEquals(frames.size * 1152 * 1_000_000.0 / saved.format.sampleRate, muxer.durationUs.toDouble(), 1.0)
        assertEquals(muxer.durationUs.toDouble(), saved.durationUs.toDouble(), 30_000.0)
    }

    @Test
    fun `the length is right when the bitrate varies, also if the app dies part-way`() {
        // 100 frames at 32 kbps, then 100 at 320 kbps: from the first ones it would seem 14 s long
        val muxer = mux(List(100) { frame(1, 104) } + List(100) { frame(14, 1044) }, close = false)
        assertEquals(200 * 1152 * 1_000_000.0 / 44_100, muxer.durationUs.toDouble(), 1.0)
        val shown = Samples.read(output.bytes, Mp3Extractor()).durationUs
        assertTrue("$shown", shown in 4_000_000L..5_250_000L) // At most a second behind
        assertTrue(String(output.bytes.copyOf(60), Charsets.ISO_8859_1).contains("Xing"))
    }

    @Test
    fun `jumping to the middle in time gets there although the bitrate varies`() {
        mux(List(1000) { frame(1, 104) } + List(1000) { frame(14, 1044) })
        // The middle in time is where the big frames start, at about a tenth of the file
        val table = String(output.bytes, Charsets.ISO_8859_1).indexOf("Xing") + 16
        val middle = output.bytes[table + 50].toInt() and 0xFF
        assertEquals(256 * 104_000 / (104_000 + 1_044_000), middle)
        assertEquals(0, output.bytes[table].toInt())
    }

    /** Android leaves out frames with another sample rate than the first, and Media3 gets their times wrong. */
    @Test
    fun `only audio with the same sample rate can go on in the file`() {
        val muxer = Mp3Muxer.create(mp3.buildUpon().setSampleRate(44_100).setChannelCount(2).build(), output)
        assertTrue(muxer.canContinueWith(mp3.buildUpon().setSampleRate(44_100).setChannelCount(1).build()))
        assertFalse(muxer.canContinueWith(mp3.buildUpon().setSampleRate(48_000).setChannelCount(2).build()))
    }

    @Test
    fun `MP2 gets no length frame, which only MP3 has`() {
        val mp2 = mp3.buildUpon().setSampleMimeType(MimeTypes.AUDIO_MPEG_L2).build()
        val frame = ByteArray(626).also { byteArrayOf(-1, -3, 0xA0.toByte()).copyInto(it) }
        val muxer = Mp3Muxer.create(mp2, output)
        muxer.writeSampleData(mp2, frame)
        muxer.close()
        assertEquals("mp3", Mp3Muxer.getFileExtension(mp2))
        assertArrayEquals(frame, output.bytes)
    }

    @Test
    fun `it is only for MP3`() {
        val aac = mp3.buildUpon().setSampleMimeType(MimeTypes.AUDIO_AAC).build()
        assertNull(Mp3Muxer.getFileExtension(aac))
        assertTrue(!Mp3Muxer.create(mp3, output).canContinueWith(aac))
    }
}
