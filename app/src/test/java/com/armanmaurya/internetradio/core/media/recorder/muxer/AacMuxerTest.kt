package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.ts.AdtsExtractor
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
class AacMuxerTest {

    private val output = FakeMuxerOutput("aac")

    /** AAC taken out of MP4 or TS comes without its headers, and with a setup that tells what it is. */
    private fun format(vararg setup: Int) = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC)
        .setInitializationData(listOf(ByteArray(setup.size) { setup[it].toByte() })).build()
    private fun withHeaders(sampleRate: Int, channels: Int) =
        Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(sampleRate).setChannelCount(channels).build()

    @Test
    fun `frames get back the headers they need in a file`() {
        val file = sampleFile("direct/plain.aac")
        val samples = Samples.read(file, AdtsExtractor()) // Takes the headers off
        val muxer = AacMuxer.create(samples.format, output)
        samples.frames.forEach { muxer.writeSampleData(samples.format, it.toByteArray()) }
        muxer.close()
        assertTrue(samples.frames.size > 10)
        assertArrayEquals(file, output.bytes)
        assertEquals(samples.frames.size * 1024 * 1_000_000.0 / samples.format.sampleRate, muxer.durationUs.toDouble(), 1.0)
    }

    @Test
    fun `frames with their own headers are saved as they are, however many blocks they hold`() {
        val frame = ByteArray(300).also { byteArrayOf(-1, 0xF1.toByte(), 0x50, 0x80.toByte(), 0x25, -1, 0xFE.toByte()).copyInto(it) }
        val format = withHeaders(44_100, 2)
        val muxer = AacMuxer.create(format, output)
        muxer.writeSampleData(format, frame)
        assertArrayEquals(frame, output.bytes)
        assertEquals(3 * 1024 * 1_000_000.0 / 44_100, muxer.durationUs.toDouble(), 1.0) // 3 blocks, says the last byte of the header
    }

    /** Players only look at the first header, so they would play the rest at the wrong speed. */
    @Test
    fun `only audio with the same sample rate and channels can go on in the file`() {
        val muxer = AacMuxer.create(format(0x13, 0x10), output) // 24 kHz stereo
        assertTrue(muxer.canContinueWith(format(0x13, 0x10)))
        assertTrue("The same, but it also says that it's HE-AAC", muxer.canContinueWith(format(0x2B, 0x11, 0x88, 0x00)))
        assertTrue("The same, but with headers", muxer.canContinueWith(withHeaders(24_000, 2)))
        assertFalse("Another sample rate", muxer.canContinueWith(format(0x11, 0x90)))
        assertFalse("Mono", muxer.canContinueWith(format(0x13, 0x08)))
        assertFalse("Another sample rate", AacMuxer.create(withHeaders(24_000, 2), output).canContinueWith(withHeaders(48_000, 2)))
        assertFalse("Another codec", muxer.canContinueWith(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()))
    }

    @Test
    fun `kinds that a plain AAC file can't hold are turned down`() {
        assertEquals("aac", AacMuxer.getFileExtension(format(0x2B, 0x92, 0x08, 0x00))) // HE-AAC
        assertNull(AacMuxer.getFileExtension(format(0xF9, 0x46, 0x40))) // xHE-AAC
        assertNull(AacMuxer.getFileExtension(format(0x11, 0x80))) // Channels described in the audio
        assertNull(AacMuxer.getFileExtension(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()))
    }
}
