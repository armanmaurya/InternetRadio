package com.armanmaurya.internetradio.data.remote

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PictureInterceptorTest {

    private var closed = false

    private fun load(contentType: String?, body: Source): ByteArray = OkHttpClient.Builder()
        .addInterceptor(PictureInterceptor())
        .addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(body.buffer().asResponseBody(contentType?.toMediaTypeOrNull())).build()
        }
        .build()
        .newCall(Request.Builder().url("http://radio.test/logo").build())
        .execute().use { it.body.bytes() }

    @Test
    fun `a live stream given as the logo isn't downloaded`() {
        for (type in listOf("audio/mpeg", "audio/aacp", "audio/flac", "application/ogg", "video/mp2t")) {
            closed = false
            val endless = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long = throw AssertionError("$type was read")
                override fun timeout() = Timeout.NONE
                override fun close() { closed = true }
            }
            assertThrows(type, IOException::class.java) { load(type, endless) }
            assertTrue(type, closed)
        }
    }

    @Test
    fun `pictures are, also when the server doesn't say what they are`() {
        for (type in listOf("image/png", "image/svg+xml", "application/octet-stream", "text/plain", null)) {
            assertEquals("picture", String(load(type, Buffer().writeUtf8("picture"))))
        }
    }
}
