package com.armanmaurya.internetradio.data.remote.lyrics.betterlyrics

import com.google.gson.annotations.SerializedName

/**
 * Reply of `GET /getLyrics`: `{"ttml": "<tt ...>"}`. The `/ttml/getLyrics` variant names the same
 * document `lyrics`, so both are read. Songs Better Lyrics hasn't cached answer 401 instead.
 */
data class BetterLyricsResponse(
    @SerializedName("ttml") val ttml: String? = null,
    @SerializedName("lyrics") val lyrics: String? = null
) {
    val document: String? get() = (ttml ?: lyrics)?.trim()?.takeIf { it.isNotEmpty() }
}
