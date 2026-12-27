package com.armanmaurya.internetradio.core.media.recorder.extractor.ogg

import androidx.media3.common.MimeTypes
import androidx.media3.extractor.flac.FlacExtractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.OggFile
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.extractorInput
import com.armanmaurya.internetradio.core.media.recorder.testutil.oggPage
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class OggExtractorTest {

    private fun song(name: String) = sampleFile("direct/$name.ogg")
    private fun audio(song: ByteArray, headers: Int) = OggFile(song).packets.drop(headers)
    private fun found(stream: ByteArray) = extract(OggExtractor(), stream)

    @Test
    fun `every song comes out, with its headers and title`() {
        for ((codec, mimeType, headers) in listOf(Triple("vorbis", MimeTypes.AUDIO_VORBIS, 3), Triple("opus", MimeTypes.AUDIO_OPUS, 2))) {
            val first = song("${codec}_1")
            val second = song("${codec}_2")
            val found = found(first + second)

            assertEquals(audio(first, headers) + audio(second, headers), found.frames)
            assertEquals(listOf("One", "Two"), found.titles)
            assertEquals(listOf(0, audio(first, headers).size), found.titlePositions)
            assertEquals(listOf(mimeType, mimeType), found.formats.map { it.sampleMimeType })
            val packets = OggFile(second).packets.map { it.toByteArray() }
            assertArrayEquals(packets[0], found.formats[1].initializationData[0])
            if (codec == "vorbis") assertArrayEquals(packets[2], found.formats[1].initializationData[1])
        }
    }

    @Test
    fun `FLAC comes out as if it had come plain`() {
        val isAudio = { packet: List<Byte> -> packet.firstOrNull() == 0xFF.toByte() }
        val found = found(song("flac_1") + song("flac_2"))
        assertEquals(OggFile(song("flac_1")).packets.filter(isAudio) + OggFile(song("flac_2")).packets.filter(isAudio), found.frames)
        assertEquals(listOf("One", "Two"), found.titles)

        val format = found.formats[0]
        assertEquals(MimeTypes.AUDIO_FLAC, format.sampleMimeType)
        assertEquals(MimeTypes.AUDIO_OGG, format.containerMimeType)
        val plain = Samples.read(sampleFile("direct/plain.flac"), FlacExtractor()).format.initializationData[0]
        assertEquals(plain.size, format.initializationData[0].size)
        assertEquals(plain.take(8), format.initializationData[0].take(8))
    }

    @Test
    fun `packets on a damaged page are left out, and the ones it breaks`() {
        val song = song("vorbis_1")
        val whole = audio(song, 3)
        val damaged = OggFile(song).pages[3]
        song[damaged.end - 10]++
        val found = found(song)
        assertTrue("${found.frames.size} of ${whole.size}", found.frames.size in 1 until whole.size)
        assertTrue("Only whole packets", whole.containsAll(found.frames))
    }

    @Test
    fun `a packet can go on in the next page, if that isn't missing`() {
        val start = headers + oggPage(2, byteArrayOf(8), ByteArray(255), isOpen = true)
        val end = arrayOf(ByteArray(45), byteArrayOf(9))
        assertEquals(listOf(1, 300, 1), found(start + oggPage(3, *end, flags = CONTINUES)).frames.map { it.size })
        assertEquals(listOf(1, 1), found(start + oggPage(4, *end, flags = CONTINUES)).frames.map { it.size })
        assertEquals("The start is missing", listOf(1), found(headers + oggPage(3, *end, flags = CONTINUES)).frames.map { it.size })
        assertEquals("The end is missing", listOf(1, 45, 1), found(start + oggPage(3, *end)).frames.map { it.size })
    }

    @Test
    fun `it waits for the next song when it joins in the middle of one`() {
        val first = song("opus_1")
        val rest = first.copyOfRange(OggFile(first).pages[2].start + 40, first.size)
        assertEquals(audio(song("opus_2"), 2), found(rest + song("opus_2")).frames)
    }

    @Test
    fun `other streams at the same time are ignored`() {
        fun parts(song: ByteArray) = OggFile(song).pages.map { song.copyOfRange(it.start, it.end) }
        val ours = parts(song("opus_1"))
        val other = parts(song("vorbis_1"))
        val mixed = List(maxOf(ours.size, other.size)) { listOfNotNull(ours.getOrNull(it), other.getOrNull(it)) }.flatten()
        assertEquals(audio(song("opus_1"), 2), found(mixed.reduce(ByteArray::plus)).frames)
    }

    @Test
    fun `titles say who the artist is, if the station does`() {
        fun title(vararg comments: String): String? {
            val texts = comments.map { it.toByteArray() }
            val tags = ByteBuffer.allocate(16 + texts.sumOf { 4 + it.size }).order(ByteOrder.LITTLE_ENDIAN)
            tags.put("OpusTags".toByteArray()).putInt(0).putInt(texts.size)
            texts.forEach { tags.putInt(it.size).put(it) }
            return titleIn(tags.array())
        }
        assertEquals("Song", title("TITLE=Song"))
        assertEquals("Björk - Jóga", title("artist=Björk", "ALBUM=Homogenic", "title=Jóga"))
        assertEquals(null, title("ARTIST=Nobody"))
        assertEquals(null, title("TITLE= "))
    }

    @Test
    fun `audio with unreadable tags is still good`() {
        assertEquals(null, titleIn("OpusTags".toByteArray()))
        assertEquals(null, titleIn("OpusTags".toByteArray() + ByteArray(4) + ByteArray(4) { 0x7F }))
        assertEquals(null, titleIn("OpusTags".toByteArray() + ByteArray(40) { 0xFF.toByte() }))
    }

    @Test
    fun `it knows OGG by its start`() {
        assertTrue(OggExtractor().sniff(extractorInput(song("opus_1"))))
        assertFalse(OggExtractor().sniff(extractorInput(sampleFile("direct/plain.mp3"))))
    }

    /** The title of a song with these [tags], whose audio has to come out in any case. */
    private fun titleIn(tags: ByteArray): String? {
        val found = found(oggPage(0, head, flags = STARTS) + oggPage(1, tags) + oggPage(2, byteArrayOf(8)))
        assertEquals(1, found.frames.size)
        return found.titles.singleOrNull()
    }

    private val head = OggFile(song("opus_1")).packets[0].toByteArray()
    private val headers = oggPage(0, head, flags = STARTS) + oggPage(1, "OpusTags".toByteArray() + ByteArray(8))

    private companion object {
        const val CONTINUES = 1
        const val STARTS = 2
    }
}
