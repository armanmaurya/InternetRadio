package com.armanmaurya.internetradio.data.remote.lyrics

import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery

/** One lyrics source. Only [com.armanmaurya.internetradio.data.repository.LyricsRepositoryImpl] talks to these. */
interface LyricsProvider {
    val info: LyricsProviderInfo
    val priority: Int
    val supportsSyncedLyrics: Boolean

    suspend fun searchLyrics(query: LyricsQuery): Lyrics?
    suspend fun fetchByLocator(token: String): Lyrics?
}
