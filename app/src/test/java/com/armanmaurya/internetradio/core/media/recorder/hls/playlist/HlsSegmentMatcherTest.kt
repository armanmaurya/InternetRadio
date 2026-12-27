package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** Each of these is what some real stations do. Their pieces are 10 seconds long here. */
class HlsSegmentMatcherTest {

    private val time = TestTimeSource()
    private val matcher = HlsSegmentMatcher(time)

    /** Pieces that really are number [pieces], but that the station gives numbers from [first] on. */
    private fun list(pieces: IntRange, first: Int = pieces.first, date: (Int) -> Int? = { null }, name: (Int) -> String = { "$it.ts" }) =
        HlsMediaPlaylist(
            targetDurationUs = 10_000_000,
            segments = pieces.mapIndexed { i, piece ->
                Segment(
                    DataSpec(name(piece).let { if (it.contains("://")) it else "https://radio.test/live/$it" }), null,
                    mediaSequence = first.toLong() + i,
                    durationUs = 10_000_000,
                    dateTimeUs = date(piece)?.let { it * 1_000_000L },
                    title = "$piece"
                )
            },
            hasEndTag = false
        )

    /** Loads [playlist] some [seconds] after the one before, and returns which pieces it takes for new. */
    private fun find(playlist: HlsMediaPlaylist, seconds: Int = 10, last: Int = numbers.last()): List<Int> {
        time += seconds.seconds
        val new = matcher.findNewSegments(playlist, last.toLong())
        numbers += new.map { it.mediaSequence.toInt() }
        discontinuities += new.filter { it.isDiscontinuity }.map { it.title!!.toInt() }
        return new.map { it.title!!.toInt() }
    }

    private val numbers = mutableListOf(-1)
    private val discontinuities = mutableListOf<Int>()

    @Test
    fun `new pieces have higher numbers`() {
        assertEquals((100..104).toList(), find(list(100..104)))
        assertEquals(emptyList<Int>(), find(list(100..104)))
        assertEquals(listOf(105, 106), find(list(102..106)))
        assertEquals("Those between are gone", listOf(110, 111, 112), find(list(110..112), seconds = 60))
        assertEquals(listOf(-1, 100, 101, 102, 103, 104, 105, 106, 110, 111, 112), numbers)
        assertEquals(emptyList<Int>(), discontinuities)
    }

    @Test
    fun `pieces that aren't needed any more are left out`() {
        find(list(100..104))
        assertEquals(listOf(103, 104, 105), find(list(101..105), last = 102))
    }

    @Test
    fun `an older list, from a server that is behind, has nothing new`() {
        find(list(100..104))
        assertEquals(emptyList<Int>(), find(list(98..102)))
        assertEquals(emptyList<Int>(), find(list(99..103, name = { "other/$it.ts" })))
        assertEquals(listOf(105), find(list(101..105)))
    }

    @Test
    fun `numbers can start again for each connection, while the names go on`() {
        find(list(100..104))
        assertEquals(listOf(105), find(list(103..105, first = 0)))
        assertEquals(listOf(106), find(list(103..106, first = 0)))
        assertEquals(listOf(-1) + (100..106), numbers)
        assertEquals(emptyList<Int>(), discontinuities)
    }

    @Test
    fun `a new connection can start further back`() {
        find(list(100..120))
        assertEquals(emptyList<Int>(), find(list(103..105, first = 0)))
        assertEquals(listOf(121, 122), find(list(103..122, first = 0)))
    }

    @Test
    fun `names count more than numbers that fit by chance`() {
        find(list(100..104, first = 0))
        assertEquals(emptyList<Int>(), find(list(100..104, first = 1)))
        assertEquals(listOf(105), find(list(101..105, first = 2)))
    }

    @Test
    fun `names count even if a station stood still for a while`() {
        find(list(100..104))
        assertEquals(listOf(105, 106), find(list(104..106, first = 0), seconds = 60))
    }

    @Test
    fun `names can be others for each connection, while the numbers go on`() {
        find(list(100..104, name = { "a_$it.ts" }))
        assertEquals(listOf(105), find(list(101..105, name = { "b_$it.ts" })))
    }

    @Test
    fun `some always say the same number`() {
        find(list(100..104, first = 1))
        assertEquals(listOf(105), find(list(101..105, first = 1)))
        assertEquals(listOf(106, 107), find(list(103..107, first = 1), seconds = 20))
    }

    @Test
    fun `some use the same few names over and over`() {
        find(list(100..104, name = { "${it % 10}.ts" }))
        assertEquals(listOf(105), find(list(101..105, name = { "${it % 10}.ts" })))
        assertEquals((111..115).toList(), find(list(111..115, name = { "${it % 10}.ts" }), seconds = 100))
    }

