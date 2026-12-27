package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.flac.FlacExtractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeMuxerOutput
import com.armanmaurya.internetradio.core.media.recorder.testutil.OggFile
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FlacMuxerTest {

    private val output = FakeMuxerOutput("flac")
    private val station = Samples.read(sampleFile("direct/plain.flac"), FlacExtractor())
    private val format = station.format

    private fun mux(frames: List<List<Byte>>, format: Format = this.format): Muxer = FlacMuxer.create(format, output).also { muxer ->
        frames.forEach { muxer.writeSampleData(format, it.toByteArray()) }
        muxer.close()
    }

    /** A frame's audio, without its header, which has a new number, and the checksum at its end. */
    private fun audio(frame: List<Byte>): List<Byte> {
        val number = if (frame[4] >= 0) 1 else Integer.numberOfLeadingZeros(frame[4].toInt().inv() and 0xFF) - 24
        val blockSize = when ((frame[2].toInt() shr 4) and 0xF) { 6 -> 1; 7 -> 2; else -> 0 }
        return frame.subList(4 + number + blockSize + 1, frame.size - 2)
    }

    /** How many samples the file says it has, which players show as its length. */
    private fun statedSamples() = output.bytes.copyOfRange(21, 26).fold(0L) { sum, byte -> (sum shl 8) or (byte.toLong() and 0xFF) } and 0xFFFFFFFFF

    @Test
    fun `a recording that starts in the middle of the stream starts at 0 and knows its length`() {
        val frames = station.frames.drop(5)
        val muxer = mux(frames)

        val saved = Samples.read(output.bytes, FlacExtractor())
        assertEquals(frames.map(::audio), saved.frames.map(::audio))
        assertEquals(0L, saved.timesUs.first())
        assertEquals(station.timesUs[1], saved.timesUs[1])
        assertEquals(saved.timesUs.sorted(), saved.timesUs)
        assertEquals(statedSamples() * 1_000_000 / format.sampleRate, muxer.durationUs)
        assertEquals(muxer.durationUs, saved.durationUs)
        assertTrue(muxer.durationUs > 500_000)
    }

    @Test
    fun `it goes on after a reconnection`() {
        mux(station.frames.take(8) + station.frames)
        val saved = Samples.read(output.bytes, FlacExtractor())
        assertEquals((station.frames.take(8) + station.frames).map(::audio), saved.frames.map(::audio))
        assertEquals(saved.timesUs.sorted().distinct(), saved.timesUs)
    }

    @Test
    fun `songs out of OGG, which end on a shorter block, keep the time`() {
        val song = station.frames.take(3).plusElement(station.frames.last())
        val songs = List(400) { song }.flatten() // Long enough for numbers of several bytes
        val muxer = mux(songs, format.buildUpon().setContainerMimeType(MimeTypes.AUDIO_OGG).build())

        val saved = Samples.read(output.bytes, FlacExtractor())
        assertEquals(songs.map(::audio), saved.frames.map(::audio))
        val lastBlockUs = station.durationUs - station.timesUs.last()
        val songUs = station.timesUs[3] + lastBlockUs
        assertEquals(400 * songUs.toDouble(), muxer.durationUs.toDouble(), 1_000.0)
        assertEquals(399 * songUs.toDouble(), saved.timesUs[399 * 4].toDouble(), 1_000.0)
        assertEquals(muxer.durationUs, saved.durationUs)
    }

    @Test
    fun `damaged frames are left out`() {
        val damaged = station.frames[3].toMutableList().also { it[100] = (it[100] + 1).toByte() }
        mux(station.frames.take(3).plusElement(damaged) + station.frames.drop(4))
        val saved = Samples.read(output.bytes, FlacExtractor())
        assertEquals((station.frames.take(3) + station.frames.drop(4)).map(::audio), saved.frames.map(::audio))
    }

    @Test
    fun `only audio with the same settings can go on in the file`() {
        val muxer = FlacMuxer.create(format, output)
        fun changed(position: Int) = format.buildUpon()
            .setInitializationData(listOf(format.initializationData[0].copyOf().also { it[position] = (it[position] + 16).toByte() })).build()
        assertTrue(muxer.canContinueWith(format))
        assertTrue("Another length", muxer.canContinueWith(changed(25)))
        assertTrue("Another sample rate", !muxer.canContinueWith(changed(19)))
        assertTrue("Another sample size", !muxer.canContinueWith(changed(21)))
        assertTrue("Other blocks", !muxer.canContinueWith(changed(11)))
        assertTrue("Another codec", !muxer.canContinueWith(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()))
        assertNull(FlacMuxer.getFileExtension(format.buildUpon().setInitializationData(emptyList()).build()))
        assertEquals("flac", FlacMuxer.getFileExtension(format))
    }

    @Test
    fun `FLAC that came in OGG is saved plain`() {
        val packets = OggFile(sampleFile("direct/flac_1.ogg")).packets
        val header = "fLaC".toByteArray() + packets[0].toByteArray().copyOfRange(13, 51).also { it[0] = 0x80.toByte() }
        val fromOgg = format.buildUpon().setInitializationData(listOf(header)).setContainerMimeType(MimeTypes.AUDIO_OGG).build()
        val frames = packets.filter { it.first() == 0xFF.toByte() }
        mux(frames, fromOgg)
        val saved = Samples.read(output.bytes, FlacExtractor())
        assertTrue(frames.size > 5)
        assertEquals(frames.map(::audio), saved.frames.map(::audio))
    }
}
