package com.armanmaurya.internetradio.core.media.recorder.hls

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.recorder.Recorder
import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsPlaylistTracker
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Records stations that send their audio in pieces, with a list of the latest ones. */
@OptIn(UnstableApi::class)
internal class HlsRecorder(
    private val playlistTracker: HlsPlaylistTracker,
    private val segmentLoader: HlsSegmentLoader,
    private val segmentExtractor: HlsSegmentExtractor
) : Recorder {
    /** The last piece that is done, whether it could be recorded or not. */
    private var lastSequence: Long? = null

    /** The piece for which there was no answer the last time. */
    private var unansweredSequence: Long? = null
    private var missingInARow = 0

    override suspend fun record(stream: ResolvedStream, listener: AudioTrackOutput.Listener) {
        playlistTracker.segments(stream.dataSource, lastSequence)
            .map { Result.success(it) }
            // The pieces that were listed before are still good
            .catch { emit(Result.failure(it)) }
            // It has to follow the list also while a piece is loading, or it would miss some
            .buffer(Channel.UNLIMITED)
            .collect { record(it.getOrThrow(), listener) }
    }

    private suspend fun record(segment: Segment, listener: AudioTrackOutput.Listener) {
        if (segment.isDiscontinuity || segment.mediaSequence != lastSequence?.plus(1)) segmentExtractor.reset()
        val output = try {
            extract(segment)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            leaveOut(segment, e)
            return
        }
        lastSequence = segment.mediaSequence
        missingInARow = 0
        if (!output.hasTitle) segment.title?.let { listener.onTitle(it) }
        output.drainTo(listener)
    }

    private suspend fun extract(segment: Segment): AudioTrackOutput {
        if (segment.hasGapTag) throw ParserException.createForMalformedManifest("The station is missing a piece", null)
        val initializationData = segmentLoader.loadInitializationData(segment)
        val output = segmentExtractor.extract(segmentLoader.load(segment), initializationData, segment.dataSpec.position)
        if (!output.hasSampleData) throw ParserException.createForMalformedContainer("There is no audio in a piece", null)
        return output
    }

    /** Goes on without [segment], unless it's better to connect to the station again because of [cause]. */
    private fun leaveOut(segment: Segment, cause: IOException) {
        val isAnswer = cause is InvalidResponseCodeException || cause is ParserException
        if (!isAnswer && segment.mediaSequence != unansweredSequence) {
            // The network may be gone. When it's back the piece can still be there
            unansweredSequence = segment.mediaSequence
            throw cause
        }
        lastSequence = segment.mediaSequence
        segmentExtractor.reset()
        if (++missingInARow % MAX_MISSING_IN_A_ROW == 0) throw cause
    }

    private companion object {
        /** After this many something else is wrong, such as an address that has expired. */
        const val MAX_MISSING_IN_A_ROW = 3
    }
}
