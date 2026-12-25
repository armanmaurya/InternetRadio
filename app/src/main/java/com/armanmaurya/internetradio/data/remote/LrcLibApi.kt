package com.armanmaurya.internetradio.data.remote

import com.armanmaurya.internetradio.data.remote.dto.LrcLibResponse
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query

/**
 * Every call announces this app to LRCLIB with [APP_ID_HEADER]. The ID is public by design (LRCLIB's
 * developer portal calls it self-asserted, not a credential), so it lives in code rather than config.
 */
interface LrcLibApi {
    @Headers(APP_ID_HEADER)
    @GET("api/search")
    suspend fun searchLyrics(
        @Query("q") query: String
    ): List<LrcLibResponse>

    @Headers(APP_ID_HEADER)
    @GET("api/search")
    suspend fun searchLyricsExplicit(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String? = null
    ): List<LrcLibResponse>

    @Headers(APP_ID_HEADER)
    @GET("api/get/{id}")
    suspend fun getLyricsById(
        @retrofit2.http.Path("id") id: Long
    ): LrcLibResponse

    companion object {
        const val APP_ID = "1Wd0h4LMEgXGK7F5SR3RARtc3RT-_IfEYXjxs06a_Qw"
        const val APP_ID_HEADER = "Lrclib-App-Id: $APP_ID"
    }
}
