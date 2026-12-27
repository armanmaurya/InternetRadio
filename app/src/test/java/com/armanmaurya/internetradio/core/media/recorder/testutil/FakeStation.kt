package com.armanmaurya.internetradio.core.media.recorder.testutil

import java.io.Closeable
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** What a station sends. */
internal class Answer(
    val body: ByteArray = ByteArray(0),
    vararg val headers: Pair<String, String>,
    val status: String = "HTTP/1.1 200 OK",
    /** Whether it says how much is coming, as for files but not for live audio. */
    val hasLength: Boolean = false,
    /** Whether it keeps the connection open without sending any more, instead of closing it. */
    val thenSilent: Boolean = false
) {
    companion object {
        fun file(body: ByteArray, vararg headers: Pair<String, String>) = Answer(body, *headers, hasLength = true)
        fun text(body: String, vararg headers: Pair<String, String>) = file(body.toByteArray(), *headers)
        fun error(code: Int) = Answer(status = "HTTP/1.1 $code Error", hasLength = true)
    }
}

/** A station on this computer, that gives each request what [answer] says. */
internal class FakeStation(private val answer: (Request) -> Answer) : Closeable {
    class Request(val path: String, val headers: Map<String, String>)

    private val server = ServerSocket(0)
    private val sockets = CopyOnWriteArrayList<Socket>()
    val requests = CopyOnWriteArrayList<Request>()
    val address = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            try {
                while (true) server.accept().let { socket -> sockets += socket; thread(isDaemon = true) { serve(socket) } }
            } catch (_: IOException) {
                // Closed
            }
        }
    }

    private fun serve(socket: Socket) {
        try {
            val lines = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
            val headers = lines.drop(1).associate { it.substringBefore(":").lowercase() to it.substringAfter(":").trim() }
            val request = Request(lines[0].split(" ")[1], headers).also { requests += it }
            val answer = answer(request)
            val length = if (answer.hasLength) listOf("Content-Length" to "${answer.body.size}") else emptyList()
            val head = answer.headers.toList() + length + ("Connection" to "close")
            val out = socket.getOutputStream()
            out.write((answer.status + "\r\n" + head.joinToString("") { (name, value) -> "$name: $value\r\n" } + "\r\n").toByteArray())
            out.write(answer.body)
            out.flush()
            if (!answer.thenSilent) socket.close()
        } catch (_: IOException) {
            // The recorder left
        }
    }

    override fun close() {
        server.close()
        sockets.forEach { it.close() }
    }
}