    @Test
    fun `a name that several pieces have tells nothing`() {
        find(list(100..104, name = { "live.ts" }))
        assertEquals(listOf(105), find(list(101..105, name = { "live.ts" })))
    }

    @Test
    fun `a name that comes again, such as a jingle's, doesn't count against the others`() {
        val name = { piece: Int -> if (piece % 4 == 2) "jingle.ts" else "$piece.ts" }
        find(list(100..104, name = name))
        assertEquals(listOf(105, 106), find(list(103..106, first = 0, name = name), seconds = 20))
    }

    @Test
    fun `names count without the address of the server and what comes after them, unless all are the same`() {
        find(list(100..104, name = { "$it.ts?key=1" }))
        assertEquals(listOf(105), find(list(101..105, first = 0, name = { "https://other.test/live/$it.ts?key=2" }), seconds = 30))
        val matcher = HlsSegmentMatcher(time)
        matcher.findNewSegments(list(100..104, name = { "get.ts?piece=$it" }), -1)
        assertEquals(listOf("105"), matcher.findNewSegments(list(101..105, first = 0, name = { "get.ts?piece=$it" }), 104).map { it.title })
    }

    @Test
    fun `the same names in another folder are other pieces`() {
        find(list(100..104, first = 1, name = { "a/${it - 99}.ts" }))
        assertEquals(listOf(105), find(list(103..105, first = 1, name = { "b/${it - 102}.ts" })))
    }

    @Test
    fun `pieces of one file are told apart by where they are in it`() {
        fun parts(pieces: IntRange, first: Int) = list(pieces, first).let { list ->
            HlsMediaPlaylist(list.targetDurationUs, list.segments.map {
                it.copy(dataSpec = DataSpec("https://radio.test/all.ts", it.title!!.toLong() * 1_000, 1_000))
            }, false)
        }
        find(parts(100..104, first = 100))
        assertEquals(listOf(105), find(parts(103..105, first = 0), seconds = 30))
    }

    @Test
    fun `dates tell when nothing else does`() {
        val dates = { piece: Int -> piece * 10 }
        find(list(100..104, first = 1, dates, name = { "a_$it.ts" }))
        // It isn't as far as the time that has passed, or further
        assertEquals(listOf(105), find(list(103..105, first = 1, dates, name = { "b_$it.ts" }), seconds = 30))
        assertEquals((106..110).toList(), find(list(104..110, first = 1, dates, name = { "c_$it.ts" })))
        assertEquals(listOf(-1) + (1..11), numbers)
        assertEquals("One can't be sure that they fit together", listOf(105, 106), discontinuities)
    }

    @Test
    fun `when nothing tells, it's the time that has passed`() {
        find(list(100..104, name = { "a_$it.ts" }))
        assertEquals(listOf(106, 107), find(list(100..107, first = 0, name = { "b_$it.ts" }), seconds = 22))
        assertEquals(listOf(108), find(list(101..108, first = 1, name = { "b_$it.ts" })))
        assertEquals(listOf(109), find(list(102..109, first = 5_000, name = { "c_$it.ts" })))
        assertEquals("After a long time all are new", (300..304).toList(), find(list(300..304, first = 0, name = { "d_$it.ts" }), seconds = 2_000))
        assertEquals(listOf(106, 109, 300), discontinuities)
    }

    @Test
    fun `the time counts since something was new`() {
        find(list(100..104))
        assertEquals(emptyList<Int>(), find(list(100..104)))
        assertEquals(emptyList<Int>(), find(list(98..102)))
        assertEquals(listOf(105, 106, 107), find(list(100..107, first = 0, name = { "b_$it.ts" })))
    }

    @Test
    fun `an estimate that finds nothing new is still one when there is something`() {
        find(list(100..104, name = { "a_$it.ts" }))
        assertEquals(emptyList<Int>(), find(list(100..104, first = 0, name = { "b_$it.ts" }), seconds = 1))
        assertEquals(listOf(105), find(list(101..105, first = 1, name = { "b_$it.ts" })))
        assertEquals(listOf(106), find(list(102..106, first = 2, name = { "b_$it.ts" })))
        assertEquals(listOf(105), discontinuities)
    }

    @Test
    fun `dates that can't be right don't count`() {
        find(list(100..104, first = 1, date = { 0 }, name = { "a_$it.ts" }))
        assertEquals(listOf(105), find(list(103..105, first = 0, date = { 10_000 }, name = { "b_$it.ts" })))
    }

    @Test
    fun `an empty list has nothing new`() {
        assertEquals(emptyList<Int>(), find(list(IntRange.EMPTY)))
        assertEquals(listOf(5), find(list(5..5)))
        assertEquals(emptyList<Int>(), find(list(IntRange.EMPTY)))
        assertEquals(listOf(6), find(list(5..6)))
    }
}
