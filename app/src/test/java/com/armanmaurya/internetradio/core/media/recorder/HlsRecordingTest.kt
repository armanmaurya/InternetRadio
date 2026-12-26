package com.armanmaurya.internetradio.core.media.recorder

import com.armanmaurya.internetradio.core.media.recorder.backend.HlsStreamRecorder
import android.net.Uri
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.flac.FlacExtractor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** HLS stations send audio in short pieces, which have to become one file that plays anywhere. */
@RunWith(RobolectricTestRunner::class)
class HlsRecordingTest {

    private class Sink : RecordingSink(title = "Station") {
        val saved = ByteArrayOutputStream()
        var extension = ""
        var length = 0L
        override suspend fun open(ext: String): OutputStream { extension = ext; return saved }
        override fun overwrite(position: Long, bytes: ByteArray) {
            assertEquals(21, position)
            length = bytes.fold(0L) { sum, byte -> (sum shl 8) or (byte.toLong() and 0xFF) } and 0xFFFFFFFFF
        }
    }

    /**
     * Records from [answer], which gives the body for a path or null for an error, until [pieces] are saved.
     * [movedTo] gives the address a request ends up at, for those that are redirected.
     */
    private fun record(pieces: Int, movedTo: (String) -> String? = { null }, answer: (String) -> Any?): Sink = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val asked = chain.request()
            val request = movedTo(asked.url.toString())?.let { asked.newBuilder().url(it).build() } ?: asked
            val body = when (val it = answer(chain.request().url.encodedPath)) {
                is String -> it.toByteArray()
                else -> it as ByteArray?
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 404 else 200).message("")
                .body((body ?: "error page".toByteArray()).toResponseBody()).build()
        }.build()
        val sink = Sink()
        val done = CompletableDeferred<Unit>()
        var written = 0
        withTimeout(20_000) {
            val job = launch(Dispatchers.IO) {
                HlsStreamRecorder(client).record(
                    config = RecordingConfig("http://radio.test/live/index.m3u8", "Station", minRetryDelayMs = 10),
                    sink = sink,
                    onBytesWritten = { if (++written == pieces) done.complete(Unit) }
                )
            }
            done.await()
            job.cancelAndJoin()
        }
        sink
    }

    private fun playlist(sequence: Int, init: String?) = """
        #EXTM3U
        #EXT-X-TARGETDURATION:1
        #EXT-X-MEDIA-SEQUENCE:$sequence
        ${init?.let { "#EXT-X-MAP:URI=\"$it\",BYTERANGE=\"641@0\"" }.orEmpty()}
        #EXTINF:1.0,
        piece$sequence
    """.trimIndent()

    private fun file(name: String) = javaClass.getResourceAsStream("/hls/$name")!!.readBytes()

    /** Serves two real one-second pieces, MP4 ones each naming their header by a different address. */
    private fun recordPieces(first: String, second: String, init: String? = null): Sink {
        val round = AtomicInteger()
        return record(pieces = 2) { path ->
            when {
                path.endsWith("m3u8") -> round.getAndIncrement().let { playlist(it, init?.let { _ -> "/init/$it.mp4" }) }
                path.startsWith("/init/") -> file(init!!)
                path.endsWith("piece0") -> file(first)
                path.endsWith("piece1") -> file(second)
                else -> null
            }
        }
    }

    // The copies were made by: ffmpeg -i <the pieces> -c copy <the copy>

    @Test
    fun `AAC in MP4 pieces is saved the same as ffmpeg's copy`() {
        val sink = recordPieces("aac_0.m4s", "aac_1.m4s", init = "aac_init.mp4")
        assertEquals("aac", sink.extension)
        assertArrayEquals(frames(file("mp4_copy.aac")), frames(sink.saved.toByteArray()))
    }

    @Test
    fun `AAC in TS pieces is saved the same as ffmpeg's copy`() {
        val sink = recordPieces("ts_0.ts", "ts_1.ts")
        assertEquals("aac", sink.extension)
        assertArrayEquals(frames(file("ts_copy.aac")), frames(sink.saved.toByteArray()))
    }

    @Test
    fun `plain AAC pieces lose only the tags in front`() {
        val tag = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, 3, 1, 2, 3)
        val audio = file("ts_copy.aac")
        val sink = record(pieces = 1) { if (it.endsWith("m3u8")) playlist(0, null) else tag + audio }
        assertEquals("aac", sink.extension)
        assertArrayEquals(audio, sink.saved.toByteArray())
    }

    @Test
    fun `it goes on when the station starts counting again`() {
        val round = AtomicInteger()
        val sink = record(pieces = 2) { path ->
            if (path.endsWith("m3u8")) playlist(if (round.getAndIncrement() == 0) 5000 else 3, null)
            else path.substringAfterLast("/") + "|"
        }
        assertEquals("piece5000|piece3|", sink.saved.toString())
    }

    /** Each frame's audio, without its header, which may differ in unimportant bits. */
    private fun frames(adts: ByteArray): Array<List<Byte>> {
        val frames = mutableListOf<List<Byte>>()
        var position = 0
        while (position < adts.size) {
            fun at(i: Int) = adts[position + i].toInt() and 0xFF
            val size = ((at(3) and 3) shl 11) or (at(4) shl 3) or (at(5) shr 5)
            assertEquals(0xFF, at(0))
            assertEquals(8, (at(2) shr 2) and 0xF) // 16 kHz
            frames += adts.slice(position + 7 until position + size)
            position += size
        }
        assertTrue(frames.size > 20)
        return frames.toTypedArray()
    }

    @Test
    fun `FLAC starts at 0 and knows its length`() {
        // Its second and third pieces, so the station's own count is already past 0
        val sink = recordPieces("flac_1.m4s", "flac_2.m4s", init = "flac_init.mp4")
        assertEquals("flac", sink.extension)
        val saved = sink.saved.toByteArray()
        assertEquals("fLaC", String(saved, 0, 4))

        val times = mutableListOf<Long>()
        val extractor = FlacExtractor()
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int) = object : TrackOutput by DiscardingTrackOutput() {
                override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                    times += timeUs
                }
            }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        val input = DefaultExtractorInput(ByteArrayDataSource(saved).apply { open(DataSpec(Uri.EMPTY)) }, 0, saved.size.toLong())
        while (extractor.read(input, PositionHolder()) != Extractor.RESULT_END_OF_INPUT) Unit
        assertEquals(0L, times.first())
        assertEquals(times.sorted(), times)
        assertTrue("last at ${times.last()}", times.last() in 1_000_000L..2_100_000L)
        assertTrue("${sink.length} samples", sink.length in 24_000L..36_000L) // About 2 s at 16 kHz
    }

    @Test
    fun `a piece that fails is asked for again, so there is no gap`() {
        val round = AtomicInteger()
        val asked = AtomicInteger()
        val sink = record(pieces = 3) { path ->
            when {
                path.endsWith("m3u8") -> playlist(round.getAndIncrement(), null)
                path.endsWith("piece1") && asked.getAndIncrement() < 2 -> null
                else -> path.substringAfterLast("/") + "|"
            }
        }
        assertEquals("piece0|piece1|piece2|", sink.saved.toString())
    }

    @Test
    fun `other audio keeps its MP4 pieces, with the header once in front`() {
        val round = AtomicInteger()
        val sink = record(pieces = 2) { path ->
            when {
                path.endsWith("m3u8") -> round.getAndIncrement().let { playlist(it, "/init/$it.mp4") }
                path.startsWith("/init/") -> "HEADER|"
                else -> path.substringAfterLast("/") + "|"
            }
        }
        assertEquals("m4a", sink.extension)
        assertEquals("HEADER|piece0|piece1|", sink.saved.toString())
    }

    @Test
    fun `other stations are saved as before`() {
        val sink = record(pieces = 1) { if (it.endsWith("m3u8")) playlist(0, null) else "piece" }
        assertEquals("ts", sink.extension)
        assertEquals("piece", sink.saved.toString())
    }

    @Test
    fun `pieces are looked for where the playlist was found`() {
        val sink = record(
            pieces = 1,
            movedTo = { if (it.endsWith("index.m3u8")) "http://cdn.test/swr3/index.m3u8" else null },
            answer = { path ->
                when (path) {
                    "/live/index.m3u8" -> playlist(0, null)
                    "/swr3/piece0" -> "piece"
                    else -> null
                }
            }
        )
        assertEquals("piece", sink.saved.toString())
    }

    @Test
    fun `it starts over from the station's address when its playlist expires`() {
        val visits = AtomicInteger()
        val sink = record(pieces = 2) { path ->
            when {
                path.endsWith("index.m3u8") -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvisit${visits.getAndIncrement()}.m3u8"
                path.endsWith("visit0.m3u8") -> if (visits.getAndIncrement() < 2) playlist(0, null) else null
                path.endsWith(".m3u8") -> playlist(1, null)
                else -> path.substringAfterLast("/") + "|"
            }
        }
        assertEquals("piece0|piece1|", sink.saved.toString())
    }

    @Test
    fun `encrypted pieces are decrypted with the key the station gives`() {
        val key = ByteArray(16) { it.toByte() }
        val round = AtomicInteger()
        fun encrypted(name: String, sequence: Int) = Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            // Without an IV in the playlist, it's the piece's number
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(15) + sequence.toByte()))
            doFinal(file(name))
        }
        val sink = record(pieces = 2) { path ->
            when {
                path.endsWith("m3u8") -> playlist(round.getAndIncrement(), null)
                    .replace("#EXTINF", "#EXT-X-KEY:METHOD=AES-128,URI=\"/key\"\n#EXTINF")
                path == "/key" -> key
                path.endsWith("piece0") -> encrypted("ts_0.ts", 0)
                else -> encrypted("ts_1.ts", 1)
            }
        }
        assertEquals("aac", sink.extension)
        assertArrayEquals(frames(file("ts_copy.aac")), frames(sink.saved.toByteArray()))
    }

    @Test
    fun `a list that isn't HLS isn't recorded as if it were audio`() {
        assertThrows(RecorderException.StreamConnectionException::class.java) {
            record(pieces = 1) { "#EXTM3U\n#EXTINF:-1,Radio\nhttp://radio.test/another.m3u8" }
        }
    }
}
