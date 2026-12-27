package com.armanmaurya.internetradio.core.media.recorder

import androidx.media3.common.C
import androidx.media3.common.ParserException
import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.OkHttpDataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.readToEnd
import com.armanmaurya.internetradio.core.media.recorder.testutil.Answer
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeStation
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class StreamResolverTest {

    private val audio = sampleFile("direct/plain.mp3")
    private var answers = mapOf<String, Answer>()
    private val station = FakeStation { answers[it.path] ?: Answer.error(404) }
    private val sources = mutableListOf<OpenSource>()
    private val resolver = StreamResolver {
        OpenSource(OkHttpDataSource.Factory(OkHttpClient(), "Recorder/1.0").createDataSource()).also { sources += it }
    }

    private class OpenSource(source: DataSource) : DataSource by source {
        private val source = source
        var isClosed = false
        override fun close() { isClosed = true; source.close() }
    }

    @After
    fun tearDown() = station.close()

    /** Looks at the first of the [answers]. */
    private fun resolve(vararg answers: Pair<String, Answer>): ResolvedStream {
        this.answers = answers.toMap()
        return resolver.resolve(station.address + answers.first().first)
    }

    private fun assertLeadsToAudio(list: String, path: String = "/list") {
        val stream = resolve(path to Answer.text(list), "/audio" to Answer(audio), "/audio?a=1&b=2" to Answer(audio))
        assertEquals(C.CONTENT_TYPE_OTHER, stream.contentType)
        assertArrayEquals(list, audio, stream.dataSource.readToEnd())
    }

    private fun failure(vararg answers: Pair<String, Answer>): IOException {
        val error = assertThrows(IOException::class.java) { resolve(*answers) }
        assertTrue("Nothing stays open", sources.all { it.isClosed })
        return error
    }

    @Test
    fun `audio is audio, whatever its address and type say`() {
        for (path in listOf("/live", "/live.m3u8", "/live.pls")) {
            val stream = resolve(path to Answer(audio, "Content-Type" to "application/vnd.apple.mpegurl"))
            assertEquals(C.CONTENT_TYPE_OTHER, stream.contentType)
            assertArrayEquals(audio, stream.dataSource.readToEnd())
        }
    }

    /** Silence in MP3 is all the letter U, except for the start of each frame. */
    @Test
    fun `a station that is silent at the start is audio too`() {
        val frame = byteArrayOf(-1, 0xFB.toByte(), 0xE0.toByte(), 0x64) + ByteArray(1041) { 'U'.code.toByte() }
        val silence = frame.drop(100).toByteArray() + frame + frame
        val stream = resolve("/live" to Answer(silence))
        assertEquals(C.CONTENT_TYPE_OTHER, stream.contentType)
        assertArrayEquals(silence, stream.dataSource.readToEnd())
    }

    @Test
    fun `an HLS list is one, whatever its address and type say`() {
        val list = "\n#EXTM3U\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST"
        val stream = resolve("/live.mp3" to Answer.text(list, "Content-Type" to "audio/mpeg"))
        assertEquals(C.CONTENT_TYPE_HLS, stream.contentType)
        assertEquals("${station.address}/live.mp3", stream.dataSource.url)
        assertEquals("It's still there to be read", list, stream.dataSource.readToEnd().decodeToString())
    }

    @Test
    fun `it asks the station for song titles`() {
        resolve("/live" to Answer(audio))
        assertEquals("1", station.requests.single().headers["icy-metadata"])
        assertEquals("close", station.requests.single().headers["connection"])
    }

    @Test
    fun `it follows all kinds of lists to the audio`() {
        val url = "${station.address}/audio"
        assertLeadsToAudio("#EXTM3U\r\n#EXTINF:-1,Radio\r\n$url\r\n")
        assertLeadsToAudio("\uFEFF#EXTM3U\n#EXTINF:0,Radio - http://radio.test/\n\n$url")
        assertLeadsToAudio(url)
        assertLeadsToAudio("[playlist]\nNumberOfEntries=1\nTitle1=Radio\nFile1=$url\nLength1=-1\nVersion=2\n")
        assertLeadsToAudio("[Playlist]\r\nfile1 = $url\r\n")
        assertLeadsToAudio("[Reference]\r\nRef1=$url\r\n")
        assertLeadsToAudio("<asx version=\"3.0\"><entry><moreinfo href=\"http://radio.test/\"/><ref href = \"$url?a=1&amp;b=2\" /></entry></asx>")
        assertLeadsToAudio("<ASX><ENTRY>\n<REF HREF='$url'/></ENTRY></ASX>")
        assertLeadsToAudio(
            "<?xml version=\"1.0\"?>\n<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\">" +
                "<trackList><track><location>\n$url\n</location></track></trackList></playlist>"
        )
    }

    @Test
    fun `addresses in lists can be relative`() {
        assertLeadsToAudio("#EXTM3U\naudio", path = "/list.m3u")
        assertLeadsToAudio("#EXTM3U\n../audio", path = "/lists/list.m3u")
        assertLeadsToAudio("[playlist]\nFile1=/audio", path = "/list.pls")
        val moved = Answer(ByteArray(0), "Location" to "/there/list.m3u", status = "HTTP/1.1 302 Found", hasLength = true)
        val stream = resolve("/list.m3u" to moved, "/there/list.m3u" to Answer.text("#EXTM3U\naudio"), "/there/audio" to Answer(audio))
        assertArrayEquals("They start where the list really was", audio, stream.dataSource.readToEnd())
    }

    @Test
    fun `text in a list isn't an address`() {
        assertLeadsToAudio("------- S P A C E   R A D I O -------\n----\n\n# hello\n${station.address}/audio\n", path = "/list.m3u")
        assertLeadsToAudio("#EXTM3U\n" + "#hello\n".repeat(500) + "${station.address}/audio")
    }

    @Test
    fun `it follows lists to other lists`() {
        val stream = resolve(
            "/1" to Answer.text("[playlist]\nFile1=${station.address}/2"),
            "/2" to Answer.text("#EXTM3U\n3.m3u8"),
            "/3.m3u8" to Answer.text("#EXTM3U\n#EXT-X-TARGETDURATION:6")
        )
        assertEquals(C.CONTENT_TYPE_HLS, stream.contentType)
        assertEquals("${station.address}/3.m3u8", stream.dataSource.url)
        assertEquals(listOf(true, true, false), sources.map { it.isClosed })
    }

    @Test
    fun `it goes to the next address in a list when one doesn't work`() {
        assertLeadsToAudio("#EXTM3U\nrtsp://radio.test/live\n${station.address}/gone\n${station.address}/audio")
    }

    @Test
    fun `it only tries a few of the addresses in a list`() {
        failure("/list" to Answer.text("#EXTM3U\n" + "/gone\n".repeat(20)))
        assertEquals(listOf("/list", "/gone", "/gone", "/gone"), station.requests.map { it.path })
    }

    @Test
    fun `it doesn't go round in circles`() {
        failure("/list" to Answer.text("#EXTM3U\n/list\n/list"))
        assertTrue("${station.requests.size} requests", station.requests.size < 50)
    }

    @Test
    fun `a web page is neither audio nor a list`() {
        val page = "<!DOCTYPE html>\n<html>\n<a href=\"http://radio.test/\">\nhttp://radio.test/\n</a></html>"
        val error = failure("/live" to Answer.text(page)) as ParserException
        assertTrue(error.contentIsMalformed)
        assertEquals(1, station.requests.size)
    }

    @Test
    fun `it says when a kind of stream is not supported`() {
        val error = failure("/live.mpd" to Answer.text("<?xml version=\"1.0\"?>\n<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"></MPD>")) as ParserException
        assertFalse(error.contentIsMalformed)
    }

    @Test
    fun `no answer at all is a lost connection`() {
        assertFalse(failure("/live" to Answer()) is ParserException)
    }
}
