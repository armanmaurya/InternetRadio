package com.armanmaurya.internetradio.ui.shared.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import com.armanmaurya.internetradio.domain.library.model.toRadioStation
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import java.util.Locale

/** One detail of a station in two versions, as text. */
data class DetailVersions(val label: String, val old: String, val new: String)

/** What [field] is called, and what it says in [old] and in [new]. */
@Composable
fun detailVersions(field: StationField, old: SyncStation, new: SyncStation): DetailVersions {
    val none = stringResource(R.string.import_diff_none)
    fun versions(label: String, text: (SyncStation) -> String) =
        DetailVersions(label, text(old).ifBlank { none }, text(new).ifBlank { none })
    return when (field) {
        StationField.NAME -> versions(stringResource(R.string.import_field_station_name)) { it.name }
        StationField.HOMEPAGE -> versions(stringResource(R.string.import_field_homepage)) { it.homepage }
        StationField.FAVICON -> versions(stringResource(R.string.import_field_icon)) { it.favicon }
        StationField.TAGS -> versions(stringResource(R.string.import_field_tags)) { it.tags.joinToString() }
        StationField.LANGUAGE_CODES -> versions(stringResource(R.string.import_field_language)) { station ->
            station.languageCodes.joinToString { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }
        }
        StationField.REGION -> versions(stringResource(R.string.import_field_country)) { it.regionText() }
        StationField.STREAM -> {
            val sameUrl = old.stream.url == new.stream.url
            val sameAudio = old.stream.audioText() == new.stream.audioText()
            versions(stringResource(if (sameUrl) R.string.import_field_audio else R.string.import_field_stream_url)) {
                listOfNotNull(
                    it.stream.url.takeIf { !sameUrl },
                    it.stream.audioText().takeIf { text -> !sameAudio && text.isNotBlank() }
                ).joinToString(" · ")
            }
        }
    }
}

/** What goes with a station that another device removed: changes and songs that only this device has. */
@Composable
fun removedDetailTexts(conflict: SyncConflict.Removed): List<String> = buildList {
    add(stringResource(R.string.sync_review_unsent))
    for (field in conflict.unsent) {
        val versions = detailVersions(field, conflict.before, conflict.mine)
        add("${versions.label}: ${versions.old} → ${versions.new}")
    }
    if (conflict.songs > 0) add(pluralStringResource(R.plurals.sync_review_songs, conflict.songs, conflict.songs))
}

private fun SyncStation.regionText(): String {
    val country = Locale.Builder().runCatching { setRegion(region.countryCode).build().displayCountry }
        .getOrDefault("").ifBlank { region.countryCode }
    return listOf(country, region.subdivision).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun SyncStream.audioText(): String = listOfNotNull(
    codec.takeIf { it.isNotBlank() && it != "unknown" }?.uppercase(),
    "$bitrate kbps".takeIf { bitrate > 0 }
).joinToString(" ")

/** For showing and playing the station like any other. */
fun SyncStation.toRadioStation(id: String): RadioStation = LibraryStation(
    id = id,
    details = StationDetails(
        name = name,
        url = stream.url,
        homepage = homepage,
        favicon = favicon,
        tags = tags,
        countryCode = region.countryCode,
        subdivision = region.subdivision.ifEmpty { null },
        languageCodes = languageCodes,
        codec = stream.codec,
        bitrate = stream.bitrate
    ),
    urlResolved = stream.urlResolved,
    geoLat = geoLat,
    geoLong = geoLong,
    isCustom = isCustom
).toRadioStation()
