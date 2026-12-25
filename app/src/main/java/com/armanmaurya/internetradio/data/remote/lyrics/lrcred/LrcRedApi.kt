package com.armanmaurya.internetradio.data.remote.lyrics.lrcred

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface LrcRedApi {
    /** Name search; each hit is one recording, identified by its ISRC. Always returns its closest guesses. */
    @GET("api/v1")
    suspend fun search(
        @Query("track") track: String,
        @Query("artist") artist: String? = null
    ): LrcRedSearchResponse

    /** Apple-style TTML for one recording (word- or line-timed); 404 when the archive has none. */
    @GET("s/{isrc}.ttml")
    suspend fun getTtml(@Path("isrc") isrc: String): ResponseBody
}
