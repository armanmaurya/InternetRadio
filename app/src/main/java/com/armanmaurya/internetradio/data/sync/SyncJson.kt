package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncRegion
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import com.armanmaurya.internetradio.domain.sync.model.SyncTrack
import com.armanmaurya.internetradio.domain.sync.model.TrackChange
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.time.Instant
import java.time.OffsetDateTime

/** The server's JSON for sync. Requests are built by hand so that every field is always written. */
object SyncJson {
    // Nulls are written: geo_lat and geo_long are null for most stations.
    private val gson: Gson = GsonBuilder().serializeNulls().create()

    fun station(station: SyncStation): JsonObject = JsonObject().apply {
        addProperty("name", station.name)
        add("stream", stream(station.stream))
        addProperty("homepage", station.homepage)
        addProperty("favicon", station.favicon)
        add("tags", strings(station.tags))
        add("language_codes", strings(station.languageCodes))
        add("region", region(station.region))
        add("geo_lat", gson.toJsonTree(station.geoLat))
        add("geo_long", gson.toJsonTree(station.geoLong))
        addProperty("is_custom", station.isCustom)
    }

    private fun track(track: SyncTrack) = JsonObject().apply {
        addProperty("station_id", track.stationId)
        addProperty("title", track.title)
        addProperty("raw_title", track.rawTitle)
        addProperty("artist", track.artist)
        addProperty("cover_url", track.coverUrl)
    }

    private fun stream(stream: SyncStream) = JsonObject().apply {
        addProperty("url", stream.url)
        addProperty("url_resolved", stream.urlResolved)
        addProperty("codec", stream.codec)
        addProperty("bitrate", stream.bitrate)
    }

    private fun region(region: SyncRegion) = JsonObject().apply {
        addProperty("country_code", region.countryCode)
        addProperty("subdivision", region.subdivision)
    }

    private fun strings(list: List<String>) = JsonArray().apply { list.forEach(::add) }

    @Suppress("UNCHECKED_CAST")
    private fun field(field: StationField, value: Any): JsonElement = when (field) {
        StationField.STREAM -> stream(value as SyncStream)
        StationField.REGION -> region(value as SyncRegion)
        StationField.TAGS, StationField.LANGUAGE_CODES -> strings(value as List<String>)
        StationField.NAME, StationField.HOMEPAGE, StationField.FAVICON -> gson.toJsonTree(value as String)
    }

    fun change(change: SyncChange): JsonObject = JsonObject().apply {
        addProperty("id", change.id)
        when (change) {
            is SyncChange.Add -> {
                addProperty("op", "add")
                add("station", station(change.item.station))
                addProperty("position", change.item.position)
                addProperty("added_at", Instant.ofEpochMilli(change.item.addedAt).toString())
            }
            is SyncChange.Edit -> {
                addProperty("op", "edit")
                add("fields", JsonObject().apply {
                    change.fields.forEach { edit ->
                        add(edit.field.wireName, JsonObject().apply {
                            add("from", field(edit.field, edit.from))
                            add("to", field(edit.field, edit.to))
                        })
                    }
                })
            }
            is SyncChange.Move -> {
                addProperty("op", "move")
                addProperty("from", change.from)
                addProperty("to", change.to)
            }
            is SyncChange.Remove -> addProperty("op", "remove")
            is TrackChange.Star -> {
                addProperty("op", "star")
                addProperty("starred_at", Instant.ofEpochMilli(change.item.starredAt).toString())
                add("track", track(change.item.track))
            }
            is TrackChange.Edit -> {
                addProperty("op", "edit_track")
                add("track", JsonObject().apply {
                    addProperty("title", change.title)
                    addProperty("artist", change.artist)
                    addProperty("cover_url", change.coverUrl)
                })
            }
            is TrackChange.Unstar -> addProperty("op", "unstar")
        }
    }

    /** Bytes a change adds to a request, used to keep requests under the server's size limit. */
    fun size(change: SyncChange): Int = gson.toJson(change(change)).toByteArray().size + 1

    fun request(since: Long, batch: Long, changes: List<SyncChange>): String = gson.toJson(
        JsonObject().apply {
            addProperty("since", since)
            addProperty("batch", batch)
            add("changes", JsonArray().apply { changes.forEach { add(change(it)) } })
        }
    )

    /** A stored request with another batch number, for a request left unanswered in an earlier login. */
    fun renumber(request: String, batch: Long): String {
        val json = gson.fromJson(request, JsonObject::class.java)
        json.addProperty("batch", batch)
        return gson.toJson(json)
    }

    fun batchOf(request: String): Long = gson.fromJson(request, JsonObject::class.java).get("batch").asLong

    fun sinceOf(request: String): Long = gson.fromJson(request, JsonObject::class.java).get("since").asLong

