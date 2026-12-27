package com.armanmaurya.internetradio.core.media.recorder

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.testutil.Extraction
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSource
import com.armanmaurya.internetradio.core.media.recorder.testutil.OggFile
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.EOFException

@RunWith(RobolectricTestRunner::class)
class ProgressiveRecorderTest {

    private val found = Extraction()

    private fun record(source: FakeDataSource) = runBlocking {
        try {
            ProgressiveRecorder(AudioExtractorsFactory()).record(ResolvedStream(C.CONTENT_TYPE_OTHER, source), found)
        } finally {
            assertTrue("It leaves no connection open", source.isClosed)
        }
    }

    private fun recordUntilLost(stream: ByteArray, vararg headers: Pair<String, String>) {
        assertThrows(EOFException::class.java) { record(FakeDataSource(stream, headers.toMap())) }
    }

    @Test
    fun `it gives all audio of a station, until the connection is lost`() {
        recordUntilLost(sampleFile("direct/plain.aac"), "Content-Type" to "audio/aacp")
        assertEquals(sampleFile("direct/plain.aac").asList(), found.frames.flatten())
        assertEquals(MimeTypes.AUDIO_AAC, found.formats.single().sampleMimeType)
    }

    @Test
    fun `titles come where they are in the audio`() {
        val audio = sampleFile("direct/plain.aac")
        val interval = 500
        fun title(text: String) = "StreamTitle='$text';".toByteArray().let { byteArrayOf(2) + it.copyOf(32) }
        val parts = audio.asList().chunked(interval)
        val stream = parts.withIndex().flatMap { (i, part) ->
            part + when {
                part.size < interval -> emptyList()
                i == 0 -> title("One").asList()
                i == 5 -> title("Two").asList()
                else -> listOf(0.toByte())
            }
        }.toByteArray()
        recordUntilLost(stream, "icy-metaint" to "$interval")
        assertEquals(audio.asList(), found.frames.flatten())
        assertEquals(listOf("One", "Two"), found.titles)
        val bytesBefore = found.frames.take(found.titlePositions[1]).sumOf { it.size }
        assertTrue("Two starts after $bytesBefore bytes", bytesBefore in 2_500..3_500)
    }

    @Test
    fun `titles in the audio itself count too`() {
        recordUntilLost(sampleFile("direct/vorbis_1.ogg") + sampleFile("direct/vorbis_2.ogg"))
        assertEquals(listOf("One", "Two"), found.titles)
        assertEquals(OggFile(sampleFile("direct/vorbis_1.ogg")).packets.size - 3, found.titlePositions[1])
    }

    @Test
    fun `some stations say how long they are although they are live`() {
        recordUntilLost(sampleFile("direct/plain.mp3"), "Content-Length" to "2147483647")
        recordUntilLost(sampleFile("direct/plain.mp3"), "Content-Length" to "2147483647", "Last-Modified" to "Sat, 26 Dec 2026 14:13:03 GMT")
        recordUntilLost(sampleFile("direct/plain.mp3"), "Accept-Ranges" to "bytes", "ETag" to "1")
        recordUntilLost(sampleFile("direct/plain.mp3"), "Content-Length" to "2147483647", "Accept-Ranges" to "bytes")
    }

    @Test
    fun `a file that was read to its end is all there is`() {
        record(FakeDataSource(sampleFile("direct/plain.mp3"), mapOf("Content-Length" to "1", "Accept-Ranges" to "bytes", "ETag" to "1")))
        assertTrue(found.frames.isNotEmpty())
    }

    @Test
    fun `what isn't audio is refused`() {
        val error = assertThrows(ParserException::class.java) { record(FakeDataSource(ByteArray(100_000))) }
        assertTrue(error.contentIsMalformed)
    }

    @Test
    fun `it goes on for as long as there is audio`() {
        val mp3 = sampleFile("direct/plain.mp3")
        recordUntilLost(ByteArray(mp3.size * 800) { mp3[it % mp3.size] })
    }

    @Test
    fun `it doesn't go on forever when there is no more audio`() {
        // Packets that only fill up the stream
        val nothing = ByteArray(188) { if (it == 0) 0x47 else 0xFF.toByte() }.apply { this[1] = 0x1F; this[3] = 0x10 }
        val rest = ByteArray(30_000 * nothing.size) { nothing[it % nothing.size] }
        assertThrows(ParserException::class.java) { record(FakeDataSource(sampleFile("direct/wrapped_aac.ts") + rest)) }
        assertTrue("What came before is there", found.frames.size > 10)
    }
}
