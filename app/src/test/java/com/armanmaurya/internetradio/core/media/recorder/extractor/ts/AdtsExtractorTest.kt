package com.armanmaurya.internetradio.core.media.recorder.extractor.ts

import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AdtsExtractorTest {

    private val station = sampleFile("direct/plain.aac")
    private val frames = framesOf(station)

    private fun framesOf(vararg pieces: ByteArray) = extract(AdtsExtractor(), *pieces).frames
    private fun List<List<Byte>>.join() = flatten().toByteArray()

    @Test
    fun `frames come out whole, with their headers`() {
        assertTrue(frames.size > 40)
        assertArrayEquals(station, frames.join())
    }

    @Test
    fun `a stream joined in the middle of a frame starts with the next one`() {
        assertEquals(frames.drop(1), framesOf(station.copyOfRange(50, station.size)))
    }

    @Test
    fun `audio that looks like the start of a frame by chance isn't taken for one`() {
        val lookalike = frames[0].take(7).toMutableList().also { it[4] = 10; it[5] = 0x1F } // Says 80 bytes
        assertEquals(frames, framesOf(lookalike.toByteArray() + ByteArray(20) + station))
    }

    @Test
    fun `anything between the frames is left out`() {
        val tag = "ID3".toByteArray() + ByteArray(300) { 0xFF.toByte() }
        assertEquals(frames, framesOf(tag + frames.take(9).join() + tag + frames.drop(9).join()))
    }

    @Test
    fun `it finds its way back after a frame that was cut off`() {
        val stream = frames.take(5).join() + frames[5].take(20) + frames.drop(6).join()
        val found = framesOf(stream)
        assertEquals(frames.take(5), found.take(5))
        assertEquals(frames.takeLast(30), found.takeLast(30))
    }

    @Test
    fun `it goes on when the station changes its settings, and tells the new ones`() {
        // The same frames, but said to have another sample rate
        val other = frames.map { frame -> frame.toMutableList().also { it[2] = (it[2] - 4).toByte() } }
        val extraction = extract(AdtsExtractor(), frames.join() + other.join())
        assertEquals(frames + other, extraction.frames)
        assertEquals(listOf(44_100 to 2, 48_000 to 2), extraction.formats.map { it.sampleRate to it.channelCount })
    }

    @Test
    fun `a frame can start in one piece of the stream and end in the next`() {
        val pieces = station.asList().chunked(1000).map { it.toByteArray() }
        assertEquals(frames, framesOf(*pieces.toTypedArray()))
    }
}
