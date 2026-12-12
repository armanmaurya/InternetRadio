package com.armanmaurya.internetradio.domain.lyrics.model

/** What to search lyrics for: the playing track, or what the user typed in "search manually". */
data class LyricsQuery(
    val trackTitle: String,
    val artistName: String? = null
)
