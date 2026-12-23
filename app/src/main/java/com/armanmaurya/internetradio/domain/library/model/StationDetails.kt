package com.armanmaurya.internetradio.domain.library.model

/** Everything about a library station that the user can edit. */
data class StationDetails(
    val name: String,
    val url: String,
    val homepage: String = "",
    val favicon: String = "",
    val tags: List<String> = emptyList(),
    val countryCode: String = "",
    /** ISO 3166-2 code of the state or region. */
    val subdivision: String? = null,
    val languageCodes: List<String> = emptyList(),
    val codec: String = "unknown",
    val bitrate: Int = 0
)
