package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.datasource.readToEnd
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMultivariantPlaylist.Variant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Loads a station's list again and again, about as often as there is something new in it. */
@OptIn(UnstableApi::class)
internal class DefaultHlsPlaylistTracker(
    private val dataSourceFactory: DataSource.Factory,
    private val timeSource: TimeSource = TimeSource.Monotonic
) : HlsPlaylistTracker {
    /** Whether there was a list without an end, so that an end only means that the station went away. */
    private var isLive = false

    private val segmentMatcher = HlsSegmentMatcher(timeSource)

    override fun segments(source: DataSource, after: Long?): Flow<Segment> = flow {
        var loadedAt = timeSource.markNow()
        var changedAt = loadedAt
        val (url, firstPlaylist) = open(source.url, source.use(::read))
        var playlist = firstPlaylist
        var last = after
        var failures = 0
        while (true) {
            var segments = segmentMatcher.findNewSegments(playlist, last ?: -1)
            if (last == null && !playlist.hasEndTag) segments = segments.takeLast(START_SEGMENTS)
            segments.forEach { emit(it) }
            if (segments.isNotEmpty()) {
                last = segments.last().mediaSequence
                changedAt = loadedAt
            }
            if (playlist.hasEndTag) {
                if (isLive) throw EOFException("The station has ended its list")
                return@flow
            }
            isLive = true
            if (changedAt.elapsedNow() > playlist.targetDurationUs.microseconds * STUCK_FACTOR) {
                throw IOException("The station's list stands still")
            }

            delay(reloadInterval(playlist, hasChanged = segments.isNotEmpty()) - loadedAt.elapsedNow())
            loadedAt = timeSource.markNow()
            try {
                playlist = load(url).toMediaPlaylist()
                failures = 0
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                // A timeout has taken long enough already
                if (++failures == MAX_FAILURES || e is SocketTimeoutException) throw e
            }
        }
    }

    /** The list of pieces that [answer] is or leads to, with its address. That of [answer] is [address]. */
    private fun open(address: String, answer: Answer, listsLeft: Int = MAX_LISTS): Pair<String, HlsMediaPlaylist> {
        if (!HlsPlaylistParser.isMultivariantPlaylist(answer.text)) return address to answer.toMediaPlaylist()

        val playlist = HlsPlaylistParser.parseMultivariantPlaylist(answer.url, answer.text)
        var error: IOException = ParserException.createForMalformedManifest("The station offers nothing", null)
        // A quality can lead to another station with qualities of its own, such as when this one is closed
        if (listsLeft > 0) {
            for (variant in playlist.variants.sortedWith(BEST_FIRST)) {
                val audios = playlist.audios.filter { it.url != null && it.groupId == variant.audioGroupId }
                val url = (audios.find { it.isDefault } ?: audios.firstOrNull())?.url ?: variant.url
                try {
                    return open(url, load(url), listsLeft - 1)
                } catch (e: IOException) {
                    // Without an answer the others wouldn't work either
                    if (e !is InvalidResponseCodeException && e !is ParserException) throw e
                    error = e
                }
            }
        }
        throw error
    }

    private fun load(url: String): Answer = dataSourceFactory.createDataSource().use {
        it.open(DataSpec(url))
        read(it)
    }

    private fun read(source: DataSource) = Answer(source.url, source.readToEnd(MAX_SIZE).decodeToString())

    /** A list as it came, from [url], which isn't always where it was asked for. What is in it is relative to that. */
    private class Answer(val url: String, val text: String) {
        fun toMediaPlaylist() = HlsPlaylistParser.parseMediaPlaylist(url, text)
    }

    private fun reloadInterval(playlist: HlsMediaPlaylist, hasChanged: Boolean): Duration {
        val interval = minOf(playlist.targetDurationUs, playlist.segments.lastOrNull()?.durationUs ?: Long.MAX_VALUE).microseconds
        val isShort = playlist.segments.size < START_SEGMENTS
        return (if (hasChanged && !isShort) interval else interval / 2).coerceAtLeast(MIN_INTERVAL)
    }

    private companion object {
        /** AAC, MP3, FLAC and Opus, but neither xHE-AAC (40.42) nor Dolby (a5 and a6). */
        val SAVABLE_CODEC = Regex("""mp4a\.(?!40\.42|a[56])|mp3|flac|opus""", RegexOption.IGNORE_CASE)

        /** Stations can be wrong about what they send, so the others are still worth a try in the end. */
        val BEST_FIRST = compareByDescending<Variant> { it.codecs == null || SAVABLE_CODEC.containsMatchIn(it.codecs) }
            .thenByDescending { it.bandwidth }

        /** How many pieces to start with, as the newest one of all may not be everywhere yet. */
        const val START_SEGMENTS = 3
        const val STUCK_FACTOR = 3.5
        const val MAX_LISTS = 2
        const val MAX_FAILURES = 2
        const val MAX_SIZE = 16 * 1024 * 1024
        val MIN_INTERVAL = 500.milliseconds
    }
}
