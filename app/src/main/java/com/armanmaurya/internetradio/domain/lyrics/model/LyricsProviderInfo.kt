package com.armanmaurya.internetradio.domain.lyrics.model

/** Which source a set of lyrics came from; also what the UI lists in the provider picker. */
data class LyricsProviderInfo(
    val id: String,
    val displayName: String,
    val websiteUrl: String? = null
)
