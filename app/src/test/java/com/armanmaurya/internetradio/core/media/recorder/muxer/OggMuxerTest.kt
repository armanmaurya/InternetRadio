package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.ogg.OggExtractor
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
class OggMuxerTest {

    private val output = FakeMuxerOutput("ogg")

    /** A song as a station sends it: its headers, then its audio. */
    private class Song(name: String) {
        val file = OggFile(sampleFile("direct/$name"))
        val isOpus = name.startsWith("opus")
        val audio = file.packets.drop(if (isOpus) 2 else 3)
        val samples = file.pages.last().granule
        val format: Format = Format.Builder()
            .setSampleMimeType(if (isOpus) MimeTypes.AUDIO_OPUS else MimeTypes.AUDIO_VORBIS)
            .setInitializationData((if (isOpus) listOf(0) else listOf(0, 2)).map { file.packets[it].toByteArray() })
            .build()
    }

    private fun mux(vararg songs: Song, close: Boolean = true): Muxer = OggMuxer.create(songs[0].format, output).also { muxer ->
        for (song in songs) {
            assertTrue(muxer.canContinueWith(song.format))
            song.audio.forEach { muxer.writeSampleData(song.format, it.toByteArray()) }
        }
        if (close) muxer.close()
    }

    private fun check(first: Song, second: Song) {
        val muxer = mux(first, second, first)
        val saved = OggFile(output.bytes)

        assertEquals("The audio changed", first.audio + second.audio + first.audio, saved.packets.drop(if (first.isOpus) 2 else 3))
        assertEquals("Only one start", listOf(0), saved.pages.indices.filter { saved.pages[it].flags and 2 != 0 })
        assertEquals("One end, at the end", listOf(saved.pages.size - 1), saved.pages.indices.filter { saved.pages[it].flags and 4 != 0 })
        assertEquals(saved.pages.indices.toList(), saved.pages.map { it.sequence })
        assertEquals(1, saved.pages.map { it.serial }.distinct().size)
        val times = saved.pages.map { it.granule }.filter { it != -1L }
        assertEquals(times.sorted(), times)
        // The last packet of a song can be cut short by a few ms, which only works at the end of a file
        val samples = 2 * first.samples + second.samples
        assertTrue("${times.last()} of $samples", times.last() - samples in 0L..3 * 2048L)
        assertEquals(times.last() * 1_000_000 / 48_000, muxer.durationUs)

        val played = Samples.read(output.bytes, OggExtractor())
        val added = if (first.isOpus) 0 else 4 // Media3 tells its Vorbis decoder how many samples there are
        assertEquals(first.audio + second.audio + first.audio, played.frames.map { it.dropLast(added) })
        assertEquals(played.timesUs.sorted(), played.timesUs)
    }

    @Test
    fun `Vorbis songs become one stream`() = check(Song("vorbis_1.ogg"), Song("vorbis_2.ogg"))

    @Test
    fun `Opus songs become one stream`() = check(Song("opus_1.ogg"), Song("opus_2.ogg"))

    @Test
    fun `the first song's title isn't given to the whole recording`() {
        val song = Song("opus_1.ogg")
        mux(song)
        assertTrue(String(song.file.packets[1].toByteArray()).contains("title=", ignoreCase = true))
        assertTrue(!String(output.bytes).contains("title=", ignoreCase = true))
    }

    @Test
    fun `at most about a second is lost if the app dies`() {
        val song = Song("opus_1.ogg")
        val muxer = mux(song, song, song, song, close = false)
        val saved = OggFile(output.bytes).pages.last().granule * 1_000_000 / 48_000
        assertTrue("$saved of ${muxer.durationUs}", muxer.durationUs - saved in 0..1_000_000)
    }

    @Test
    fun `packets bigger than a page go over several`() {
        val song = Song("opus_1.ogg")
        val big = ByteArray(70_000) { 1 }.also { it[0] = song.audio[0][0] }
        val exact = ByteArray(255 * 255) { 2 }.also { it[0] = song.audio[0][0] }
        val muxer = OggMuxer.create(song.format, output)
        for (packet in listOf(big, exact, song.audio[1].toByteArray())) muxer.writeSampleData(song.format, packet)
        muxer.close()
        val saved = OggFile(output.bytes)
        assertEquals(listOf(big.asList(), exact.asList(), song.audio[1]), saved.packets.drop(2))
        assertTrue("No packet ends on the first of them", saved.pages.any { it.granule == -1L })
    }

    @Test
    fun `only audio that fits the headers can go on in the file`() {
        val vorbis = Song("vorbis_1.ogg").format
        val opus = Song("opus_1.ogg").format
        fun Format.changed(header: Int, position: Int) = buildUpon()
            .setInitializationData(initializationData.map { it.copyOf() }.also { it[header][position]++ }).build()

        val vorbisMuxer = OggMuxer.create(vorbis, FakeMuxerOutput("ogg"))
        assertTrue(!vorbisMuxer.canContinueWith(opus))
        assertTrue("Other tables", !vorbisMuxer.canContinueWith(vorbis.changed(1, 40)))
        assertTrue("Other block sizes", !vorbisMuxer.canContinueWith(vorbis.changed(0, 28)))
        assertTrue("Bitrates are only what to expect", vorbisMuxer.canContinueWith(vorbis.changed(0, 20)))
        val opusMuxer = OggMuxer.create(opus, FakeMuxerOutput("ogg"))
        assertTrue("How much to skip only matters at the start", opusMuxer.canContinueWith(opus.changed(0, 10)))
        assertTrue("Other channels", !opusMuxer.canContinueWith(opus.changed(0, 9)))
    }

    @Test
    fun `it is only for Vorbis and Opus with whole headers`() {
        val vorbis = Song("vorbis_1.ogg").format
        assertEquals("ogg", OggMuxer.getFileExtension(vorbis))
        assertEquals("ogg", OggMuxer.getFileExtension(Song("opus_1.ogg").format))
        assertNull(OggMuxer.getFileExtension(vorbis.buildUpon().setInitializationData(emptyList()).build()))
        assertNull(OggMuxer.getFileExtension(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_FLAC).build()))
    }
}
