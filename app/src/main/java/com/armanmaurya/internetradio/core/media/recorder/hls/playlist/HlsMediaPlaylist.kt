package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec

/** The list of the latest pieces of a station's audio. */
internal class HlsMediaPlaylist(
    /** About how long pieces are, and so how often there is a new one. */
    val targetDurationUs: Long,
    val segments: List<Segment>,
    /** Whether the station has ended, so that there won't be any more. */
    val hasEndTag: Boolean
) {
    /** A piece of audio, or what has to be loaded before one. */
    data class Segment(
        val dataSpec: DataSpec,
        val encryptionKey: EncryptionKey?,
        val mediaSequence: Long = 0L,
        val durationUs: Long = 0L,
        /** When it was on air, as microseconds since 1970, if the station says so. */
        val dateTimeUs: Long? = null,
        val title: String? = null,
        val initializationSegment: Segment? = null,
        /** Whether something else starts here, which doesn't go on from the piece before. */
        val isDiscontinuity: Boolean = false,
        /** Whether the station itself is missing this piece. */
        val hasGapTag: Boolean = false
    )

    class EncryptionKey(val url: String, val iv: ByteArray)
}
