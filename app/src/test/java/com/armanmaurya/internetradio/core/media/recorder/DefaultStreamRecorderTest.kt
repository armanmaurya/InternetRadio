package com.armanmaurya.internetradio.core.media.recorder

import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor as Media3AdtsExtractor
import com.armanmaurya.internetradio.core.media.STREAM_USER_AGENT
import com.armanmaurya.internetradio.core.media.recorder.RecordingException.ErrorCode
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsExtractor
import com.armanmaurya.internetradio.core.media.recorder.testutil.Answer
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeFileSystem
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeStation
import com.armanmaurya.internetradio.core.media.recorder.testutil.Samples
import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import com.armanmaurya.internetradio.domain.model.RecordingTimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.measureTime

@RunWith(RobolectricTestRunner::class)
class DefaultStreamRecorderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val fileSystem by lazy { FakeFileSystem(folder.root) }
    private fun recorder(readTimeoutMs: Long = 500) =
        DefaultStreamRecorder(OkHttpClient(), fileSystem, RuntimeEnvironment.getApplication(), readTimeoutMs, deletionCheckMs = 0)

    /** What the station gives to each connection. When there is no more, the recorder doesn't try for longer. */
    private val answers = ConcurrentLinkedQueue<Answer>()
    private var answer: (FakeStation.Request) -> Answer = { answers.poll() ?: Answer.error(404) }
    private val station = FakeStation { answer(it) }

    private val aac = sampleFile("direct/plain.aac")
    private val longAac = List(20) { aac.asList() }.flatten().toByteArray()
    private val page = Answer.text("<html>Sign in to the Wi-Fi</html>", "Content-Type" to "text/html")

    /** Writes down all that the app is told, but only the latest progress. */
    private val events = CopyOnWriteArrayList<String>()
    @Volatile private var durationMs = 0L
    @Volatile private var bytesWritten = 0L
    private var onProgress = {}
    private var onLost = {}

    private val listener = object : StreamRecorder.Listener {
        override fun onFileOpened(folderName: String, fileName: String) { events += "$folderName/${fileName.substringAfterLast(".")}" }
        override fun onTitleChanged(title: String, positionMs: Long) { events += "$title at $positionMs" }
        override fun onIsReconnectingChanged(isReconnecting: Boolean) {
            if (isReconnecting) onLost()
            events += if (isReconnecting) "lost" else "back"
        }
        override fun onProgress(durationMs: Long, bytesWritten: Long) {
            this@DefaultStreamRecorderTest.durationMs = durationMs
            this@DefaultStreamRecorderTest.bytesWritten = bytesWritten
            onProgress()
        }
    }

    @After
    fun tearDown() = station.close()

    private fun request(maxRetryDurationMs: () -> Long) =
        RecordingRequest("${station.address}/live", "Station", timeFormat = RecordingTimeFormat.SYSTEM, maxRetryDurationMs = maxRetryDurationMs)

    /** Records until there are no more [next] answers, and returns why it ended. */
    private fun record(vararg next: Answer, maxRetryDurationMs: () -> Long = { if (answers.isEmpty()) 0 else -1 }): ErrorCode? = runBlocking {
        answers += next
        try {
            withTimeout(20_000) { recorder().record(request(maxRetryDurationMs), listener) }
            null
        } catch (e: RecordingException) {
            e.errorCode
        }
    }

    private fun recorded(index: Int = 0): ByteArray = fileSystem.files[index].readBytes()
    private fun durationMs(aac: ByteArray): Long = Samples.read(aac, Media3AdtsExtractor()).frames.size * 1024 * 1000L / 44_100

    /** The station says after the first part of [audio] that it's [title]. */
    private fun titled(title: String, audio: ByteArray): Answer {
        val text = "StreamTitle='$title';".toByteArray()
        val body = audio.asList().chunked(1_000).flatMapIndexed { i, part ->
            part + when {
                part.size < 1_000 -> emptyList()
                i == 0 -> listOf(2.toByte()) + text.copyOf(32).asList()
                else -> listOf(0.toByte())
            }
        }
        return Answer(body.toByteArray(), "icy-metaint" to "1000")
    }

    @Test
    fun `it records what the station sends, as it is`() {
        assertEquals(ErrorCode.CONNECTION_FAILED, record(Answer(aac)))
        assertArrayEquals(aac, recorded())
        assertEquals(fileSystem.files, fileSystem.finished)
        assertEquals("Station/aac", events.first())
        assertEquals(aac.size.toLong(), bytesWritten)
        assertEquals(durationMs(aac), durationMs)
        val headers = station.requests.first().headers
        assertEquals(listOf("1", "close", STREAM_USER_AGENT), listOf("icy-metadata", "connection", "user-agent").map(headers::get))
    }

    @Test
    fun `when the connection is lost, it goes on in the same file`() {
        record(Answer(aac), Answer(aac), Answer.error(503), Answer(aac))
        assertArrayEquals(aac + aac + aac, recorded())
        assertEquals(1, fileSystem.files.size)
        assertEquals(listOf("Station/aac", "lost", "back", "lost", "back"), events)
    }

    @Test
    fun `it also waits for a station that isn't there at the start`() {
        record(Answer.error(404), Answer(aac))
        assertArrayEquals(aac, recorded())
        assertEquals(listOf("lost", "Station/aac", "back"), events)
    }

    @Test
    fun `it leaves nothing behind when there was no station at all`() {
        assertEquals(ErrorCode.CONNECTION_FAILED, record())
        assertEquals(ErrorCode.UNSUPPORTED_STREAM, record(page))
        assertEquals(0, fileSystem.files.size)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `it gives up when the time is over`() {
        assertEquals(ErrorCode.CONNECTION_FAILED, record(maxRetryDurationMs = { 1_500 }))
        assertEquals("Twice at once, after 1 second and after 2 more", 4, station.requests.size)
        assertEquals(listOf("lost"), events)
        assertEquals(0, fileSystem.files.size)
    }

    @Test
    fun `the time starts again whenever there is audio`() {
        // Each of these takes half a second, until it's clear that there is no more
        record(*Array(4) { Answer(longAac, thenSilent = true) }, maxRetryDurationMs = { 1_300 })
        assertEquals(4 * longAac.size, recorded().size)
    }

    @Test
    fun `it connects again when the station goes silent`() {
        record(Answer(aac, thenSilent = true), Answer(aac))
        assertArrayEquals(aac + aac, recorded())
    }

    @Test
    fun `it only waits before connecting again when there was little audio`() {
        fun timeFor(answer: Answer) = measureTime { record(answer, answer, answer, answer) }.inWholeSeconds
        assertEquals(0, timeFor(Answer(longAac)))
        assertEquals("At once, after 1 second and after 2 more", 3, timeFor(Answer(aac)))
    }

    @Test
    fun `a web page isn't added when the connection comes back`() {
        record(Answer(aac), page, Answer(aac))
        assertArrayEquals(aac + aac, recorded())
    }

    @Test
    fun `what isn't live ends by itself`() {
        assertNull(record(Answer.file(aac, "Accept-Ranges" to "bytes", "ETag" to "1"), Answer(aac)))
        assertArrayEquals(aac, recorded())
        assertEquals(1, station.requests.size)
    }

    @Test
    fun `each song is told once, with where it starts`() {
        record(titled("One", aac), titled("One", aac), titled("Two", aac))
        assertEquals(listOf("Station/aac", "One", "lost", "back", "lost", "back", "Two"), events.map { it.substringBefore(" at") })
        val (one, two) = events.filter { " at " in it }.map { it.substringAfter(" at ").toLong() }
        assertTrue("One starts at $one ms", one in 100..250)
        assertEquals(2.0 * durationMs(aac) + one, two.toDouble(), 2.0)
    }

    @Test
    fun `audio of another kind goes into a new file, with the same song`() {
        val mp3 = sampleFile("direct/plain.mp3")
        record(titled("One", aac), titled("One", mp3), titled("One", aac))
        val first = events[1]
        assertEquals(
            listOf("Station/aac", first, "lost", "Station/mp3", "back", "One at 0", "lost", "Station/aac", "back", "One at ${durationMs(aac)}"),
            events
        )
        assertArrayEquals(aac + aac, recorded(0))
        assertEquals(Samples.read(mp3, Mp3Extractor()).frames, Samples.read(recorded(1), Mp3Extractor()).frames)
        assertEquals(fileSystem.files.toSet(), fileSystem.finished.toSet())
        assertEquals("Progress is for all files together", fileSystem.files.sumOf { it.length() }, bytesWritten)
    }

    @Test
    fun `adverts with another sample rate don't spoil the program's file`() {
        // The same frames, but said to be 48 kHz instead of 44.1
        val advert = extract(AdtsExtractor(), aac).frames.flatMap { frame -> frame.toMutableList().also { it[2] = (it[2] - 4).toByte() } }.toByteArray()
        record(Answer(aac + advert + aac + advert + aac))
        assertArrayEquals(aac + aac + aac, recorded(0))
        assertArrayEquals(advert + advert, recorded(1))
        assertEquals(2, fileSystem.files.size)
    }

    @Test
    fun `it stops when the file is deleted from another app`() {
        onProgress = { fileSystem.isDeletedElsewhere = true }
        assertEquals(ErrorCode.FILE_DELETED, record(Answer(aac), Answer(aac)))
        assertEquals("It didn't take this for a lost connection", 1, station.requests.size)
    }

    @Test
    fun `it stops when the file can't be written`() {
        fileSystem.isWritable = false
        assertEquals(ErrorCode.WRITE_FAILED, record(Answer(longAac), Answer(longAac)))
        assertEquals(1, station.requests.size)
    }

    @Test
    fun `stopping doesn't wait for a station that has gone silent`() = runBlocking {
        answers += Answer(aac, thenSilent = true)
        val recording = launch(Dispatchers.Default) { recorder(readTimeoutMs = 60_000).record(request { -1 }, listener) }
        withTimeout(10_000) { while (bytesWritten < aac.size) delay(50) }
        delay(300) // Now it waits for more
        withTimeout(5_000) { recording.cancelAndJoin() }
        assertArrayEquals(aac, recorded())
        assertEquals(fileSystem.files, fileSystem.finished)
        assertEquals("It didn't take this for a lost connection", listOf("Station/aac"), events)
    }

    @Test
    fun `stations that send pieces go on where they were`() {
        answer = { if (it.path == "/live") answers.poll() ?: Answer.error(404) else Answer.file(sampleFile("hls${it.path}")) }
        fun list(count: Int) = Answer.text(
            "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:0\n" + List(count) { "#EXTINF:1,\nts_$it.ts\n" }.joinToString("")
        )
        record(list(1), Answer.error(503), Answer.error(503), list(2))
        assertArrayEquals(sampleFile("hls/ts_copy.aac"), recorded())
        assertEquals(listOf("/ts_0.ts", "/ts_1.ts"), station.requests.map { it.path }.filter { it != "/live" })
        assertEquals(listOf("Station/aac", "lost", "back"), events)
    }

    @Test
    fun `a piece that hangs is told as a lost connection, and then left out`() {
        answer = {
            when (it.path) {
                "/live" -> Answer.text("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\nts_0.ts\n#EXTINF:1,\nhangs.ts\n#EXTINF:1,\nts_1.ts\n#EXT-X-ENDLIST")
                "/hangs.ts" -> Answer(thenSilent = true)
                else -> Answer.file(sampleFile("hls${it.path}"))
            }
        }
        var requestsWhenLost = emptyList<String>()
        onLost = { requestsWhenLost = station.requests.map { it.path } }
        assertNull(record(maxRetryDurationMs = { -1 }))
        assertEquals("After one timeout, not four", listOf("/live", "/ts_0.ts", "/hangs.ts"), requestsWhenLost)
        assertEquals(listOf("/live", "/hangs.ts", "/ts_1.ts"), station.requests.map { it.path }.drop(3))
        assertEquals(listOf("Station/aac", "lost", "back"), events)
    }
}
