package com.armanmaurya.internetradio.data.remote.lyrics.lyricsplus

import com.armanmaurya.internetradio.data.remote.lyrics.LyricsFetchException
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class LyricsPlusProviderTest {

    private class FakeLyricsPlusApi(
        private val responseHandler: (url: String, title: String, artist: String?) -> LyricsPlusResponse
    ) : LyricsPlusApi {
        val urls = mutableListOf<String>()
        override suspend fun getLyrics(url: String, title: String, artist: String?, source: String): LyricsPlusResponse {
            urls += url
            return responseHandler(url, title, artist)
        }
    }

    private val oneLine = LyricsPlusResponse(
        type = "Line",
        lyrics = listOf(LyricsPlusLine(time = 1000L, text = "Only line", duration = 2000L))
    )

    private fun httpError(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody()))

    @Test
    fun `parses word and line synced lyrics from lyricsplus`() = runBlocking {
        val api = FakeLyricsPlusApi { _, _, _ ->
            LyricsPlusResponse(
                type = "Word",
                lyrics = listOf(
                    LyricsPlusLine(
                        time = 14200L,
                        text = "Hello world",
                        duration = 3000L,
                        syllabus = listOf(
                            LyricsPlusSyllable(text = "Hello ", time = 14200L, duration = 1000L),
                            LyricsPlusSyllable(text = "world", time = 15200L, duration = 2000L)
                        )
                    )
                )
            )
        }

        val provider = LyricsPlusProvider(api)
        val result = provider.searchLyrics(LyricsQuery(trackTitle = "Hello", artistName = "Adele"))

        assertNotNull(result)
        assertEquals("lyricsplus", result?.providerInfo?.id)
        assertEquals("lyricsplus:Hello|Adele", result?.locator)
        assertEquals(1, result?.syncedLyrics?.size)

        val line = result?.syncedLyrics?.first()
        assertEquals(14200L, line?.timestampMs)
        assertEquals("Hello world", line?.text)
        assertEquals(2, line?.words?.size)
        assertEquals("Hello ", line?.words?.get(0)?.text)
        assertEquals(14200L, line?.words?.get(0)?.startMs)
        assertEquals(15200L, line?.words?.get(0)?.endMs)
    }

    @Test
    fun `falls back to the next mirror and keeps using it`() = runBlocking {
        val dead = LyricsPlusProvider.MIRRORS[0]
        val alive = LyricsPlusProvider.MIRRORS[1]
        val api = FakeLyricsPlusApi { url, _, _ ->
            if (url.startsWith(dead)) throw httpError(530) else oneLine
        }
        val provider = LyricsPlusProvider(api)

        assertNotNull(provider.searchLyrics(LyricsQuery(trackTitle = "Song")))
        assertEquals(listOf("$dead/v2/lyrics/get", "$alive/v2/lyrics/get"), api.urls)

        api.urls.clear()
        assertNotNull(provider.searchLyrics(LyricsQuery(trackTitle = "Other song")))
        assertEquals(listOf("$alive/v2/lyrics/get"), api.urls)
    }

    @Test
    fun `404 from a live mirror is not found and does not try other mirrors`() = runBlocking {
        val api = FakeLyricsPlusApi { _, _, _ -> throw httpError(404) }
        val provider = LyricsPlusProvider(api)

        assertNull(provider.searchLyrics(LyricsQuery(trackTitle = "Unknown")))
        assertEquals(1, api.urls.size)
    }

    @Test(expected = LyricsFetchException::class)
    fun `network failure on every mirror is reported as a fetch error`(): Unit = runBlocking {
        val provider = LyricsPlusProvider(FakeLyricsPlusApi { _, _, _ -> throw IOException("offline") })
        provider.searchLyrics(LyricsQuery(trackTitle = "Song"))
    }
}
