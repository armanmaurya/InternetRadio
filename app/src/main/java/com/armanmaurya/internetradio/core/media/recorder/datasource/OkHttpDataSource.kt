package com.armanmaurya.internetradio.core.media.recorder.datasource

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.STREAM_PROTOCOLS
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
internal class OkHttpDataSource private constructor(private val factory: Factory) : DataSource {
    private var call: Call? = null
    private var response: Response? = null
    private var bytesLeft = 0L

    override val url: String get() = openResponse().request.url.toString()

    override fun open(dataSpec: DataSpec) {
        val url = dataSpec.url.toHttpUrlOrNull() ?: throw MalformedURLException(dataSpec.url)
        val request = Request.Builder().url(url).header("User-Agent", factory.userAgent)
        if (dataSpec.position > 0 || dataSpec.length != null) {
            val last = dataSpec.length?.let { dataSpec.position + it - 1 }
            request.header("Range", "bytes=${dataSpec.position}-${last ?: ""}")
        }
        dataSpec.headers.forEach(request::header)

        val response = factory.start(request.build()).also { call = it }.execute().also { response = it }
        if (!response.isSuccessful) throw DataSource.InvalidResponseCodeException(response.code)
        if (response.code != HttpURLConnection.HTTP_PARTIAL) response.body.source().skip(dataSpec.position)
        bytesLeft = dataSpec.length ?: Long.MAX_VALUE
    }

    override fun responseHeader(name: String): String? = openResponse().header(name)

    override fun peek(length: Int): ByteArray {
        val source = openResponse().body.source()
        source.request(length.toLong())
        return source.peek().readByteArray(minOf(length.toLong(), source.buffer.size))
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (bytesLeft == 0L) return C.RESULT_END_OF_INPUT
        val count = openResponse().body.source().read(buffer, offset, minOf(length.toLong(), bytesLeft).toInt())
        if (count > 0) bytesLeft -= count
        return count
    }

    override fun close() {
        // Otherwise it would wait for more, to use the connection again
        call?.let(factory::end)
        response?.close()
        call = null
        response = null
    }

    private fun openResponse() = checkNotNull(response) { "It isn't open" }

    /** The sources it creates belong together, so that all of them can be stopped at once. */
    class Factory(
        client: OkHttpClient,
        val userAgent: String,
        readTimeoutMs: Long = 15_000L
    ) : DataSource.Factory {
        private val client = client.newBuilder()
            .cache(null)
            .protocols(STREAM_PROTOCOLS)
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
        private val calls = mutableSetOf<Call>()
        private var isReleased = false

        override fun createDataSource(): DataSource = OkHttpDataSource(this)

        /** Ends everything that is being read, also in other threads. Nothing can be opened after this. */
        fun release() {
            val open = synchronized(calls) {
                isReleased = true
                calls.toList()
            }
            open.forEach(Call::cancel)
        }

        internal fun start(request: Request): Call = synchronized(calls) {
            if (isReleased) throw IOException("The recording was stopped")
            client.newCall(request).also(calls::add)
        }

        internal fun end(call: Call) {
            call.cancel()
            synchronized(calls) { calls.remove(call) }
        }
    }
}
