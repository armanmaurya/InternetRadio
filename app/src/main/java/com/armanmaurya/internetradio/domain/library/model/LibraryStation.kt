package com.armanmaurya.internetradio.domain.library.model

import com.armanmaurya.internetradio.domain.model.RadioStation

/** A station as it is saved in the library. */
data class LibraryStation(
    val id: String,
    val details: StationDetails,
    /** The stream behind [StationDetails.url] when that is a playlist; blank if not known. */
    val urlResolved: String = "",
    val geoLat: Double? = null,
    val geoLong: Double? = null,
    val isCustom: Boolean = false,
    val addedAt: Long? = null,
    val lastPlayedAt: Long? = null,
    val volumeLevel: Float = 1.0f
)

fun LibraryStation.toRadioStation() = RadioStation(
    changeUuid = "",
    stationUuid = id,
    name = details.name,
    url = details.url,
    urlResolved = urlResolved.ifBlank { details.url },
    homepage = details.homepage,
    favicon = details.favicon,
    tags = details.tags,
    country = "",
    countryCode = details.countryCode,
    state = "",
    iso3166_2 = details.subdivision,
    language = "",
    languageCodes = details.languageCodes,
    votes = 0,
    lastChangeTime = "",
    codec = details.codec,
    bitrate = details.bitrate,
    lastCheckOk = true,
    lastCheckTime = "",
    lastCheckOkTime = "",
    lastLocalCheckTime = "",
    clickTimestamp = "",
    clickCount = 0,
    clickTrend = 0,
    sslError = false,
    geoLat = geoLat,
    geoLong = geoLong,
    geoDistance = null,
    hasExtendedInfo = false,
    isCustom = isCustom,
    volumeLevel = volumeLevel
)

fun RadioStation.toLibraryStation(addedAt: Long? = null, lastPlayedAt: Long? = null) = LibraryStation(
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
    urlResolved = urlResolved.ifBlank { url },
    geoLat = geoLat,
    geoLong = geoLong,
    isCustom = isCustom,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
    volumeLevel = volumeLevel ?: 1.0f
)
