package com.armanmaurya.internetradio.core.media.recorder.datasource

import com.armanmaurya.internetradio.core.media.recorder.testutil.Answer
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeStation
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Cache
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.MalformedURLException
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory

class OkHttpDataSourceTest {

    private val audio = ByteArray(100_000) { it.toByte() }
    private lateinit var station: FakeStation
    private val factory = OkHttpDataSource.Factory(OkHttpClient(), "Recorder/1.0", readTimeoutMs = 300)

    @After
    fun tearDown() {
        if (::station.isInitialized) station.close()
    }

    private fun open(path: String = "/", position: Long = 0, length: Long? = null, answer: (FakeStation.Request) -> Answer): DataSource {
        station = FakeStation(answer)
        return factory.createDataSource().also { it.open(DataSpec(station.address + path, position, length)) }
    }

    @Test
    fun `it reads what the station sends`() {
        val source = open { Answer(audio, "icy-metaint" to "16000") }
        assertArrayEquals(audio, source.readToEnd())
        assertEquals("16000", source.responseHeader("Icy-MetaInt"))
        assertNull(source.responseHeader("icy-name"))
    }

    @Test
    fun `it says who it is and what it wants`() {
        station = FakeStation { Answer(audio) }
        factory.createDataSource().open(DataSpec(station.address, headers = mapOf("Icy-MetaData" to "1")))
        assertEquals("Recorder/1.0", station.requests.single().headers["user-agent"])
        assertEquals("1", station.requests.single().headers["icy-metadata"])
    }

