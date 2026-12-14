package com.armanmaurya.internetradio.service.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether [TrackObserver] is still looking up cover art and clean names for the current song.
 *
 * This used to travel in the media item's metadata extras, but Media3 ignores extras when
 * comparing metadata. When the lookup found nothing, the "done" update looked identical,
 * no metadata change was reported, and the UI waited forever (shimmer and lyrics both stuck).
 */
@Singleton
class ArtworkFetchStatus @Inject constructor() {

    /** Raw stream title of the song being looked up, or null when nothing is pending. */
    private val fetchingFor = MutableStateFlow<String?>(null)

    val fetchingTrack: StateFlow<String?> = fetchingFor.asStateFlow()

    fun start(rawTrack: String) {
        fetchingFor.value = rawTrack
    }

    /** Ends the lookup for [rawTrack] only, so a stale job can't clear a newer song's lookup. */
    fun finish(rawTrack: String) {
        fetchingFor.update { if (it == rawTrack) null else it }
    }

    fun clear() {
        fetchingFor.value = null
    }
}
