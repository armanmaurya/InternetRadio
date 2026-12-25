package com.armanmaurya.internetradio.data.remote.lyrics.lyricsplus

import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

interface LyricsPlusApi {
    /** [url] is a full `<mirror>/v2/lyrics/get` address: LyricsPlus runs on several community mirrors. */
    @GET
    suspend fun getLyrics(
        @Url url: String,
        @Query("title") title: String,
        @Query("artist") artist: String? = null,
        @Query("source") source: String = "apple,lyricsplus,musixmatch,spotify"
    ): LyricsPlusResponse
}