    /** A station that offers HTTP/2 can still refuse it, as La Coope 102.7 does. */
    @Test
    fun `it speaks HTTP 1_1, even when the app prefers HTTP 2`() {
        station = FakeStation { Answer(audio) }
        val app = OkHttpClient.Builder().protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE)).build()
        val source = OkHttpDataSource.Factory(app, "Recorder/1.0", readTimeoutMs = 300).createDataSource()
        source.open(DataSpec(station.address))
        assertArrayEquals(audio, source.readToEnd())
    }

    @Test
    fun `it follows the station to another address`() {
        val source = open("/old") { request ->
            if (request.path == "/old") Answer(ByteArray(0), "Location" to "/new", status = "HTTP/1.1 302 Found", hasLength = true) else Answer(audio)
        }
        assertEquals("${station.address}/new", source.url)
        assertArrayEquals(audio, source.readToEnd())
    }

    @Test
    fun `it understands old Shoutcast servers`() {
        assertArrayEquals(audio, open { Answer(audio, status = "ICY 200 OK") }.readToEnd())
    }

    @Test
    fun `errors are reported`() {
        val error = assertThrows(DataSource.InvalidResponseCodeException::class.java) { open { Answer.error(404) } }
        assertEquals(404, error.responseCode)
        assertThrows(MalformedURLException::class.java) { factory.createDataSource().open(DataSpec("rtsp://station")) }
    }

    @Test
    fun `it reads part of a file, also from servers that send all of it`() {
        val part = audio.copyOfRange(1_000, 3_000)
        val some = open(position = 1_000, length = 2_000) { Answer(part, status = "HTTP/1.1 206 Partial Content", hasLength = true) }
        assertEquals("bytes=1000-2999", station.requests.single().headers["range"])
        assertArrayEquals(part, some.readToEnd())
        tearDown()
        assertArrayEquals(part, open(position = 1_000, length = 2_000) { Answer(audio) }.readToEnd())
        tearDown()
        assertArrayEquals(audio.copyOf(500), open(length = 500) { Answer(audio) }.readToEnd())
        assertEquals("bytes=0-499", station.requests.single().headers["range"])
        tearDown()
        assertArrayEquals(audio.copyOfRange(99_000, 100_000), open(position = 99_000) { Answer(audio) }.readToEnd())
        assertEquals("bytes=99000-", station.requests.single().headers["range"])
        tearDown()
        open { Answer(audio) }
        assertNull("Some stations don't like that", station.requests.single().headers["range"])
    }

    @Test
    fun `it always asks the station, whatever the app keeps in its cache`() = MockWebServer().use { server ->
        server.start()
        repeat(2) { server.enqueue(MockResponse.Builder().addHeader("Cache-Control", "max-age=3600").body("$it").build()) }
        val cache = Cache(createTempDirectory().toFile(), 1_000_000)
        val factory = OkHttpDataSource.Factory(OkHttpClient.Builder().cache(cache).build(), "Recorder/1.0")
        val answers = List(2) {
            factory.createDataSource().use { source ->
                source.open(DataSpec(server.url("/list").toString()))
                source.readToEnd().decodeToString()
            }
        }
        cache.delete()
        assertEquals(listOf("0", "1"), answers)
    }

    @Test
    fun `it keeps nothing of what is closed, as a recording can take days`() {
        val calls = mutableListOf<WeakReference<Call>>()
        val listener = object : EventListener() {
            override fun callStart(call: Call) { calls += WeakReference(call) }
        }
        val factory = OkHttpDataSource.Factory(OkHttpClient.Builder().eventListener(listener).build(), "Recorder/1.0")
        station = FakeStation { Answer(audio) }
        repeat(3) {
            factory.createDataSource().use { source ->
                source.open(DataSpec(station.address))
                source.readToEnd()
            }
        }
        for (attempt in 1..50) {
            System.gc()
            if (calls.all { it.get() == null }) break
            Thread.sleep(20)
        }
        assertEquals(listOf(null, null, null), calls.map { it.get() })
    }

    @Test
    fun `one connection is enough for many files`() = MockWebServer().use { server ->
        server.start()
        val responses = listOf(MockResponse.Builder().body(Buffer().write(audio)), MockResponse.Builder().chunkedBody(Buffer().write(audio), 1_000))
        repeat(4) { server.enqueue(responses[it % 2].build()) }
        val connections = List(4) {
            factory.createDataSource().use { source ->
                source.open(DataSpec(server.url("/$it").toString()))
                assertArrayEquals(audio, source.readToEnd())
            }
            server.takeRequest().connectionIndex
        }
        assertEquals(listOf(0, 0, 0, 0), connections)
    }

    @Test
    fun `it can look ahead`() {
        val source = open { Answer(audio.copyOf(100)) }
        assertArrayEquals(audio.copyOf(10), source.peek(10))
        assertArrayEquals(audio.copyOf(100), source.peek(1_000))
        assertArrayEquals(audio.copyOf(100), source.readToEnd())
        assertEquals(0, source.peek(10).size)
    }

    @Test
    fun `a file that is cut off is an error, not the end`() {
        assertThrows(IOException::class.java) { open { Answer(audio.copyOf(500), "Content-Length" to "1000") }.readToEnd() }
    }

    @Test
    fun `it doesn't wait forever for a silent station`() {
        assertThrows(IOException::class.java) { open { Answer(audio, thenSilent = true) }.readToEnd() }
    }

    @Test
    fun `it doesn't keep reading what never ends`() {
        val source = open { Answer(audio) }
        assertThrows(IOException::class.java) { source.readToEnd(maxSize = 50_000) }
    }

    @Test
    fun `releasing ends what is being read, and lets nothing start`() {
        val patient = OkHttpDataSource.Factory(OkHttpClient(), "Recorder/1.0", readTimeoutMs = 60_000)
        station = FakeStation { Answer(audio, thenSilent = true) }
        val source = patient.createDataSource().also { it.open(DataSpec(station.address)) }
        var error: Exception? = null
        val reader = thread { error = try { source.readToEnd(); null } catch (e: IOException) { e } }
        Thread.sleep(200)
        patient.release()
        reader.join(2_000)
        assertTrue("$error", error is IOException)
        assertThrows(IOException::class.java) { patient.createDataSource().open(DataSpec(station.address)) }
        assertEquals(1, station.requests.size)
    }

    @Test
    fun `a closed source leaves the station at once`() {
        val source = open { Answer(audio, thenSilent = true) }
        source.close()
        source.close()
        assertThrows(Exception::class.java) { source.read(ByteArray(1), 0, 1) }
    }
}
