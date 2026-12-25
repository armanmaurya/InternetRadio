package com.armanmaurya.internetradio.data.remote.lyrics.betterlyrics

import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class BetterLyricsProviderTest {

    private class FakeBetterLyricsApi(
        private val responseHandler: (String, String?) -> BetterLyricsResponse
    ) : BetterLyricsApi {
        override suspend fun getLyrics(song: String, artist: String?): BetterLyricsResponse {
            return responseHandler(song, artist)
        }
    }

    private val ttml = """
        <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
        <p begin="00:01.000" end="00:03.000"><span begin="00:01.000" end="00:02.000">Hello </span><span begin="00:02.000" end="00:03.000">world</span></p>
        <p begin="00:04.000" end="00:06.000"><span begin="00:04.000" end="00:06.000">Again</span></p>
        </div></body></tt>
    """.trimIndent()

    @Test
    fun `reads the ttml field of the live getLyrics reply`() = runBlocking {
        // Shape the server actually returns: {"ttml": "<tt ...>"}
        val response = Gson().fromJson(Gson().toJson(mapOf("ttml" to ttml)), BetterLyricsResponse::class.java)
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { _, _ -> response })

        val result = provider.searchLyrics(LyricsQuery(trackTitle = "Test Song", artistName = "Test Artist"))

        assertNotNull(result)
        assertEquals("betterlyrics", result?.providerInfo?.id)
        assertEquals(2, result?.syncedLyrics?.size)
        assertEquals(1000L, result?.syncedLyrics?.get(0)?.timestampMs)
        assertTrue(result?.hasWordSync == true)
        assertEquals("betterlyrics:Test Song|Test Artist", result?.locator)
    }

    @Test
    fun `reads the lyrics field of the ttml endpoint reply`() = runBlocking {
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { _, _ -> BetterLyricsResponse(lyrics = ttml) })

        val result = provider.searchLyrics(LyricsQuery(trackTitle = "Test Song"))

        assertEquals(2, result?.syncedLyrics?.size)
    }

    @Test
    fun `parses lrc documents`() = runBlocking {
        val lrc = "[00:01.00]Line one\n[00:05.50]Line two"
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { _, _ -> BetterLyricsResponse(ttml = lrc) })

        val result = provider.searchLyrics(LyricsQuery(trackTitle = "Test Song"))

        assertEquals(5500L, result?.syncedLyrics?.get(1)?.timestampMs)
        assertEquals(lrc, result?.rawLrc)
    }

    @Test
    fun `empty reply is not found`() = runBlocking {
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { _, _ -> BetterLyricsResponse() })

        assertNull(provider.searchLyrics(LyricsQuery(trackTitle = "Test Song")))
    }

    @Test
    fun `uncached song answering 401 is not found`() = runBlocking {
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { _, _ ->
            throw HttpException(Response.error<Any>(401, "{}".toResponseBody()))
        })

        assertNull(provider.searchLyrics(LyricsQuery(trackTitle = "Uncached", artistName = "Nobody")))
    }

    @Test
    fun `fetches by locator token`() = runBlocking {
        var asked: Pair<String, String?>? = null
        val provider = BetterLyricsProvider(FakeBetterLyricsApi { song, artist ->
            asked = song to artist
            BetterLyricsResponse(ttml = "[00:02.00]Locator line")
        })

        val result = provider.fetchByLocator("Song Name|Artist Name")

        assertEquals("Song Name" to "Artist Name", asked)
        assertEquals("Locator line", result?.syncedLyrics?.get(0)?.text)
    }
}
