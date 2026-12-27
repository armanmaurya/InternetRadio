package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import kotlinx.coroutines.flow.Flow

/** Follows a station's list of pieces, in which there is always something new. */
internal interface HlsPlaylistTracker {
    /**
     * Gives each new piece once, in order. Pieces that follow each other have numbers that do too.
     *
     * It ends when the station does, and throws an IOException when the list can't be followed any more.
     *
     * [source] is what was found at the station's address. [after] is the number of the last piece
     * that is needed no more, or null at the start.
     */
    fun segments(source: DataSource, after: Long?): Flow<Segment>
}
