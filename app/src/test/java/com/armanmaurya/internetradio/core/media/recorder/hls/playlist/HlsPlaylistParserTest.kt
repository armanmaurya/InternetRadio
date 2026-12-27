package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import androidx.media3.common.ParserException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HlsPlaylistParserTest {

    private val url = "https://radio.test/live/index.m3u8?token=1"

    private fun media(vararg lines: String) =
        HlsPlaylistParser.parseMediaPlaylist(url, "#EXTM3U\n#EXT-X-TARGETDURATION:6\n" + lines.joinToString("\n"))

    private fun titleOf(text: String) = media("#EXTINF:6,$text", "a.ts").segments.single().title

    @Test
    fun `a list tells the address, number and length of each piece`() {
        val list = media("#EXT-X-MEDIA-SEQUENCE:7", "#EXTINF:5.5,", "a.ts?x=1", "#EXTINF:6", "/b.ts", "#EXTINF:-1,", "https://cdn.test/c.ts")
        assertEquals(6_000_000L, list.targetDurationUs)
        assertEquals(
            listOf("https://radio.test/live/a.ts?x=1", "https://radio.test/b.ts", "https://cdn.test/c.ts"),
            list.segments.map { it.dataSpec.url }
        )
        assertEquals(listOf(7L, 8L, 9L), list.segments.map { it.mediaSequence })
        assertEquals("One without a length has the usual one", listOf(5_500_000L, 6_000_000L, 6_000_000L), list.segments.map { it.durationUs })
        assertFalse(list.hasEndTag)
    }

    @Test
    fun `a finished list says so`() {
        assertTrue(media("#EXTINF:6,", "a.ts", "#EXT-X-ENDLIST").hasEndTag)
    }

    @Test
    fun `lists written on other systems, or with things nobody knows, are fine`() {
        val text = "\uFEFF#EXTM3U \r\n#EXT-X-TARGETDURATION:5.96\r\n\r\n# a comment\r\n#EXT-X-NEW:1\r\n  #EXTINF:4,\r\n  a.ts  \r\n"
        val list = HlsPlaylistParser.parseMediaPlaylist(url, text)
        assertEquals("https://radio.test/live/a.ts", list.segments.single().dataSpec.url)
        assertEquals(5_960_000L, list.targetDurationUs)
    }

    @Test
    fun `only a list is a list`() {
        for (text in listOf("", "<html></html>", "ID3", "\n\n")) {
            assertThrows(ParserException::class.java) { HlsPlaylistParser.parseMediaPlaylist(url, text) }
            assertThrows(ParserException::class.java) { HlsPlaylistParser.parseMultivariantPlaylist(url, text) }
        }
    }

    @Test
    fun `pieces can be parts of one file`() {
        val list = media(
            "#EXTINF:6,", "#EXT-X-BYTERANGE:100@50", "a.ts",
            "#EXTINF:6,", "#EXT-X-BYTERANGE:70", "a.ts",
            "#EXTINF:6,", "#EXT-X-BYTERANGE:30", "b.ts",
            "#EXTINF:6,", "c.ts"
        )
        assertEquals(listOf(50L to 100L, 150L to 70L, 0L to 30L, 0L to null), list.segments.map { it.dataSpec.position to it.dataSpec.length })
    }

    @Test
    fun `pieces can have something to load before them`() {
        val list = media("#EXTINF:6,", "a.ts", "#EXT-X-MAP:URI=\"init.mp4\",BYTERANGE=\"600@20\"", "#EXTINF:6,", "a.m4s", "#EXTINF:6,", "b.m4s")
        assertNull(list.segments[0].initializationSegment)
        val header = list.segments[1].initializationSegment!!.dataSpec
        assertEquals(Triple("https://radio.test/live/init.mp4", 20L, 600L), Triple(header.url, header.position, header.length))
        assertEquals("https://radio.test/live/init.mp4", list.segments[2].initializationSegment!!.dataSpec.url)
    }

    @Test
    fun `pieces can be encrypted, with a key that depends on their number or not`() {
        val list = media(
            "#EXT-X-MEDIA-SEQUENCE:258",
            "#EXTINF:6,", "a.ts",
            "#EXT-X-KEY:METHOD=AES-128,URI=\"key?a=1,2\"",
            "#EXTINF:6,", "b.ts",
            "#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0x0A0B",
            "#EXT-X-MAP:URI=\"init.mp4\"",
            "#EXTINF:6,", "c.ts",
            "#EXT-X-KEY:METHOD=NONE",
            "#EXTINF:6,", "d.ts"
        )
        val keys = list.segments.map { it.encryptionKey }
        assertNull(keys[0])
        assertEquals("https://radio.test/live/key?a=1,2", keys[1]!!.url)
        assertArrayEquals(ByteArray(14) + byteArrayOf(1, 3), keys[1]!!.iv) // 259
        assertArrayEquals(ByteArray(14) + byteArrayOf(10, 11), keys[2]!!.iv)
        assertArrayEquals(keys[2]!!.iv, list.segments[2].initializationSegment!!.encryptionKey!!.iv)
        assertNull(keys[3])
    }

    @Test
    fun `a whole start value for the key is taken as it is`() {
        val start = "F0E1D2C3B4A5968778695A4B3C2D1E0F"
        val list = media("#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0x$start", "#EXTINF:6,", "a.ts")
        assertEquals(start, list.segments.single().encryptionKey!!.iv.joinToString("") { "%02X".format(it) })
    }

    @Test
    fun `of several kinds of keys the usable one counts`() {
        val other = "#EXT-X-KEY:METHOD=AES-128,URI=\"skd://1\",KEYFORMAT=\"com.apple.streamingkeydelivery\""
        val usual = "#EXT-X-KEY:METHOD=AES-128,URI=\"key\",KEYFORMAT=\"identity\""
        for (keys in listOf(listOf(other, usual), listOf(usual, other))) {
            val list = media(*keys.toTypedArray(), "#EXTINF:6,", "a.ts")
            assertEquals("https://radio.test/live/key", list.segments.single().encryptionKey!!.url)
        }
    }

    @Test
    fun `what can't be decrypted is reported as unsupported`() {
        for (key in listOf(
            "METHOD=SAMPLE-AES,URI=\"key\"",
            "METHOD=SAMPLE-AES-CTR,URI=\"data:,1\",KEYFORMAT=\"urn:uuid:edef8ba9\"",
            "METHOD=AES-128,URI=\"skd://1\",KEYFORMAT=\"com.apple.streamingkeydelivery\""
        )) {
            val error = assertThrows(ParserException::class.java) { media("#EXT-X-KEY:$key", "#EXTINF:6,", "a.ts") }
            assertFalse(key, error.contentIsMalformed)
        }
    }

    @Test
    fun `it says which pieces don't follow on, and which are missing`() {
        val list = media("#EXTINF:6,", "a.ts", "#EXT-X-DISCONTINUITY", "#EXTINF:6,", "b.ts", "#EXTINF:6,", "#EXT-X-GAP", "c.ts", "#EXTINF:6,", "d.ts")
        assertEquals(listOf(false, true, false, false), list.segments.map { it.isDiscontinuity })
        assertEquals(listOf(false, false, true, false), list.segments.map { it.hasGapTag })
    }

    @Test
    fun `pieces have a date, also those after the one that says it`() {
        val list = media(
            "#EXTINF:6,", "a.ts",
            "#EXT-X-PROGRAM-DATE-TIME:2026-12-26T20:00:00.500+05:30", "#EXTINF:6,", "b.ts", "#EXTINF:4,", "c.ts",
            "#EXT-X-PROGRAM-DATE-TIME:2026-12-26T14:31:00Z", "#EXTINF:6,", "d.ts"
        )
        val seconds = list.segments.map { segment -> segment.dateTimeUs?.let { it / 1_000_000.0 - 1_798_295_400 } }
        assertEquals(listOf(null, 0.5, 6.5, 60.0), seconds)
        assertNull(media("#EXT-X-PROGRAM-DATE-TIME:today", "#EXTINF:6,", "a.ts").segments.single().dateTimeUs)
    }

    @Test
    fun `titles are only what looks like a song`() {
        assertEquals("Björk - Jóga", titleOf("Björk - Jóga"))
        assertEquals("Song, with a comma", titleOf(" \"Song, with a comma\" "))
        assertEquals("Björk - Jóga", titleOf("title=\"Jóga\",artist=\"Björk\",url=\"\""))
        assertEquals("Jóga", titleOf("artist=\"\",title=\"Jóga\""))
        for (text in listOf("", " ", "no desc", "live", "null", "None", "1234-5.6", "title=\"\",artist=\"Björk\"")) assertNull(text, titleOf(text))
    }

    @Test
    fun `a list of qualities names them, and lists with only the sound`() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Other, too",URI="other.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Main",DEFAULT=YES,URI="main.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="b",NAME="In the video",DEFAULT=YES
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="a",URI="text.m3u8"
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=900,BANDWIDTH=100,FRAME-RATE=0.000
            low.m3u8
            #EXT-X-STREAM-INF:CODECS="mp4a.40.2,avc1",BANDWIDTH=200,AUDIO="a"

            https://cdn.test/video.m3u8
        """.trimIndent()
        assertTrue(HlsPlaylistParser.isMultivariantPlaylist(text))
        assertFalse(HlsPlaylistParser.isMultivariantPlaylist("#EXTM3U\n#EXTINF:6,\na.ts"))
        val list = HlsPlaylistParser.parseMultivariantPlaylist(url, text)
        assertEquals(listOf("https://radio.test/live/low.m3u8", "https://cdn.test/video.m3u8"), list.variants.map { it.url })
        assertEquals(listOf(100, 200), list.variants.map { it.bandwidth })
        assertEquals(listOf(null, "a"), list.variants.map { it.audioGroupId })
        assertEquals(listOf("https://radio.test/live/other.m3u8", "https://radio.test/live/main.m3u8", null), list.audios.map { it.url })
        assertEquals(listOf("a", "a", "b"), list.audios.map { it.groupId })
        assertEquals(listOf(false, true, true), list.audios.map { it.isDefault })
    }
}