    /** The changes of a stored request, read back for merging its answer. */
    fun changesOf(request: String): List<SyncChange> =
        gson.fromJson(request, JsonObject::class.java).getAsJsonArray("changes").map { readChange(it.asJsonObject) }

    private fun readChange(json: JsonObject): SyncChange {
        val id = json.get("id").asString
        return when (val op = json.get("op").asString) {
            "add" -> SyncChange.Add(
                SyncItem(
                    id,
                    stationFrom(json.getAsJsonObject("station")),
                    json.get("position").asString,
                    OffsetDateTime.parse(json.get("added_at").asString).toInstant().toEpochMilli()
                )
            )
            "edit" -> SyncChange.Edit(id, json.getAsJsonObject("fields").entrySet().map { (name, value) ->
                val field = StationField.entries.first { it.wireName == name }
                val fromTo = value.asJsonObject
                FieldEdit(
                    field, readField(field, fromTo.get("from")), readField(field, fromTo.get("to"))
                )
            })
            "move" -> SyncChange.Move(id, json.get("from").asString, json.get("to").asString)
            "remove" -> SyncChange.Remove(id)
            "star" -> TrackChange.Star(
                SavedTrack(
                    id,
                    trackFrom(json.get("track")),
                    OffsetDateTime.parse(json.get("starred_at").asString).toInstant().toEpochMilli()
                )
            )
            "edit_track" -> trackFrom(json.get("track")).let { TrackChange.Edit(id, it.title, it.artist, it.coverUrl) }
            "unstar" -> TrackChange.Unstar(id)
            else -> error("Unknown change $op")
        }
    }

    private fun readField(field: StationField, json: JsonElement): Any {
        val station = stationFrom(JsonObject().apply { add(field.wireName, json) })
        return field.get(station)
    }

    private fun stationFrom(json: JsonObject): SyncStation = gson.fromJson(json, StationDto::class.java).toDomain()

    fun stationFromData(data: String): SyncStation? =
        runCatching { gson.fromJson(data, StationDto::class.java)?.toDomain() }.getOrNull()

    fun data(station: SyncStation): String = gson.toJson(station(station))

    private fun trackFrom(json: JsonElement): SyncTrack = gson.fromJson(json, TrackDto::class.java).toDomain()

    fun trackFromData(data: String): SyncTrack? =
        runCatching { gson.fromJson(data, TrackDto::class.java)?.toDomain() }.getOrNull()

    fun data(track: SyncTrack): String = gson.toJson(track(track))

    /** Reads an answer, or null if it is not one the app can trust. */
    fun response(dto: SyncResponseDto): SyncResponse? {
        val version = dto.version ?: return null
        val stations = dto.stations.orEmpty().map { entry ->
            SyncItem(
                id = entry.id?.lowercase() ?: return null,
                station = entry.station?.toDomain() ?: return null,
                position = entry.position ?: return null,
                addedAt = entry.addedAt?.let(::parseTime) ?: return null
            )
        }
        val refused = dto.refused.orEmpty().map {
            SyncRefusal(it.index ?: return null, it.id?.lowercase().orEmpty(), it.reason.orEmpty())
        }
        val tracks = dto.tracks.orEmpty().map { entry ->
            SavedTrack(
                id = entry.id?.lowercase() ?: return null,
                track = entry.track?.takeIf { it.stationId != null && it.title != null }?.toDomain() ?: return null,
                starredAt = entry.starredAt?.let(::parseTime) ?: return null
            )
        }
        return SyncResponse(
            version = version,
            full = dto.full == true,
            stations = stations,
            removed = dto.removed.orEmpty().map { it.lowercase() },
            refused = refused,
            tracks = tracks,
            removedTracks = dto.removedTracks.orEmpty().map { it.lowercase() }
        )
    }

    private fun parseTime(text: String): Long? =
        runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
}

internal fun TrackDto.toDomain() = SyncTrack(
    stationId = stationId.orEmpty().lowercase(),
    title = title.orEmpty(),
    rawTitle = rawTitle.orEmpty(),
    artist = artist.orEmpty(),
    coverUrl = coverUrl.orEmpty()
)

/** Missing text and lists read as empty, as the server never stores them as null. */
internal fun StationDto.toDomain(): SyncStation = SyncStation(
    name = name ?: "",
    stream = SyncStream(
        url = stream?.url.orEmpty(),
        urlResolved = stream?.urlResolved.orEmpty(),
        codec = stream?.codec.orEmpty(),
        bitrate = stream?.bitrate ?: 0
    ),
    homepage = homepage.orEmpty(),
    favicon = favicon.orEmpty(),
    tags = tags.orEmpty(),
    languageCodes = languageCodes.orEmpty(),
    region = SyncRegion(region?.countryCode.orEmpty(), region?.subdivision.orEmpty()),
    geoLat = geoLat,
    geoLong = geoLong,
    isCustom = isCustom ?: false
)
