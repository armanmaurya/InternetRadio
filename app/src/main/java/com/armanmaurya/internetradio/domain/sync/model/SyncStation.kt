package com.armanmaurya.internetradio.domain.sync.model

/** The details of a station that sync with the account, shaped as the server stores them. */
data class SyncStation(
    val name: String,
    val stream: SyncStream,
    val homepage: String = "",
    val favicon: String = "",
    val tags: List<String> = emptyList(),
    val languageCodes: List<String> = emptyList(),
    val region: SyncRegion = SyncRegion(),
    // Set when a station is added; the server does not let them be edited.
    val geoLat: Double? = null,
    val geoLong: Double? = null,
    val isCustom: Boolean = false
)

/** One detail, because the rest only describes the URL. */
data class SyncStream(
    val url: String,
    val urlResolved: String = "",
    val codec: String = "",
    val bitrate: Int = 0
)

/** One detail, because a subdivision belongs to its country. */
data class SyncRegion(
    val countryCode: String = "",
    val subdivision: String = ""
)

/** A detail that can be edited, so it is compared, sent and merged on its own. */
enum class StationField(val wireName: String) {
    NAME("name"),
    STREAM("stream"),
    HOMEPAGE("homepage"),
    FAVICON("favicon"),
    TAGS("tags"),
    LANGUAGE_CODES("language_codes"),
    REGION("region");

    fun get(station: SyncStation): Any = when (this) {
        NAME -> station.name
        STREAM -> station.stream
        HOMEPAGE -> station.homepage
        FAVICON -> station.favicon
        TAGS -> station.tags
        LANGUAGE_CODES -> station.languageCodes
        REGION -> station.region
    }

    /**
     * Whether the two have a different value that the user can tell apart. The address a stream
     * redirects to is looked up by the app and may change any time, so it doesn't count.
     */
    fun differs(one: SyncStation, other: SyncStation): Boolean = when (this) {
        STREAM -> one.stream.copy(urlResolved = "") != other.stream.copy(urlResolved = "")
        else -> get(one) != get(other)
    }

    @Suppress("UNCHECKED_CAST")
    fun set(station: SyncStation, value: Any): SyncStation = when (this) {
        NAME -> station.copy(name = value as String)
        STREAM -> station.copy(stream = value as SyncStream)
        HOMEPAGE -> station.copy(homepage = value as String)
        FAVICON -> station.copy(favicon = value as String)
        TAGS -> station.copy(tags = value as List<String>)
        LANGUAGE_CODES -> station.copy(languageCodes = value as List<String>)
        REGION -> station.copy(region = value as SyncRegion)
    }
}

/** A station in the library or on the account, with its place in the custom order. */
data class SyncItem(
    /** A lowercase UUID. */
    val id: String,
    val station: SyncStation,
    val position: String,
    /** Milliseconds since the epoch. */
    val addedAt: Long
) {
    /** Whether the editable details and the position are the same; geo and is_custom cannot change. */
    fun sameAs(other: SyncItem): Boolean =
        position == other.position && StationField.entries.all { it.get(station) == it.get(other.station) }
}
