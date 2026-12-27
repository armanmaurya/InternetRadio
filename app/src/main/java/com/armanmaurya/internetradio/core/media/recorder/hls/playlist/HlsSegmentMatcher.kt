package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Finds the pieces in a live station's list that weren't in the lists before.
 *
 * Mostly their numbers tell. But many stations start to count again for each connection, some have
 * servers that count differently, and a few always say the same number. Then the names of the pieces
 * tell, or else their dates, or else how much time has passed.
 */
internal class HlsSegmentMatcher(private val timeSource: TimeSource = TimeSource.Monotonic) {
    /** What to add to the station's numbers, so that they go on. */
    private var offset = 0L

    /** Whether that's only an estimate, so that the next new piece may not fit to the one before. */
    private var isEstimate = false

    /** The last list that had something new. */
    private var known: KnownList? = null

    private class KnownList(segments: List<Segment>, val loadedAt: TimeMark) {
        val newest = segments.last()
        val numbers = numbersByName(segments)
    }

    /** The pieces that come after number [last], with numbers that go on from there. */
    fun findNewSegments(playlist: HlsMediaPlaylist, last: Long): List<Segment> {
        if (playlist.segments.isEmpty()) return emptyList()
        known?.let { updateOffset(playlist.segments, it) }

        val segments = playlist.segments.map { it.copy(mediaSequence = it.mediaSequence + offset) }
        if (known.let { it == null || it.newest.mediaSequence < segments.last().mediaSequence }) {
            known = KnownList(segments, timeSource.markNow())
        }
        val new = segments.filter { it.mediaSequence > last }
        if (new.isEmpty() || !isEstimate) return new
        isEstimate = false
        return listOf(new.first().copy(isDiscontinuity = true)) + new.drop(1)
    }

    private fun updateOffset(segments: List<Segment>, known: KnownList) {
        val newest = segments.last()
        val passed = known.loadedAt.elapsedNow()
        // One connection can be further behind than another, which only dates tell
        val passedByDate = known.newest.dateTimeUs?.let { newest.dateTimeUs?.minus(it) }?.microseconds
            ?.takeIf { (it - passed).absoluteValue < MAX_DATE_DIFFERENCE }
        val pieceUs = segments.map { it.durationUs }.average().coerceAtLeast(1.0)
        val expected = known.newest.mediaSequence + (passedByDate ?: passed).toDouble(DurationUnit.MICROSECONDS) / pieceUs
        fun errorOf(offset: Long) = abs(newest.mediaSequence + offset - expected)

        val offsetByName = numbersByName(segments).mapNotNull { (name, number) -> known.numbers[name]?.minus(number) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        if (offsetByName != null) {
            // Some stations use the same names over and over, but then the numbers fit better
            if (errorOf(offsetByName) <= MAX_ERROR || errorOf(offsetByName) <= errorOf(offset)) offset = offsetByName
            return
        }

        val new = newest.mediaSequence + offset - known.newest.mediaSequence
        val isRight = if (passedByDate != null) {
            errorOf(offset) < 1
        } else {
            // Another server can be a little behind, and a station not much faster than its pieces are long
            new >= -1 && new <= MAX_ERROR + 1 + 1.2 * (expected - known.newest.mediaSequence)
        }
        if (!isRight) {
            offset = expected.roundToLong() - newest.mediaSequence
            isEstimate = true
        }
    }

    private companion object {
        /** How many pieces more or less than expected are normal. */
        const val MAX_ERROR = 2

        /** Clocks that are further off don't tell anything. */
        val MAX_DATE_DIFFERENCE = 1.minutes

        /** The numbers of [segments] by their names, except for names that several of them have. */
        fun numbersByName(segments: List<Segment>): Map<String, Long> =
            segments.flatMap { segment -> namesOf(segment).map { it to segment.mediaSequence } }
                .groupBy({ it.first }, { it.second })
                .filterValues { it.size == 1 }
                .mapValues { it.value.single() }

        /** Without the server, as there can be several, and also without what may only tell who is listening. */
        fun namesOf(segment: Segment): Set<String> {
            val path = segment.dataSpec.url.substringAfter("://").substringAfter("/")
            return setOf(path, path.substringBefore("?")).mapTo(mutableSetOf()) { "$it@${segment.dataSpec.position}" }
        }
    }
}
