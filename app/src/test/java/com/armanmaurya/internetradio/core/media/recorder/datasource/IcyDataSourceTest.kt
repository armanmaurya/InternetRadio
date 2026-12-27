package com.armanmaurya.internetradio.core.media.recorder.datasource

import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class IcyDataSourceTest {

    private val audio = ByteArray(100) { it.toByte() }
    private val titles = mutableListOf<String>()

    /** [text] the way stations put it among the audio: its length in blocks of 16 bytes, then the blocks. */
    private fun block(text: ByteArray): ByteArray {
        val blocks = (text.size + 15) / 16
        return byteArrayOf(blocks.toByte()) + text.copyOf(blocks * 16)
    }

    private fun block(text: String) = block(text.toByteArray())

    private fun source(stream: ByteArray) = IcyDataSource(FakeDataSource(stream), 20) { titles += it }
    private fun titleIn(text: ByteArray): String? {
        titles.clear()
        source(ByteArray(20) + block(text)).readToEnd()
        return titles.singleOrNull()
    }

    private fun titleIn(text: String) = titleIn(text.toByteArray())

    @Test
    fun `titles are taken out of the audio, at their place`() {
        val stream = audio.copyOf(20) + block("StreamTitle='One';StreamUrl='';") + audio.copyOfRange(20, 40) + block("") +
            audio.copyOfRange(40, 60) + block("StreamTitle='Two';") + audio.copyOfRange(60, 70)
        val source = source(stream)
        val read = mutableListOf<Byte>()
        val places = mutableMapOf<String, Int>()
        val buffer = ByteArray(7)
        while (true) {
            val before = read.size
            val count = source.read(buffer, 0, buffer.size)
            titles.lastOrNull()?.let { if (it !in places) places[it] = before }
            if (count == -1) break
            read += buffer.take(count)
        }
        assertArrayEquals(audio.copyOf(70), read.toByteArray())
        assertEquals(mapOf("One" to 20, "Two" to 60), places)
    }

    @Test
    fun `titles can have any characters`() {
        assertEquals("Don't Stop 'Til You Get Enough", titleIn("StreamTitle='Don't Stop 'Til You Get Enough';StreamUrl='http://a';"))
        assertEquals("Björk; Jóga", titleIn("StreamTitle='Björk; Jóga';"))
        assertEquals("Björk", titleIn("StreamTitle='Björk';".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("No end", titleIn("StreamTitle='No end'"))
    }

    @Test
    fun `nothing is made up when there is no title`() {
        assertEquals(null, titleIn("StreamTitle='';"))
        assertEquals(null, titleIn("StreamTitle=' ';"))
        assertEquals(null, titleIn("StreamUrl='http://a';"))
    }

    @Test
    fun `a stream that ends within a title just ends`() {
        val source = source(audio.copyOf(20) + block("StreamTitle='One';").copyOf(10))
        assertArrayEquals(audio.copyOf(20), source.readToEnd())
        assertEquals(emptyList<String>(), titles)
    }
}
