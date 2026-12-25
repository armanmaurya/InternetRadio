package com.armanmaurya.internetradio.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class LrcLibApiTest {

    private val sent = mutableListOf<Request>()

    private val api: LrcLibApi = Retrofit.Builder()
        .baseUrl("https://lrclib.net/")
        .client(
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    sent += chain.request()
                    val body = if (chain.request().url.encodedPath.startsWith("/api/get/")) "{}" else "[]"
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()
        )
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(LrcLibApi::class.java)

    @Test
    fun `every call sends the app id header`() = runBlocking {
        api.searchLyrics("hello")
        api.searchLyricsExplicit("Hello", "Adele")
        api.getLyricsById(42L)

        assertEquals(3, sent.size)
        sent.forEach { request ->
            assertEquals(request.url.toString(), LrcLibApi.APP_ID, request.header("Lrclib-App-Id"))
        }
    }
}
