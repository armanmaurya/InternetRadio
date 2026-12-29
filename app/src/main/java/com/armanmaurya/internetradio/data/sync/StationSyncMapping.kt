package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.StationSyncUpdate
import com.armanmaurya.internetradio.data.local.entity.SyncConflictEntity
import com.armanmaurya.internetradio.data.local.entity.SyncCopyEntity
import com.armanmaurya.internetradio.domain.sync.model.OpenConflict
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRegion
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream

internal const val STATION_KIND = "station"

internal fun StationEntity.toSyncItem() = SyncItem(
    id = stationUuid,
    station = SyncStation(
        name = name,
        stream = SyncStream(url, urlResolved, codec, bitrate),
        homepage = homepage,
        favicon = favicon,
        tags = tags,
        languageCodes = languageCodes,
        region = SyncRegion(countryCode, iso3166_2.orEmpty()),
        geoLat = geoLat,
        geoLong = geoLong,
        isCustom = isCustom
    ),
    position = position,
    // Stations saved before the app kept dates have none; the server needs one.
    addedAt = addedAt ?: 0L
)

/** A station that sync adds to the library. */
internal fun SyncItem.toNewEntity() = StationEntity(
    stationUuid = id,
    name = station.name,
    url = station.stream.url,
    urlResolved = station.stream.urlResolved,
    favicon = station.favicon,
    tags = station.tags,
    countryCode = station.region.countryCode,
    languageCodes = station.languageCodes,
    codec = station.stream.codec,
    bitrate = station.stream.bitrate,
    homepage = station.homepage,
    iso3166_2 = station.region.subdivision.ifEmpty { null },
    geoLat = station.geoLat,
    geoLong = station.geoLong,
    isCustom = station.isCustom,
    isFavorite = true,
    addedAt = addedAt,
    position = position
)

internal fun SyncItem.toSyncUpdate() = StationSyncUpdate(
    stationUuid = id,
    name = station.name,
    url = station.stream.url,
    urlResolved = station.stream.urlResolved,
    favicon = station.favicon,
    tags = station.tags,
    countryCode = station.region.countryCode,
    languageCodes = station.languageCodes,
    codec = station.stream.codec,
    bitrate = station.stream.bitrate,
    homepage = station.homepage,
    iso3166_2 = station.region.subdivision.ifEmpty { null },
    position = position
)

/** The copy entry, or null when the account removed the station. */
internal fun SyncCopyEntity.toSyncItem(): SyncItem? {
    if (removed) return null
    val station = SyncJson.stationFromData(data) ?: return null
    return SyncItem(id, station, position, addedAt ?: 0L)
}

internal fun copyEntity(id: String, item: SyncItem?) =
    if (item == null) SyncCopyEntity(STATION_KIND, id, data = "", position = "", addedAt = null, removed = true)
    else SyncCopyEntity(STATION_KIND, id, SyncJson.data(item.station), item.position, item.addedAt, removed = false)

/** Null if the stored details can't be read. */
internal fun SyncConflictEntity.toOpenConflict(): OpenConflict? =
    if (removed) SyncJson.stationFromData(data)?.let { OpenConflict.Removed(it) }
    else {
        val names = fields.split(',')
        OpenConflict.Details(StationField.entries.filterTo(LinkedHashSet()) { it.wireName in names })
    }

internal fun conflictEntity(id: String, conflict: OpenConflict) = when (conflict) {
    is OpenConflict.Details ->
        SyncConflictEntity(id, removed = false, fields = conflict.fields.joinToString(",") { it.wireName }, data = "")
    is OpenConflict.Removed -> SyncConflictEntity(id, removed = true, fields = "", data = SyncJson.data(conflict.before))
}
