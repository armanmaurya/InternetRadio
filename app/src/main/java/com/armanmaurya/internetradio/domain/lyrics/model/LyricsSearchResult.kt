package com.armanmaurya.internetradio.domain.lyrics.model

/** Outcome of searching every enabled lyrics provider for one track. */
sealed interface LyricsSearchResult {
    /** [selected] is the best match; [candidates] holds every usable result, one per provider. */
    data class Found(val selected: Lyrics, val candidates: List<Lyrics>) : LyricsSearchResult

    /** No provider has lyrics for this track. */
    data object NotFound : LyricsSearchResult

    /** The search couldn't run right now; says nothing about whether lyrics exist. */
    data object Unavailable : LyricsSearchResult
}
