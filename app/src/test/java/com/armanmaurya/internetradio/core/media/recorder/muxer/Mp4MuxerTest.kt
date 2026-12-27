package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeMuxerOutput
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.extractorInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class Mp4MuxerTest {

    private val output = FakeMuxerOutput("m4a")

    /** xHE-AAC with 1024 samples in a frame, as Maxradio.ca sends it. */
    private val setup = bytes(0xF9, 0x46, 0x43, 0x22, 0x2C, 0xC0, 0x4C, 0x00, 0xAE, 0x40, 0x00, 0x64, 0xE0, 0x02, 0x00, 0x00, 0x46, 0x9C, 0xB0, 0x00)
    private val format = format(setup)

    /**
     * The first bit says that a frame can be decoded without the ones before it. Only with the second
     * one, which every 280th has, it also brings what is needed to sound right from its start.
     */
    private val frames = Random(1).let { random ->
        List(1_000) { index ->
            random.nextBytes(300 + random.nextInt(400)).also { frame ->
                val start = when { index % 280 == 0 -> 0xC0; index % 93 == 0 -> 0x80; else -> 0x40 }
                frame[0] = (start or (frame[0].toInt() and 0x3F)).toByte()
            }
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun format(setup: ByteArray, sampleRate: Int = 48_000) = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_AAC)
        .setInitializationData(listOf(setup))
        .setSampleRate(sampleRate)
        .setChannelCount(2)
        .build()

    private fun mux(frames: List<ByteArray>): Muxer =
        Mp4Muxer.create(format, output).also { muxer -> frames.forEach { muxer.writeSampleData(format, it) } }

    private fun mp4Extractor() = Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED)
    private fun partsExtractor() = FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED)
    private fun Extractor.recognizes(file: ByteArray) = sniff(extractorInput(file))

    @Test
    fun `a finished file has the station's audio unchanged, and knows its length`() {
        val muxer = mux(frames).also { it.close() }

        assertTrue(mp4Extractor().recognizes(output.bytes))
        assertFalse(partsExtractor().recognizes(output.bytes))
        val saved = Samples.read(output.bytes, mp4Extractor())
        assertEquals(frames.map { it.asList() }, saved.frames)
        assertEquals(List(frames.size) { it * 1024L * 1_000_000 / 48_000 }, saved.timesUs)
        assertEquals(1_000 * 1024L * 1_000_000 / 48_000, muxer.durationUs)
        assertEquals(muxer.durationUs, saved.durationUs)
    }

    @Test
    fun `players get to know the audio as the station described it`() {
        mux(frames).close()
        val saved = Samples.read(output.bytes, mp4Extractor()).format
        assertEquals("mp4a.40.42", saved.codecs)
        assertArrayEquals(setup, saved.initializationData.single())
        assertEquals(48_000 to 2, saved.sampleRate to saved.channelCount)
    }

    @Test
    fun `players only start at frames that sound right from their start`() {
        mux(frames).close()
        val saved = Samples.read(output.bytes, mp4Extractor())
        assertEquals(listOf(0, 280, 560, 840), saved.keyFrames)
    }

    @Test
    fun `without such frames they start at any that can be decoded alone`() {
        // The setup's first element is now the audio itself instead of the one for the start
        val format = format(setup.copyOf().also { it[4] = 0x20 })
        val muxer = Mp4Muxer.create(format, output)
        frames.take(300).forEach { muxer.writeSampleData(format, it) }
        muxer.close()
        val saved = Samples.read(output.bytes, mp4Extractor())
        assertEquals(listOf(0, 93, 186, 279, 280), saved.keyFrames)
    }

    @Test
    fun `a file that was never closed still plays, up to about a second before the end`() {
        val muxer = mux(frames)
        assertTrue(partsExtractor().recognizes(output.bytes))
        val saved = Samples.read(output.bytes, partsExtractor())
        assertEquals(frames.take(saved.frames.size).map { it.asList() }, saved.frames)
        assertEquals(List(saved.frames.size) { it * 1024L * 1_000_000 / 48_000 }, saved.timesUs)
        assertEquals(listOf(0, 280, 560, 840), saved.keyFrames)
        assertTrue(muxer.durationUs - saved.timesUs.last() < 1_100_000)
        assertEquals(saved.frames.size * 1024L * 1_000_000 / 48_000, saved.durationUs)
    }

    @Test
    fun `a file whose table doesn't fit any more stays as it was`() {
        val muxer = mux(frames)
        output.capacity = output.size
        try { muxer.close() } catch (_: MuxerException) {}
        assertTrue(Samples.read(output.bytes, partsExtractor()).frames.size > 940)
    }

    @Test
    fun `the length is right for every length of frames`() {
        // The setup says it in three bits, after the kind of audio, sample rate and channels
        val samples = listOf(768, 1024, 2048, 2048, 4096)
        for ((index, count) in samples.withIndex()) {
            val setup = setup.copyOf().also { it[3] = ((it[3].toInt() and 0x1F) or (index shl 5)).toByte() }
            val muxer = Mp4Muxer.create(format(setup), FakeMuxerOutput("m4a"))
            repeat(100) { muxer.writeSampleData(format(setup), frames[it]) }
            assertEquals(100L * count * 1_000_000 / 48_000, muxer.durationUs)
        }
    }

    @Test
    fun `it only takes audio that no simpler file can hold`() {
        assertEquals("m4a", Mp4Muxer.getFileExtension(format))
        assertNull(Mp4Muxer.getFileExtension(format(bytes(0x11, 0x90)))) // Plain AAC
        assertNull(Mp4Muxer.getFileExtension(format(bytes(0xF9, 0x46)))) // Cut off
        assertNull(Mp4Muxer.getFileExtension(format(bytes())))
        assertNull(Mp4Muxer.getFileExtension(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()))
        assertNull(Mp4Muxer.getFileExtension(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()))
    }

    @Test
    fun `audio with another setup can't go on in the same file`() {
        val muxer = mux(frames.take(1))
        assertTrue(muxer.canContinueWith(format(setup.copyOf())))
        assertFalse(muxer.canContinueWith(format(setup.copyOf().also { it[10] = 1 })))
        assertFalse(muxer.canContinueWith(format(bytes(0x11, 0x90))))
    }
}
