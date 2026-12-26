package com.armanmaurya.internetradio.core.media.recorder

import com.armanmaurya.internetradio.core.media.recorder.backend.DirectStreamRecorder
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Stations and networks that misbehave: the recording goes on, with only the station's audio in it. */
@RunWith(RobolectricTestRunner::class)
class UnreliableStationTest {

    private class Answer(val contentType: String, val body: ByteArray, val thenSilent: Boolean = false)

    private class Sink : RecordingSink(title = "Station") {
        val saved = ByteArrayOutputStream()
        var extension: String? = null
        override suspend fun open(ext: String): OutputStream { extension = ext; return saved }
    }

    private val server = ServerSocket(0)
    private val open = Collections.synchronizedList(mutableListOf<Socket>())
    private val address = "http://127.0.0.1:${server.localPort}"

    @After
    fun tearDown() {
        server.close()
        open.forEach { it.close() }
    }

    /** Gives each connection the next of [answers]; the recording ends when there are no more. */
    private fun record(vararg answers: Answer): Sink {
        thread(isDaemon = true) {
            try {
                for (answer in answers) {
                    val socket = server.accept().also { open += it }
                    val request = socket.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) Unit
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: ${answer.contentType}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(answer.body)
                    out.flush()
                    if (!answer.thenSilent) socket.close()
                }
                server.close()
            } catch (_: IOException) {
                // Closed by tearDown
            }
        }
        val sink = Sink()
        runBlocking {
            withTimeout(15_000) {
                DirectStreamRecorder(
                    okHttpClient = OkHttpClient.Builder().readTimeout(500, TimeUnit.MILLISECONDS).build(),
                    onHlsDetected = { fail("It isn't HLS") }
                ).record(
                    config = RecordingConfig("$address/radio", "Station", minRetryDelayMs = 10, maxRetryDelayMs = 10, maxRetryDurationMs = 1_000),
                    sink = sink,
                    onBytesWritten = {}
                )
            }
        }
        return sink
    }

    private fun file(name: String) = javaClass.getResource("/direct/$name")!!.readBytes()
    private val page = Answer("text/html; charset=utf-8", "<html>Sign in to the Wi-Fi</html>".toByteArray())

    @Test
    fun `a web page isn't recorded`() {
        assertThrows(RecorderException.UnsupportedFormatException::class.java) { record(page) }
    }

    @Test
    fun `a web page isn't added when the connection comes back`() {
        val audio = file("plain.mp3")
        val sink = record(Answer("audio/mpeg", audio), page, Answer("audio/mpeg", audio))
        assertArrayEquals(audio + audio, sink.saved.toByteArray())
    }

    @Test
    fun `it connects again when the station goes silent`() {
        val audio = file("plain.mp3")
        val sink = record(Answer("audio/mpeg", audio, thenSilent = true), Answer("audio/mpeg", audio))
        assertArrayEquals(audio + audio, sink.saved.toByteArray())
    }

    @Test
    fun `a list that names the stream is followed`() {
        val audio = file("plain.mp3")
        val list = "#EXTM3U\n#EXTINF:0,ROCK ANTENNE\n$address/stream\n".toByteArray()
        val sink = record(Answer("audio/x-mpegurl", list), Answer("audio/mpeg", audio))
        assertArrayEquals(audio, sink.saved.toByteArray())
    }

    @Test
    fun `the audio tells what it is when nothing else does`() {
        // Joined in the middle of a frame, as live streams are
        val mp3 = file("plain.mp3").drop(50).toByteArray()
        assertEquals("mp3", record(Answer("application/octet-stream", mp3)).extension)
    }

    @Test
    fun `audio wrapped in FLV or TS is saved plain, also after a drop`() {
        for ((wrapped, plain) in listOf("wrapped_aac.flv" to "plain.aac", "wrapped_mp3.flv" to "plain.mp3")) {
            val sink = UnreliableStationTest().run {
                try { record(Answer("application/flv", file(wrapped)), Answer("application/flv", file(wrapped))) } finally { tearDown() }
            }
            assertEquals(plain.substringAfter("."), sink.extension)
            assertArrayEquals(wrapped, file(plain) + file(plain), sink.saved.toByteArray())
        }
        val sink = UnreliableStationTest().run {
            try { record(Answer("application/octet-stream", file("wrapped_aac.ts"))) } finally { tearDown() }
        }
        assertEquals("aac", sink.extension)
        assertArrayEquals(file("plain.aac"), sink.saved.toByteArray())
    }
}
