package com.armanmaurya.internetradio.core.media.recorder.hls

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.EncryptionKey
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSourceFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.SocketTimeoutException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HlsSegmentLoaderTest {

    private val audio = ByteArray(20_000) { (it * 3).toByte() }
    private val secret = ByteArray(16) { it.toByte() }
    private val iv = ByteArray(16) { 9 }
    private var answer: (DataSpec) -> ByteArray? = { audio }
    private val factory = FakeDataSourceFactory { answer(it) }
    private val loader = HlsSegmentLoader(factory)

    private fun segment(name: String, key: EncryptionKey? = null, header: Segment? = null) =
        Segment(DataSpec("http://radio.test/$name"), key, initializationSegment = header)

    private fun encrypted(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private suspend fun failure(segment: Segment): IOException {
        try {
            loader.load(segment)
        } catch (e: IOException) {
            return e
        }
        fail("It loaded")
        throw AssertionError()
    }

    @Test
    fun `it loads a piece`() = runTest {
        assertArrayEquals(audio, loader.load(segment("a.ts")))
        assertTrue(factory.areAllClosed)
    }

    @Test
    fun `a piece that fails is asked for again, a little later`() = runTest {
        var failures = 3
        answer = { if (failures-- > 0) throw IOException("Connection reset") else audio }
        assertArrayEquals(audio, loader.load(segment("a.ts")))
        assertEquals(3_500, currentTime)
        assertTrue(factory.areAllClosed)
    }

    @Test
    fun `after a few tries it says what is wrong`() = runTest {
        answer = { null }
        assertEquals(404, (failure(segment("a.ts")) as InvalidResponseCodeException).responseCode)
        assertEquals(4, factory.requests.size)
    }

    @Test
    fun `it only tries again after quick failures`() = runTest {
        answer = { throw SocketTimeoutException() }
        assertTrue(failure(segment("a.ts")) is SocketTimeoutException)
        assertEquals(1, factory.requests.size)

        // Each of these takes a while, and then the connection is lost
        val loader = HlsSegmentLoader(factory, maxRetryDurationMs = 500)
        answer = { Thread.sleep(300); throw IOException("Connection reset") }
        factory.requests.clear()
        try {
            loader.load(segment("a.ts"))
            fail("It loaded")
        } catch (_: IOException) {
            assertEquals(2, factory.requests.size)
        }
    }

    @Test
    fun `it stops trying when the recording is stopped`() = runTest {
        val recording = TestScope(testScheduler + Job())
        answer = { recording.cancel(); throw IOException("Closed") }
        val load = recording.async { loader.load(segment("a.ts")) }
        load.join()
        assertTrue(load.isCancelled)
        assertEquals(1, factory.requests.size)
    }

    @Test
    fun `an endless stream isn't a piece`() = runTest {
        val loader = HlsSegmentLoader(factory, maxSegmentSize = audio.size)
        assertArrayEquals(audio, loader.load(segment("a.ts")))
        answer = { audio + 1 }
        try {
            loader.load(segment("a.ts"))
            fail("It loaded")
        } catch (_: IOException) {
            // As it should be
        }
    }

    @Test
    fun `encrypted pieces come out as they were before`() = runTest {
        answer = { if (it.url.endsWith("key")) secret else encrypted(audio) }
        val key = EncryptionKey("http://radio.test/key", iv)
        val header = segment("init.mp4", key)
        assertArrayEquals(audio, loader.load(segment("a.m4s", key, header)))
        assertArrayEquals(audio, loader.loadInitializationData(segment("a.m4s", key, header)))
        assertArrayEquals(audio, loader.load(segment("b.m4s", key, header)))
        assertEquals("The key is only needed once", listOf("a.m4s", "init.mp4", "b.m4s"), factory.requests.filter { it != "key" })
        assertEquals(1, factory.requests.count { it == "key" })
        assertTrue(factory.areAllClosed)
    }

    @Test
    fun `an error page isn't kept as a key`() = runTest {
        var keyRequests = 0
        answer = { if (!it.url.endsWith("key")) encrypted(audio) else if (keyRequests++ == 0) "<html>".toByteArray() else secret }
        assertArrayEquals(audio, loader.load(segment("a.ts", EncryptionKey("http://radio.test/key", iv))))
        assertEquals(2, keyRequests)
    }

    @Test
    fun `what comes before the pieces is loaded once, as long as it's the same`() = runTest {
        answer = { it.url.toByteArray() + (it.position + 48).toInt().toByte() }
        val one = segment("init.mp4")
        val two = Segment(DataSpec("http://radio.test/init.mp4", position = 5), null)
        suspend fun load(header: Segment) = loader.loadInitializationData(segment("a.m4s", header = header))!!.decodeToString().last()
        assertEquals(listOf('0', '0', '5', '5'), listOf(load(one), load(one), load(two), load(two)))
        assertEquals(2, factory.requests.size)
        assertEquals(null, loader.loadInitializationData(segment("a.ts")))
    }
}
