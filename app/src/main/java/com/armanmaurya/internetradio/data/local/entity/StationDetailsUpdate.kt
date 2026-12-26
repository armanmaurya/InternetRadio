package com.armanmaurya.internetradio.data.local.entity

import com.armanmaurya.internetradio.domain.library.model.StationDetails

/** The columns of [StationEntity] that an edit writes; every other column keeps its value. */
data class StationDetailsUpdate(
    val stationUuid: String,
    val name: String,
    val url: String,
    val urlResolved: String,
    val favicon: String,
    val tags: List<String>,
    val countryCode: String,
    val languageCodes: List<String>,
    val codec: String,
    val bitrate: Int,
    val homepage: String,
    val iso3166_2: String?
)

/** The columns of [StationEntity] that sync writes: the details and the place in the custom order. */
data class StationSyncUpdate(
    val stationUuid: String,
    val name: String,
    val url: String,
    val urlResolved: String,
    val favicon: String,
    val tags: List<String>,
    val countryCode: String,
    val languageCodes: List<String>,
    val codec: String,
    val bitrate: Int,
    val homepage: String,
    val iso3166_2: String?,
    val position: String
)

fun StationDetailsUpdate(stationId: String, details: StationDetails, urlResolved: String) = StationDetailsUpdate(
    stationUuid = stationId,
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
    iso3166_2 = details.subdivision
)
