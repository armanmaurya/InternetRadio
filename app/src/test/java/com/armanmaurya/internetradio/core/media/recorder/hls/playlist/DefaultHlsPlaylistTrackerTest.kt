package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import androidx.media3.common.ParserException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSourceFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.SocketTimeoutException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DefaultHlsPlaylistTrackerTest {

    /** What the station sends for the name of a file. */
    private var answer: (String) -> String? = { null }
    private val factory = FakeDataSourceFactory { answer(it.url.substringAfterLast("/"))?.toByteArray() }

    /** The names of the pieces that were given, with when that was and which number they had. */
    private val names = mutableListOf<String>()
    private val times = mutableListOf<Long>()
    private val numbers = mutableListOf<Long>()
    private val discontinuities = mutableListOf<String>()

    private fun list(numbers: IntRange, seconds: Double = 6.0, first: Int? = numbers.first, ended: Boolean = false, name: (Int) -> String = { "$it" }) =
        "#EXTM3U\n#EXT-X-TARGETDURATION:6\n" + (if (first != null) "#EXT-X-MEDIA-SEQUENCE:$first\n" else "") +
            numbers.joinToString("") { "#EXTINF:$seconds,\n${name(it)}\n" } + if (ended) "#EXT-X-ENDLIST" else ""

    private fun TestScope.newTracker() = DefaultHlsPlaylistTracker(factory, testScheduler.timeSource)

    /** Connects to the station and follows it for some time, or until it ends. */
    private suspend fun TestScope.follow(tracker: HlsPlaylistTracker, after: Long? = null, seconds: Int = 60) {
        withTimeoutOrNull(seconds * 1_000L) {
            val source = factory.createDataSource().also { it.open(DataSpec("http://radio.test/live")) }
            tracker.segments(source, after).collect {
                names += it.dataSpec.url.substringAfterLast("/")
                numbers += it.mediaSequence
                times += currentTime
                if (it.isDiscontinuity) discontinuities += names.last()
            }
        }
        assertTrue("It leaves no connection open", factory.areAllClosed)
    }

    private suspend fun TestScope.followUntilLost(tracker: HlsPlaylistTracker, after: Long? = null): IOException {
        try {
            follow(tracker, after, seconds = 600)
        } catch (e: IOException) {
            return e
        }
        fail("It should have ended with an exception")
        throw AssertionError()
    }

    private fun range(range: IntRange) = range.map { "$it" }

    @Test
    fun `a live station starts three pieces back, and then gives each new one as soon as it can`() = runTest {
        // There is a new one every 6 seconds
        answer = { (currentTime / 6_000).toInt().let { new -> list(100 + new..109 + new) } }
        follow(newTracker(), seconds = 61)
        assertEquals(range(107..119), names)
        assertEquals(listOf(0L, 0L, 0L) + (1..10).map { it * 6_000L }, times)
        assertEquals((107L..119L).toList(), numbers)
        assertEquals("It doesn't ask more often than it has to", 11, factory.requests.size)
    }

    @Test
    fun `it asks more often when there was nothing new`() = runTest {
        // New ones come just after it asked
        answer = { ((currentTime + 5_500) / 6_000).toInt().let { new -> list(new..9 + new) } }
        follow(newTracker(), seconds = 30)
        assertEquals(listOf(0L, 0L, 0L, 6_000L, 12_000L, 18_000L, 24_000L), times)
        times.clear()
        val start = currentTime
        answer = { ((currentTime - start - 500).coerceAtLeast(0) / 6_000).toInt().let { new -> list(new..9 + new) } }
        follow(newTracker(), seconds = 30)
        assertEquals(listOf(0L, 0L, 0L, 9_000L, 15_000L, 21_000L, 27_000L), times.map { it - start })
    }

    @Test
    fun `it doesn't miss anything when a list is short`() = runTest {
        // One is only there for its own length, and the station is a little fast
        answer = { (currentTime / 5_900).toInt().let { new -> list(new..new) } }
        follow(newTracker(), seconds = 600)
        assertEquals(range(0..101), names)
    }

    @Test
    fun `loading takes time too`() = runTest {
        // The next one is due a whole piece after the last request, not after its answer
        answer = { (currentTime / 6_000).toInt().let { new -> list(new..new + 2) } }
        val tracker = newTracker()
        val source = factory.createDataSource().also { it.open(DataSpec("http://radio.test/live")) }
        withTimeoutOrNull(31_000) {
            tracker.segments(source, null).collect {
                times += currentTime
                delay(500)
            }
        }
        assertEquals(listOf(0L, 500L, 1_000L, 6_000L, 12_000L, 18_000L, 24_000L, 30_000L), times)
    }

    @Test
    fun `a finished list is given from its first piece to its last`() = runTest {
        answer = { list(0..19, ended = true) }
        follow(newTracker())
        assertEquals(range(0..19), names)
        assertEquals(1, factory.requests.size)
    }

    @Test
    fun `a finished list goes on where it was after the connection was lost`() = runTest {
        answer = { list(0..19, ended = true) }
        val tracker = newTracker()
        follow(tracker)
        names.clear()
        follow(tracker, after = 11)
        assertEquals(range(12..19), names)
    }

    @Test
    fun `it takes the best quality, and only its sound if that comes separately`() = runTest {
        answer = { name ->
            when (name) {
                "live" -> """
                    #EXTM3U
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="b",NAME="Wrong",DEFAULT=YES,URI="wrong"
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Other",URI="other"
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Main",DEFAULT=YES,URI="main"
                    #EXT-X-STREAM-INF:BANDWIDTH=100
                    low
                    #EXT-X-STREAM-INF:BANDWIDTH=200,AUDIO="a"
                    high
                """.trimIndent()
                else -> list(0..1, ended = true) { "$name$it" }
            }
        }
        follow(newTracker())
        assertEquals(listOf("main0", "main1"), names)
    }

    @Test
    fun `a quality that can't be saved is only the last choice`() = runTest {
        answer = { name ->
            when (name) {
                "live" -> """
                    #EXTM3U
                    #EXT-X-STREAM-INF:BANDWIDTH=100,CODECS="mp4a.40.5"
                    low
                    #EXT-X-STREAM-INF:BANDWIDTH=600,CODECS="ec-3"
                    dolby
                    #EXT-X-STREAM-INF:BANDWIDTH=200,CODECS="avc1.42e00a,mp4a.40.2"
                    withVideo
                    #EXT-X-STREAM-INF:BANDWIDTH=400,CODECS="avc1.42e00a"
                    onlyVideo
                    #EXT-X-STREAM-INF:BANDWIDTH=300,CODECS="mp4a.40.42"
                    xHeAac
                    #EXT-X-STREAM-INF:BANDWIDTH=150
                    unknown
                """.trimIndent()
                else -> null
            }
        }
        followUntilLost(newTracker())
        assertEquals(listOf("live", "withVideo", "unknown", "low", "dolby", "onlyVideo", "xHeAac"), factory.requests)
    }

    @Test
    fun `pieces are looked for where the list really was`() = runTest {
        factory.redirect = { it.replace("radio.test/", "radio.test/there/") }
        answer = { if (it == "live") "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlist" else list(0..0, ended = true) }
        val source = factory.createDataSource().also { it.open(DataSpec("http://radio.test/live")) }
        assertEquals("http://radio.test/there/there/0", newTracker().segments(source, null).single().dataSpec.url)
    }

    @Test
    fun `the list of a quality is always asked for where the station says it is`() = runTest {
        factory.redirect = { it.replace("/high", "/server7/list") }
        answer = { name ->
            when (name) {
                "live" -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nhigh"
                "high" -> (currentTime / 6_000).toInt().let { list(it..it + 9) }
                else -> null // By then another server is responsible
            }
        }
        follow(newTracker(), seconds = 31)
        assertEquals(range(7..14), names)
    }

    @Test
    fun `it takes the next best quality when the best is gone`() = runTest {
        answer = { name ->
            when (name) {
                "live" -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow\n#EXT-X-STREAM-INF:BANDWIDTH=3\nhigh\n#EXT-X-STREAM-INF:BANDWIDTH=2\nmiddle"
                "high" -> null
                "middle" -> "<html></html>"
                else -> list(0..1, ended = true)
            }
        }
        follow(newTracker())
        assertEquals(range(0..1), names)
        assertEquals(listOf("live", "high", "middle", "low"), factory.requests)
    }

    @Test
    fun `a quality can lead to the qualities of another station`() = runTest {
        factory.redirect = { it.replace("radio.test/closed", "other.test/live") }
        answer = { name ->
            when (name) {
                "live" -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nclosed"
                "closed" -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow\n#EXT-X-STREAM-INF:BANDWIDTH=2\nhigh"
                else -> list(0..0, ended = true) { "$name$it" }
            }
        }
        val source = factory.createDataSource().also { it.open(DataSpec("http://radio.test/live")) }
        assertEquals("http://other.test/high0", newTracker().segments(source, null).single().dataSpec.url)
        assertTrue(factory.areAllClosed)
    }

    @Test
    fun `it doesn't go round in circles`() = runTest {
        answer = { "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlive" }
        assertTrue(followUntilLost(newTracker()) is ParserException)
        assertTrue("${factory.requests.size}", factory.requests.size < 10)
        assertEquals("It gives up at once", 0, currentTime)
    }

    @Test
    fun `it doesn't try all qualities when the network is gone`() = runTest {
        answer = { if (it == "live") "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow\n#EXT-X-STREAM-INF:BANDWIDTH=3\nhigh" else throw SocketTimeoutException() }
        assertTrue(followUntilLost(newTracker()) is SocketTimeoutException)
        assertEquals(listOf("live", "high"), factory.requests)
    }

    @Test
    fun `one failure is nothing, but two in a row are`() = runTest {
        var requests = 0
        answer = { if (++requests == 3) null else if (currentTime >= 60_000) null else (currentTime / 6_000).toInt().let { list(it..it + 9) } }
        val error = followUntilLost(newTracker())
        assertEquals(404, (error as InvalidResponseCodeException).responseCode)
        assertEquals("Nothing is missing", range(7..18), names)
        assertEquals("After 63 seconds it failed for the first time in a row", 66_000, currentTime)
    }

    @Test
    fun `one timeout is enough, as it takes so long`() = runTest {
        answer = { if (factory.requests.size > 1) throw SocketTimeoutException() else list(0..9) }
        assertTrue(followUntilLost(newTracker()) is SocketTimeoutException)
        assertEquals(2, factory.requests.size)
    }

    @Test
    fun `a list that stands still is as good as lost`() = runTest {
        answer = { list(0..9) }
        followUntilLost(newTracker())
        assertEquals(range(7..9), names)
        assertTrue("$currentTime", currentTime in 21_000..27_000)
    }

    @Test
    fun `it doesn't ask all the time, however short the pieces are`() = runTest {
        answer = { list(0..9, seconds = 0.01) }
        followUntilLost(newTracker())
        assertTrue("${factory.requests.size} requests in $currentTime ms", factory.requests.size <= 1 + currentTime / 500)
    }

    @Test
    fun `an empty list can still get pieces`() = runTest {
        answer = { if (currentTime < 10_000) list(IntRange.EMPTY, first = 0) else list(0..(currentTime / 6_000).toInt()) }
        follow(newTracker(), seconds = 20)
        assertEquals(range(0..3), names)
    }

    @Test
    fun `a live station that ends its list may come back`() = runTest {
        answer = { if (currentTime < 6_000) list(0..9) else list(1..10, ended = true) }
        val tracker = newTracker()
        followUntilLost(tracker)
        assertEquals(range(7..10), names)
        followUntilLost(tracker, after = 10)
        assertEquals("It doesn't start again", range(7..10), names)
        answer = { list(0..1, name = { "new$it" }) }
        delay(12_000)
        follow(tracker, after = 10, seconds = 1)
        assertEquals(range(7..10) + "new0" + "new1", names)
    }

    @Test
    fun `some stations start counting again when they end their list`() = runTest {
        answer = { if (currentTime < 6_000) list(100..109) else list(100..109, first = 0, ended = true) }
        followUntilLost(newTracker())
        assertEquals(range(107..109), names)
    }

    @Test
    fun `it goes on when a station starts counting again`() = runTest {
        answer = { if (currentTime < 12_000) list(100..109) else ((currentTime - 12_000) / 6_000).toInt().let { new -> list(new..new + 1, name = { "new$it" }) } }
        follow(newTracker(), seconds = 25)
        assertEquals(range(107..109) + (0..3).map { "new$it" }, names)
        assertEquals((107L..113L).toList(), numbers)
        assertEquals("One can see that they may not fit to the others", listOf("new0"), discontinuities)
    }

    @Test
    fun `an older copy of the list has nothing new`() = runTest {
        // As when one of several servers is behind
        var requests = 0
        answer = { (currentTime / 6_000).toInt().let { new -> if (++requests % 2 == 0) list(new..new + 9) else list(maxOf(new - 3, 0)..new + 6) } }
        follow(newTracker(), seconds = 100)
        assertEquals(range(names.first().toInt()..names.last().toInt()), names)
    }

    @Test
    fun `after losing the connection it goes on with the next piece that is needed`() = runTest {
        answer = { (currentTime / 6_000).toInt().let { new -> list(new..new + 9) } }
        val tracker = newTracker()
        follow(tracker, seconds = 13)
        assertEquals(range(7..11), names)
        names.clear()
        delay(12_000)
        follow(tracker, after = 9, seconds = 1)
        assertEquals("Those that it gave but weren't needed yet are there too", range(10..13), names)
    }

    @Test
    fun `after a long time all that is listed is new`() = runTest {
        answer = { (currentTime / 6_000).toInt().let { new -> list(new..new + 9) } }
        val tracker = newTracker()
        follow(tracker, seconds = 1)
        names.clear()
        delay(600_000)
        follow(tracker, after = 9, seconds = 1)
        assertEquals(range(100..109), names)
    }

    @Test
    fun `other numbers after connecting again don't give the same audio twice`() = runTest {
        for (difference in listOf(-5_000, 5_000)) {
            names.clear()
            numbers.clear()
            val start = currentTime
            var shift = 0
            answer = { ((currentTime - start) / 6_000).toInt().let { new -> list(9_000 + new..9_009 + new, first = 9_000 + new + shift) } }
            val tracker = newTracker()
            follow(tracker, seconds = 1)
            delay(12_000)
            shift = difference
            follow(tracker, after = 9_009, seconds = 13)
            assertEquals(range(9_007..9_013), names)
            assertEquals(numbers.sorted(), numbers)
        }
    }
}
