package com.armanmaurya.internetradio.data.remote.lyrics.lrcred

import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class LrcRedLyricsProviderTest {

    private class FakeLrcRedApi(
        private val hits: List<LrcRedHit>,
        private val documents: Map<String, String> = emptyMap()
    ) : LrcRedApi {
        val downloaded = mutableListOf<String>()
        override suspend fun search(track: String, artist: String?) = LrcRedSearchResponse(hits)
        override suspend fun getTtml(isrc: String): ResponseBody {
            downloaded += isrc
            val doc = documents[isrc] ?: throw HttpException(Response.error<Any>(404, "".toResponseBody()))
            return doc.toResponseBody()
        }
    }

    private fun hit(isrc: String, title: String, artist: String, timing: String = "word") =
        LrcRedHit(id = isrc, isrc = isrc, trackName = title, artistName = artist, timingType = timing)

    private val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="10.228" end="15.128"><span begin="10.228" end="11.086">Hum</span> <span begin="11.086" end="12.000">tere</span></p></div></body></tt>"""

    @Test
    fun `matches title ignoring brackets and one of several artists`() = runBlocking {
        val api = FakeLrcRedApi(
            hits = listOf(
                hit("INS172300194", "Kesariya (Lost Frequencies Remix)", "Pritam, Arijit Singh, Lost Frequencies"),
                hit("INS172203702", "Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh, Amitabh Bhattacharya")
            ),
            documents = mapOf("INS172203702" to ttml)
        )

        val result = LrcRedLyricsProvider(api).searchLyrics(LyricsQuery("Kesariya", "Arijit Singh"))

        assertEquals(listOf("INS172203702"), api.downloaded)
        assertEquals("lrcred:INS172203702", result?.locator)
        assertEquals("Hum tere", result?.syncedLyrics?.single()?.text)
        assertTrue(result?.hasWordSync == true)
    }

    @Test
    fun `rejects lrc red's closest guesses for songs it doesn't have`() = runBlocking {
        val api = FakeLrcRedApi(hits = listOf(hit("USUM71923541", "ZZZ", "Arin Ray")))

        assertNull(LrcRedLyricsProvider(api).searchLyrics(LyricsQuery("Zzz Nonexistent", "Nobody")))
        assertNull(LrcRedLyricsProvider(api).searchLyrics(LyricsQuery("ZZZ", "Someone Else")))
        assertTrue(api.downloaded.isEmpty())
    }

    @Test
    fun `asks for a remix only when the playing title is one`() {
        val hits = listOf(
            hit("A", "Blinding Lights", "The Weeknd", timing = "line"),
            hit("B", "Blinding Lights (Remix)", "The Weeknd, ROSALÍA")
        )

        assertEquals("A", LrcRedLyricsProvider.selectBest(hits, "Blinding Lights", "The Weeknd")?.isrc)
        assertEquals("B", LrcRedLyricsProvider.selectBest(hits, "Blinding Lights (Remix)", "Rosalia")?.isrc)
    }

    @Test
    fun `prefers word timing among equal matches`() {
        val hits = listOf(
            hit("LINE", "Song", "Artist", timing = "line"),
            hit("WORD", "Song", "Artist feat. Other", timing = "word")
        )

        assertEquals("WORD", LrcRedLyricsProvider.selectBest(hits, "Song", "Artist")?.isrc)
    }

    @Test
    fun `fetches by isrc locator`() = runBlocking {
        val api = FakeLrcRedApi(hits = emptyList(), documents = mapOf("INS181303031" to ttml))

        val result = LrcRedLyricsProvider(api).fetchByLocator("INS181303031")

        assertEquals(1, result?.syncedLyrics?.size)
    }

    @Test
    fun `missing document is not found`() = runBlocking {
        val api = FakeLrcRedApi(hits = listOf(hit("GONE", "Song", "Artist")))

        assertNull(LrcRedLyricsProvider(api).searchLyrics(LyricsQuery("Song", "Artist")))
    }
}
