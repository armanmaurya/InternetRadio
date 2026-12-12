package com.armanmaurya.internetradio.domain.lyrics.repository

import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult

interface LyricsRepository {

    /** Asks every enabled provider in parallel and returns the best match plus all candidates. */
    suspend fun search(query: LyricsQuery): LyricsSearchResult

    /** Lyrics from one provider only; null when it has none or couldn't be reached. */
    suspend fun getFromProvider(providerId: String, query: LyricsQuery): Lyrics?

    /**
     * Lyrics for a previously stored provider locator (e.g. "lrclib:2392").
     * Returns null if the locator cannot be resolved.
     */
    suspend fun getByLocator(locator: String): Lyrics?

    /** Every lyrics provider the app knows. */
    fun getProviders(): List<LyricsProviderInfo>
}
