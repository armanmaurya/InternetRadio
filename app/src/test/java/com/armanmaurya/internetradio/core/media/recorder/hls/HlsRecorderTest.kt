package com.armanmaurya.internetradio.core.media.recorder.hls

import androidx.media3.common.C
import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.extractor.ts.AdtsExtractor
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsPlaylistTracker
import com.armanmaurya.internetradio.core.media.recorder.testutil.Extraction
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSource
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSourceFactory
import com.armanmaurya.internetradio.core.media.recorder.testutil.extract
import com.armanmaurya.internetradio.core.media.recorder.testutil.id3Tag
import com.armanmaurya.internetradio.core.media.recorder.testutil.sampleFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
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
class HlsRecorderTest {

    private val frames = extract(AdtsExtractor(), sampleFile("hls/ts_copy.aac")).frames.let { song -> List(20) { song }.flatten() }

    /** Each piece also has the start of the frame that the next one goes on with. */
    private val pieces = frames.chunked(FRAMES).map { it.flatten() }.let { whole ->
        whole.mapIndexed { i, piece -> (if (i == 0) piece else piece.drop(20)) + whole.getOrNull(i + 1).orEmpty().take(20) }
    }.map { it.toByteArray() }

    private val found = Extraction()
    private var answer: (Int) -> ByteArray? = { pieces[it] }
    private val factory = FakeDataSourceFactory { answer(it.url.substringAfterLast("/").toInt()) }
    private val tracker = FakeTracker()
    private val recorder = HlsRecorder(tracker, HlsSegmentLoader(factory), HlsSegmentExtractor(AudioExtractorsFactory()))

    /** Lists [segments], or what [flow] does with them. */
    private class FakeTracker : HlsPlaylistTracker {
        var segments = emptyList<Segment>()
        var flow: (List<Segment>) -> Flow<Segment> = { it.asFlow() }
        val starts = mutableListOf<Long?>()

        override fun segments(source: DataSource, after: Long?): Flow<Segment> {
            starts += after
            return flow(segments.filter { after == null || it.mediaSequence > after })
        }
    }

    private fun segment(number: Int, title: String? = null, isDiscontinuity: Boolean = false, hasGapTag: Boolean = false) = Segment(
        DataSpec("http://radio.test/$number"), null,
        mediaSequence = number.toLong(), title = title, isDiscontinuity = isDiscontinuity, hasGapTag = hasGapTag
    )

    private suspend fun record() = recorder.record(ResolvedStream(C.CONTENT_TYPE_HLS, FakeDataSource(ByteArray(0))), found)

    private suspend fun recordUntilLost(): IOException {
        try {
            record()
        } catch (e: IOException) {
            return e
        }
        fail("It should have ended with an exception")
        throw AssertionError()
    }

    /** Checks that all audio of these pieces is there, except for frames whose start was in a piece that isn't. */
    private fun assertRecorded(vararg numbers: Int) {
        val expected = numbers.flatMapIndexed { i, number ->
            val isCut = number > 0 && numbers.getOrNull(i - 1) != number - 1
            (0 until FRAMES).drop(if (isCut) 1 else 0).map { number * FRAMES + it }
        }.filter { it in frames.indices }
        // As numbers, so that a failure can be read
        assertEquals("Pieces ${numbers.asList()}", expected.map { frames.indexOf(frames[it]) }, found.frames.map(frames::indexOf))
    }

    @Test
    fun `it records piece after piece until the station ends`() = runTest {
        tracker.segments = pieces.indices.map { segment(it) }
        record()
        assertRecorded(*pieces.indices.toList().toIntArray())
        assertTrue(factory.areAllClosed)
    }

    @Test
    fun `titles come from the audio, or else from the list`() = runTest {
        answer = { if (it == 1) id3Tag("TIT2" to "In the audio") + pieces[1] else pieces[it] }
        tracker.segments = listOf(segment(0, "In the list"), segment(1, "Not this"), segment(2))
        record()
        assertEquals(listOf("In the list", "In the audio"), found.titles)
        assertEquals(listOf(0, FRAMES), found.titlePositions)
    }

