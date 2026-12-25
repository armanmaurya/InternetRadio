package com.armanmaurya.internetradio.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import com.armanmaurya.internetradio.domain.library.model.toRadioStation
import com.armanmaurya.internetradio.domain.model.RadioStation

@Entity(tableName = "stations", indices = [Index("position")])
data class StationEntity(
    @PrimaryKey val stationUuid: String,
    val name: String,
    val url: String,
    val urlResolved: String = "",
    val favicon: String = "",
    val tags: List<String> = emptyList(),
    val countryCode: String = "",
    @ColumnInfo(defaultValue = "")
    val languageCodes: List<String> = emptyList(),
    val codec: String = "unknown",
    val bitrate: Int = 0,
    @ColumnInfo(defaultValue = "")
    val homepage: String = "",
    val iso3166_2: String? = null,
    val geoLat: Double? = null,
    val geoLong: Double? = null,
    @ColumnInfo(defaultValue = "0")
    val isCustom: Boolean = false,

    // State & Sorting flags
    @ColumnInfo(defaultValue = "0")
    val isFavorite: Boolean = false,
    val addedAt: Long? = null,
    /** Place in the custom order, see [com.armanmaurya.internetradio.domain.library.model.Positions]. */
    @ColumnInfo(defaultValue = "")
    val position: String = "",
    val lastPlayedAt: Long? = null,
    @ColumnInfo(defaultValue = "1.0")
    val volumeLevel: Float = 1.0f
)

fun StationEntity.toDomain(): RadioStation = toLibraryStation().toRadioStation()

fun StationEntity.toLibraryStation() = LibraryStation(
    id = stationUuid,
    details = StationDetails(
        name = name,
        url = url,
        homepage = homepage,
        favicon = favicon,
        tags = tags,
        countryCode = countryCode,
        subdivision = iso3166_2,
        languageCodes = languageCodes,
        codec = codec,
        bitrate = bitrate
    ),
    urlResolved = urlResolved,
    geoLat = geoLat,
    geoLong = geoLong,
    isCustom = isCustom,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
    volumeLevel = volumeLevel
)

// The stations table only holds library stations; recents live in recent_stations
fun LibraryStation.toEntity(position: String = "") = StationEntity(
    stationUuid = id,
    name = details.name,
    url = details.url,
    urlResolved = urlResolved,
    favicon = details.favicon,
    tags = details.tags,
    countryCode = details.countryCode,
    languageCodes = details.languageCodes,
    codec = details.codec,
    bitrate = details.bitrate,
    homepage = details.homepage,
    iso3166_2 = details.subdivision,
    geoLat = geoLat,
    geoLong = geoLong,
    isCustom = isCustom,
    isFavorite = true,
    addedAt = addedAt,
    position = position,
    lastPlayedAt = lastPlayedAt,
    volumeLevel = volumeLevel
)
