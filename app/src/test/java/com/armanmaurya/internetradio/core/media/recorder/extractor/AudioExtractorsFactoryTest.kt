package com.armanmaurya.internetradio.core.media.recorder.extractor

import androidx.media3.common.MimeTypes
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsExtractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.Extraction
import com.armanmaurya.internetradio.core.media.recorder.testutil.OggFile
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.extractorInput
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class AudioExtractorsFactoryTest {

    private val factory = AudioExtractorsFactory()

    private fun extractorFor(stream: ByteArray, contentType: String? = null): Extractor? =
        factory.createExtractor(extractorInput(stream), contentType)

    private fun read(name: String, contentType: String? = null): Extraction {
        val stream = sampleFile(name)
        return extract(requireNotNull(extractorFor(stream, contentType)) { "$name isn't recognized" }, stream)
    }

    private fun List<List<Byte>>.join() = flatten().toByteArray()

    @Test
    fun `every kind of stream is recognized, whatever the station calls it`() {
        val kinds = mapOf(
            "direct/plain.mp3" to MimeTypes.AUDIO_MPEG,
            "direct/plain.aac" to MimeTypes.AUDIO_AAC,
            "direct/plain.flac" to MimeTypes.AUDIO_FLAC,
            "direct/vorbis_1.ogg" to MimeTypes.AUDIO_VORBIS,
            "direct/opus_1.ogg" to MimeTypes.AUDIO_OPUS,
            "direct/flac_1.ogg" to MimeTypes.AUDIO_FLAC,
            "direct/wrapped_aac.flv" to MimeTypes.AUDIO_AAC,
            "direct/wrapped_mp3.flv" to MimeTypes.AUDIO_MPEG,
            "direct/wrapped_aac.ts" to MimeTypes.AUDIO_AAC,
            "hls/ts_0.ts" to MimeTypes.AUDIO_AAC
        )
        for ((name, mimeType) in kinds) {
            for (contentType in listOf(null, "", "audio/mpeg", "audio/aacp", "application/ogg; charset=utf-8", "video/mp2t", "text/html")) {
                val found = read(name, contentType)
                assertEquals("$name as $contentType", mimeType, found.formats.single().sampleMimeType)
                assertEquals("$name as $contentType", true, found.frames.size > 10)
            }
        }
    }

    @Test
    fun `MP4 needs its header first`() {
        val header = sampleFile("hls/aac_init.mp4")
        val piece = sampleFile("hls/aac_0.m4s")
        val found = extract(requireNotNull(extractorFor(header + piece)), header, piece)
        assertEquals(MimeTypes.AUDIO_AAC, found.formats.single().sampleMimeType)
        assertEquals(true, found.frames.size > 10)
    }

    @Test
    fun `plain streams come out as they are`() {
        assertArrayEquals(sampleFile("direct/plain.aac"), read("direct/plain.aac").frames.join())
        val mp3 = sampleFile("direct/plain.mp3")
        assertEquals(Samples.read(mp3, Mp3Extractor()).frames, read("direct/plain.mp3").frames)
        val flac = sampleFile("direct/plain.flac")
        assertEquals(Samples.read(flac, FlacExtractor()).frames, read("direct/plain.flac").frames)
        assertEquals(OggFile(sampleFile("direct/opus_1.ogg")).packets.drop(2), read("direct/opus_1.ogg").frames)
    }

    @Test
    fun `AAC keeps its headers when it comes in TS`() {
        val found = read("hls/ts_0.ts").frames.join()
        assertArrayEquals(sampleFile("hls/ts_copy.aac").copyOf(found.size), found)
    }

    @Test
    fun `streams can start in the middle of a frame`() {
        for (name in listOf("direct/plain.mp3", "direct/plain.aac", "direct/wrapped_aac.ts")) {
            val stream = sampleFile(name)
            val whole = read(name).frames
            val rest = stream.copyOfRange(100, stream.size)
            val found = extract(requireNotNull(extractorFor(rest)) { name }, rest).frames
            assertEquals(name, whole.takeLast(found.size), found)
            assertEquals(name, true, found.size >= whole.size - 3)
        }
    }

    @Test
    fun `a jingle with its own MP3 header doesn't end the stream`() {
        val station = sampleFile("direct/plain.mp3")
        val header = Samples.read(station, Mp3Extractor()).frames[0].toByteArray()
        // It says that there are only 2 frames, in 800 bytes
        val jingle = header.also { frame ->
            frame.fill(0, 4)
            "Xing".toByteArray().copyInto(frame, 36)
            byteArrayOf(0, 0, 0, 3, 0, 0, 0, 2, 0, 0, 3, 32).copyInto(frame, 40)
        }
        val stream = jingle + station + jingle + station
        val found = extract(requireNotNull(extractorFor(stream)), stream).frames
        val frames = read("direct/plain.mp3").frames
        assertEquals(frames.size * 2 + 1, found.size)
        assertEquals(frames, found.takeLast(frames.size))
    }

    @Test
    fun `anything else is refused`() {
        assertNull(extractorFor("<!DOCTYPE html><html><body>Not found</body></html>".toByteArray().copyOf(50_000)))
        assertNull(extractorFor(ByteArray(50_000)))
        assertNull(extractorFor(ByteArray(3)))
        assertNull(extractorFor(ByteArray(0), "audio/mpeg"))
    }

    @Test
    fun `the likely extractor doesn't wait for more than it needs`() {
        // 4 frames are enough to be sure. Looking for others first would take much more
        val station = sampleFile("direct/plain.aac")
        val size = extract(AdtsExtractor(), station).frames.take(6).sumOf { it.size }
        assertEquals(true, extractorFor(station.copyOf(size), "audio/aac")?.underlyingImplementation is AdtsExtractor)
    }

    @Test
    fun `damaged data never does more harm than an IOException`() {
        val random = Random(1)
        val names = listOf(
            "direct/plain.mp3", "direct/plain.aac", "direct/plain.flac", "direct/vorbis_1.ogg", "direct/opus_1.ogg",
            "direct/flac_1.ogg", "direct/wrapped_aac.flv", "direct/wrapped_aac.ts", "hls/aac_init.mp4"
        )
        for (name in names) {
            val stream = sampleFile(name) + if (name.endsWith("mp4")) sampleFile("hls/aac_0.m4s") else ByteArray(0)
            val extractors = List(100) { requireNotNull(extractorFor(stream)) }
            for (extractor in extractors) {
                val damaged = stream.copyOf()
                repeat(20) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
                try {
                    extract(extractor, damaged)
                } catch (_: IOException) {
                    // As it should be
                }
            }
        }
    }
}
