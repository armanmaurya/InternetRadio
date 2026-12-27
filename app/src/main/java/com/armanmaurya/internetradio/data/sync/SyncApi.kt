package com.armanmaurya.internetradio.data.sync

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface SyncApi {
    /** Takes the request already encoded, so an unanswered one is sent again byte for byte. */
    @POST("v1/me/sync")
    suspend fun sync(@Body request: RequestBody): Response<SyncResponseDto>
}

// Gson ignores Kotlin's null safety, so every field is nullable and checked when read.

@Keep
data class SyncResponseDto(
    @SerializedName("version") val version: Long?,
    @SerializedName("full") val full: Boolean?,
    @SerializedName("stations") val stations: List<EntryDto>?,
    @SerializedName("removed") val removed: List<String>?,
    @SerializedName("refused") val refused: List<RefusalDto>?,
    @SerializedName("tracks") val tracks: List<TrackEntryDto>?,
    @SerializedName("removed_tracks") val removedTracks: List<String>?
)

@Keep
data class TrackEntryDto(
    @SerializedName("id") val id: String?,
    @SerializedName("track") val track: TrackDto?,
    @SerializedName("starred_at") val starredAt: String?
)

@Keep
data class TrackDto(
    @SerializedName("station_id") val stationId: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("raw_title") val rawTitle: String?,
    @SerializedName("artist") val artist: String?,
    @SerializedName("cover_url") val coverUrl: String?
)

@Keep
data class EntryDto(
    @SerializedName("id") val id: String?,
    @SerializedName("station") val station: StationDto?,
    @SerializedName("position") val position: String?,
    @SerializedName("added_at") val addedAt: String?
)

@Keep
data class RefusalDto(
    @SerializedName("index") val index: Int?,
    @SerializedName("id") val id: String?,
    @SerializedName("reason") val reason: String?
)

@Keep
data class StationDto(
    @SerializedName("name") val name: String?,
    @SerializedName("stream") val stream: StreamDto?,
    @SerializedName("homepage") val homepage: String?,
    @SerializedName("favicon") val favicon: String?,
    @SerializedName("tags") val tags: List<String>?,
    @SerializedName("language_codes") val languageCodes: List<String>?,
    @SerializedName("region") val region: RegionDto?,
    @SerializedName("geo_lat") val geoLat: Double?,
    @SerializedName("geo_long") val geoLong: Double?,
    @SerializedName("is_custom") val isCustom: Boolean?
)

@Keep
data class StreamDto(
    @SerializedName("url") val url: String?,
    @SerializedName("url_resolved") val urlResolved: String?,
    @SerializedName("codec") val codec: String?,
    @SerializedName("bitrate") val bitrate: Int?
)

@Keep
data class RegionDto(
    @SerializedName("country_code") val countryCode: String?,
    @SerializedName("subdivision") val subdivision: String?
)
