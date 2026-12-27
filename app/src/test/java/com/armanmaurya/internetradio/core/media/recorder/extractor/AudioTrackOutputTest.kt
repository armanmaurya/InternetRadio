package com.armanmaurya.internetradio.core.media.recorder.extractor

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import com.armanmaurya.internetradio.core.media.recorder.testutil.Extraction
import com.armanmaurya.internetradio.core.media.recorder.testutil.id3Tag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.EOFException

@RunWith(RobolectricTestRunner::class)
class AudioTrackOutputTest {

    private val output = AudioTrackOutput()
    private val mp3: Format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MPEG).build()
    private val aac: Format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()

    private fun drain() = Extraction().also { runBlocking { output.drainTo(it) } }

    private fun TrackOutput.add(text: String, size: Int = text.length, offset: Int = 0) {
        sampleData(ParsableByteArray(text.toByteArray()), text.length)
        sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, size, offset, null)
    }

    private fun List<List<Byte>>.text() = map { it.toByteArray().decodeToString() }

    private fun metadata(vararg frames: Pair<String, String>) =
        Metadata(frames.map { (id, text) -> TextInformationFrame(id, null, listOf(text)) })

    @Test
    fun `frames come out once, in order, with the format they have`() {
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        track.format(mp3)
        track.add("one")
        track.format(aac)
        track.add("two")
        val found = drain()
        assertEquals(listOf("one", "two"), found.frames.text())
        assertSame(mp3, found.formats[0])
        assertSame(aac, found.formats[1])
        assertEquals(0, drain().frames.size)
    }

    /** Extractors only tell the sample rate of the first one. */
    @Test
    fun `MP3 frames tell by themselves when the sample rate changes`() {
        fun frame(thirdByte: Int) = byteArrayOf(-1, 0xFB.toByte(), thirdByte.toByte(), 0, 1, 2)
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        track.format(mp3.buildUpon().setSampleRate(44_100).build())
        for (thirdByte in listOf(0x90, 0xA0, 0x94, 0x94, 0x90)) {
            track.sampleData(ParsableByteArray(frame(thirdByte)), 6)
            track.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, 6, 0, null)
        }
        assertEquals(listOf(44_100, 48_000, 44_100), drain().formats.map { it.sampleRate })
    }

    @Test
    fun `other frames can start like MP3 ones`() {
        val aac = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(44_100).build()
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        track.format(aac)
        track.sampleData(ParsableByteArray(byteArrayOf(-1, 0xFB.toByte(), 0x94.toByte(), 0, 1, 2)), 6)
        track.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, 6, 0, null)
        assertEquals(listOf(aac), drain().formats)
    }

    @Test
    fun `a frame can come in parts, followed by the start of the next one`() {
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        track.format(mp3)
        track.sampleData(ParsableByteArray("fi".toByteArray()), 2)
        track.add("rstsec", size = 5, offset = 3)
        track.add("ond", size = 6)
        assertEquals(listOf("first", "second"), drain().frames.text())
    }

    @Test
    fun `only the first audio track is kept`() {
        val video = output.track(1, C.TRACK_TYPE_VIDEO)
        val first = output.track(2, C.TRACK_TYPE_AUDIO)
        val second = output.track(3, C.TRACK_TYPE_AUDIO)
        listOf(video, first, second).forEach { it.format(mp3) }
        video.add("picture")
        second.add("french")
        first.add("english")
        output.track(2, C.TRACK_TYPE_AUDIO).add("more")
        assertEquals(listOf("english", "more"), drain().frames.text())
    }

    @Test
    fun `titles come from tags between the audio, at their place`() {
        val audio = output.track(1, C.TRACK_TYPE_AUDIO)
        val tags = output.track(2, C.TRACK_TYPE_METADATA)
        audio.format(mp3)
        tags.format(Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_ID3).build())
        audio.add("one")
        val tag = id3Tag("TPE1" to "Artist", "TIT2" to "Song")
        tags.sampleData(ParsableByteArray(tag), tag.size)
        tags.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, tag.size, 0, null)
        audio.add("two")
        val found = drain()
        assertEquals(listOf("Artist - Song"), found.titles)
        assertEquals(listOf(1), found.titlePositions)
    }

    @Test
    fun `titles come from what is known about the audio`() {
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        fun format(metadata: Metadata) = track.format(mp3.buildUpon().setMetadata(metadata).build())
        format(metadata("TPE1" to "Artist", "TIT2" to "Song"))
        format(metadata("TIT2" to " Song without an artist "))
        format(metadata("TPE1" to "Artist without a song"))
        format(metadata("TIT2" to " "))
        assertEquals(listOf("Artist - Song", "Song without an artist"), drain().titles)
    }

    @Test
    fun `it can tell what is waiting, and forget it`() {
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        track.format(mp3)
        assertFalse(output.hasSampleData || output.hasTitle)
        track.add("one")
        assertTrue(output.hasSampleData && !output.hasTitle)
        output.addTitle("Song")
        assertTrue(output.hasTitle)
        output.clear()
        assertFalse(output.hasSampleData || output.hasTitle)
        assertEquals(0, drain().frames.size)
    }

    @Test
    fun `reading reports the end of the stream`() {
        val track = output.track(1, C.TRACK_TYPE_AUDIO)
        val ended = DataReader { _, _, _ -> C.RESULT_END_OF_INPUT }
        assertEquals(C.RESULT_END_OF_INPUT, track.sampleData(ended, 10, true))
        assertThrows(EOFException::class.java) { track.sampleData(ended, 10, false) }
    }
}