    @Test
    fun `it follows the list also while a piece takes long`() = runTest {
        var failures = 3
        answer = { if (it == 0 && failures-- > 0) null else pieces[it] }
        tracker.segments = List(4) { segment(it) }
        val times = mutableListOf<Long>()
        tracker.flow = { segments ->
            flow {
                for (segment in segments) {
                    times += currentTime
                    emit(segment)
                    delay(100)
                }
            }
        }
        record()
        assertEquals(listOf(0L, 100L, 200L, 300L), times)
        assertRecorded(0, 1, 2, 3)
    }

    @Test
    fun `what was listed before the list was lost is still recorded`() = runTest {
        tracker.segments = List(3) { segment(it) }
        tracker.flow = { segments ->
            flow {
                segments.forEach { emit(it) }
                throw InvalidResponseCodeException(503)
            }
        }
        assertTrue(recordUntilLost() is InvalidResponseCodeException)
        assertRecorded(0, 1, 2)
    }

    @Test
    fun `after losing the network it goes on where it was`() = runTest {
        var isOnline = false
        answer = { if (it >= 2 && !isOnline) throw SocketTimeoutException() else pieces[it] }
        tracker.segments = List(5) { segment(it) }
        assertTrue(recordUntilLost() is SocketTimeoutException)
        assertRecorded(0, 1)
        isOnline = true
        record()
        assertEquals(listOf(null, 1L), tracker.starts)
        assertRecorded(0, 1, 2, 3, 4)
    }

    @Test
    fun `a piece that doesn't load after connecting again either is left out`() = runTest {
        answer = { if (it == 2) throw SocketTimeoutException() else pieces[it] }
        tracker.segments = List(5) { segment(it) }
        recordUntilLost()
        record()
        assertRecorded(0, 1, 3, 4)
        assertEquals("It waits for it once each time", listOf("0", "1", "2", "2", "3", "4"), factory.requests)
    }

    @Test
    fun `a piece that is gone or damaged is left out`() = runTest {
        for (piece in listOf(null, ByteArray(1_000), ByteArray(0))) {
            found.frames.clear()
            val first = pieces[0].copyOf(pieces[0].size - 20) // Whole frames only
            answer = { number -> if (number % 10 == 0) first else if (number % 10 == 1) piece else pieces[number % 10] }
            val start = tracker.starts.size * 10
            tracker.segments = List(4) { segment(start + it) }
            record()
            assertRecorded(0, 2, 3)
        }
    }

    @Test
    fun `it doesn't ask for pieces that the station itself is missing`() = runTest {
        tracker.segments = listOf(segment(0), segment(1, hasGapTag = true), segment(2))
        record()
        assertEquals(listOf("0", "2"), factory.requests)
        assertRecorded(0, 2)
    }

    @Test
    fun `pieces that don't follow each other aren't put together`() = runTest {
        // These two would fit, but the station says that there was something else between them
        answer = { if (it % 10 == 0) pieces[0] else pieces[1] }
        for (segments in listOf(listOf(segment(10), segment(11, isDiscontinuity = true)), listOf(segment(20), segment(22)))) {
            found.frames.clear()
            tracker.segments = segments
            record()
            assertEquals(((0 until 2 * FRAMES) - FRAMES).map { frames.indexOf(frames[it]) }, found.frames.map(frames::indexOf))
        }
    }

    @Test
    fun `when several pieces are missing it asks the station again`() = runTest {
        answer = { if (it in 1..4) null else pieces[it] }
        tracker.segments = List(7) { segment(it) }
        assertTrue(recordUntilLost() is InvalidResponseCodeException)
        assertEquals(setOf("0", "1", "2", "3"), factory.requests.toSet())
        record()
        assertEquals("It goes on after them", listOf(null, 3L), tracker.starts)
        assertRecorded(0, 5, 6)
    }

    private companion object {
        const val FRAMES = 60
    }
}
