package com.armanmaurya.internetradio.data.remote.lyrics.lrcred

import com.google.gson.annotations.SerializedName

data class LrcRedSearchResponse(
    @SerializedName("results") val results: List<LrcRedHit>? = null
)

data class LrcRedHit(
    @SerializedName("id") val id: String? = null,
    @SerializedName("isrc") val isrc: String? = null,
    @SerializedName("track_name") val trackName: String? = null,
    @SerializedName("artist_name") val artistName: String? = null,
    @SerializedName("album_name") val albumName: String? = null,
    @SerializedName("duration") val durationSeconds: Int? = null,
    /** "word" or "line". */
    @SerializedName("timing_type") val timingType: String? = null
) {
    /** What the TTML download is keyed by. */
    val recordingKey: String? get() = (isrc ?: id)?.takeIf { it.isNotBlank() }
}
