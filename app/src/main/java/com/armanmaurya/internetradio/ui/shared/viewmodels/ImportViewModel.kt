package com.armanmaurya.internetradio.ui.shared.viewmodels

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.data.backup.BackupStarredTrack
import com.armanmaurya.internetradio.data.backup.BackupStation
import com.armanmaurya.internetradio.data.backup.BackupTrack
import com.armanmaurya.internetradio.data.backup.LibraryBackup
import com.armanmaurya.internetradio.data.backup.toStarredTrackEntity
import com.armanmaurya.internetradio.data.backup.toTrackHistoryEntity
import com.armanmaurya.internetradio.data.backup.parser.CompositeStationFileParser
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.toRadioStation
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.domain.repository.TransactionRunner
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

private const val TAG = "ImportViewModel"

/** The parts of a backed-up station that can be imported separately. */
enum class ImportPart { STATION, HISTORY, STARRED }

/** Whether an existing station in the library should be smart-merged or strictly replaced. */
enum class StationUpdateMode { UPDATE, REPLACE }

/** The fields that can be toggled individually when updating or replacing an existing station. */
enum class StationDiffField {
    NAME,
    URL,
    TAGS,
    FAVICON,
    HOMEPAGE,
    COUNTRY,
    LANGUAGE,
    AUDIO
}

/** Differences between an existing library station and the incoming file version. */
data class StationFieldDiff(
    val nameDiffers: Boolean = false,
    val oldName: String = "",
    val newName: String = "",
    val updateName: Boolean = true,

    val urlDiffers: Boolean = false,
    val oldUrl: String = "",
    val newUrl: String = "",
    val updateUrl: Boolean = true,

    val tagsDiffer: Boolean = false,
    val oldTags: List<String> = emptyList(),
    val newTags: List<String> = emptyList(),
    val updateTags: Boolean = true,

    val faviconDiffers: Boolean = false,
    val oldFavicon: String = "",
    val newFavicon: String = "",
    val updateFavicon: Boolean = true,

    val homepageDiffers: Boolean = false,
    val oldHomepage: String = "",
    val newHomepage: String = "",
    val updateHomepage: Boolean = true,

    val countryDiffers: Boolean = false,
    val oldCountryCode: String = "",
    val newCountryCode: String = "",
    val updateCountry: Boolean = true,

    val languageDiffers: Boolean = false,
    val oldLanguageCodes: List<String> = emptyList(),
    val newLanguageCodes: List<String> = emptyList(),
    val updateLanguage: Boolean = true,

    val audioDiffers: Boolean = false,
    val oldCodec: String = "",
    val newCodec: String = "",
    val oldBitrate: Int = 0,
    val newBitrate: Int = 0,
    val updateAudio: Boolean = true
) {
    val hasAnyDiff: Boolean
        get() = nameDiffers || urlDiffers || tagsDiffer || faviconDiffers ||
                homepageDiffers || countryDiffers || languageDiffers || audioDiffers
}

/** Import and export lists with more stations than this get a search field, on phone and TV. */
const val STATION_SEARCH_THRESHOLD = 20

/** A station whose parts can be chosen separately, on the import and export screens. */
interface StationParts {
    val station: RadioStation
    val playCount: Int
    val starredCount: Int
    val selected: Set<ImportPart>

    /** Parts there is something to bring along for: the station, plus history and stars if it has any. */
    val availableParts: List<ImportPart>

    fun canChoose(part: ImportPart): Boolean

    val stationUuid: String get() = station.stationUuid
    val name: String get() = station.name

    val state: ToggleableState
        get() = when {
            selected.isEmpty() -> ToggleableState.Off
            selected.containsAll(availableParts) -> ToggleableState.On
            else -> ToggleableState.Indeterminate
        }
}

internal fun availableParts(playCount: Int, starredCount: Int): List<ImportPart> = buildList {
    add(ImportPart.STATION)
    if (playCount > 0) add(ImportPart.HISTORY)
    if (starredCount > 0) add(ImportPart.STARRED)
}

/** One station from the picked file(s), as shown on the import screen. */
data class ImportStationItem(
    /** The station as it is in the file, for showing it with the usual station card. */
    override val station: RadioStation,
    val isInLibrary: Boolean,
    override val playCount: Int,
    override val starredCount: Int,
    /** Plays this station would have after merging the file's history with the local one. */
    val playsAfterImport: Int,
    override val selected: Set<ImportPart>,
    val updateMode: StationUpdateMode = StationUpdateMode.UPDATE,
    val fieldDiff: StationFieldDiff = StationFieldDiff(),
    val isDetailsExpanded: Boolean = false
) : StationParts {
    /** Parts the file actually has for this station. */
    override val availableParts: List<ImportPart> = availableParts(playCount, starredCount)

    /**
     * History and stars of a station that isn't in the library would be saved where nothing shows
     * them, so for a new station they can only be chosen together with the station itself.
     */
    override fun canChoose(part: ImportPart): Boolean =
        part in availableParts && (isInLibrary || part == ImportPart.STATION || ImportPart.STATION in selected)
}

sealed interface ImportUiState {
    /** Nothing picked, or the import finished or was cancelled. */
    data object Idle : ImportUiState

    data object Loading : ImportUiState

    data class Review(
        val newStations: List<ImportStationItem>,
        val existingStations: List<ImportStationItem>,
        val failedFiles: Int,
        val historyLimit: Int,
        val keepAllPlays: Boolean = false,
        val isImporting: Boolean = false
    ) : ImportUiState {
        val stations: List<ImportStationItem> get() = newStations + existingStations
        val selectedCount: Int get() = stations.count { it.selected.isNotEmpty() }
        val hasHistory: Boolean get() = stations.any { it.playCount > 0 }
        val hasStarred: Boolean get() = stations.any { it.starredCount > 0 }

        /** Highest play count a station would reach with the chosen history; 0 if none chosen. */
        val playsNeeded: Int
            get() = stations.filter { ImportPart.HISTORY in it.selected }.maxOfOrNull { it.playsAfterImport } ?: 0

        /** True when the chosen history doesn't fit the user's history limit. */
        val exceedsHistoryLimit: Boolean get() = playsNeeded > historyLimit

        /** Whether [part] is chosen for every, some or none of the stations it can be chosen for. */
        fun partState(part: ImportPart): ToggleableState {
            val withPart = stations.filter { it.canChoose(part) }
            if (withPart.isEmpty()) return ToggleableState.Off
            val chosen = withPart.count { part in it.selected }
            return when (chosen) {
                0 -> ToggleableState.Off
                withPart.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
        }

        fun sectionState(existing: Boolean): ToggleableState {
            val section = if (existing) existingStations else newStations
            return when {
                section.all { it.state == ToggleableState.On } -> ToggleableState.On
                section.all { it.state == ToggleableState.Off } -> ToggleableState.Off
                else -> ToggleableState.Indeterminate
            }
        }
    }
}

sealed interface ImportEvent {
    /** The import was saved: [added] new stations, [updated] stations already in the library. */
    data class Finished(val added: Int, val updated: Int, val failedFiles: Int) : ImportEvent

    /** None of the picked files had a usable station; nothing was saved. */
    data class NothingToImport(val failedFiles: Int) : ImportEvent

    /** Saving failed; nothing was changed. */
    data object Failed : ImportEvent
}

/** The message shown once the import screen has closed after [this] result. */
fun ImportEvent.message(context: Context): String = when (this) {
    is ImportEvent.NothingToImport ->
        if (failedFiles > 0) context.resources.getQuantityString(R.plurals.settings_imported_failed, failedFiles, failedFiles)
        else context.getString(R.string.import_no_stations)
    ImportEvent.Failed -> context.getString(R.string.import_failed)
    is ImportEvent.Finished -> buildList {
        if (added > 0) add(context.getString(R.string.settings_imported, added))
        if (updated > 0) add(context.getString(R.string.settings_imported_updated, updated))
        if (failedFiles > 0) add(context.resources.getQuantityString(R.plurals.settings_imported_failed, failedFiles, failedFiles))
        if (isEmpty()) add(context.getString(R.string.settings_imported_empty))
    }.joinToString(", ")
}

/**
 * Drives the import review: reads the picked backup files, lets the user choose per station what
 * to bring in (station details, track history, starred tracks), then saves only that.
 */
@HiltViewModel
class ImportViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val trackHistoryRepository: TrackHistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val transactionRunner: TransactionRunner,
    @ApplicationContext private val context: Context,
    private val stationFileParser: CompositeStationFileParser = CompositeStationFileParser()
) : ViewModel() {

    private val _uiState = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    /**
     * How the last load or import ended, for Settings to show once the import screen has closed
     * (the import screen itself closes as soon as the state is back to [ImportUiState.Idle]).
     */
    private val _result = MutableStateFlow<ImportEvent?>(null)
    val result: StateFlow<ImportEvent?> = _result.asStateFlow()

    /** What each station brings, by uuid, kept while the review is open. */
    private var parsed: Map<String, ParsedStation> = emptyMap()
    private var loadJob: Job? = null

    private class ParsedStation(
        val fileOrder: Int,
        val station: BackupStation,
        val tracks: List<BackupTrack>,
        val starred: List<BackupStarredTrack>
    )

    fun load(uris: List<Uri>) {
        loadJob?.cancel()
        _uiState.value = ImportUiState.Loading
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            var failedFiles = 0
            val stations = mutableListOf<BackupStation>()
            for (uri in uris) {
                val fileStations = try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stationFileParser.parse(stream)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Could not read import file $uri", e)
                    null
                }
                if (fileStations == null) {
                    failedFiles++
                } else {
                    stations += fileStations.filter { it.isUsable() }
                }
            }

            if (stations.isEmpty()) {
                _result.value = ImportEvent.NothingToImport(failedFiles)
                _uiState.value = ImportUiState.Idle
                return@launch
            }

            try {
                showReview(stations, failedFiles)
            } catch (e: Exception) {
                Log.e(TAG, "Could not prepare import", e)
                _result.value = ImportEvent.NothingToImport(uris.size)
                _uiState.value = ImportUiState.Idle
            }
        }
    }

    /** Ticks or unticks every part of a station. */
    fun toggleStation(stationUuid: String) = updateStations { item ->
        if (item.stationUuid != stationUuid) item
        else item.copy(selected = if (item.state == ToggleableState.On) emptySet() else item.availableParts.toSet())
    }

    fun setPart(stationUuid: String, part: ImportPart, checked: Boolean) = updateStations { item ->
        when {
            item.stationUuid != stationUuid || !item.canChoose(part) -> item
            checked -> item.copy(selected = item.selected + part)
            // Leaving out a new station leaves out its history and stars too.
            part == ImportPart.STATION && !item.isInLibrary -> item.copy(selected = emptySet())
            else -> item.copy(selected = item.selected - part)
        }
    }

    /** Selects or deselects Update vs Replace for an existing station. */
    fun setStationUpdateMode(stationUuid: String, mode: StationUpdateMode) = updateStations { item ->
        if (item.stationUuid != stationUuid) item
        else {
            val isCurrentlyInMode = ImportPart.STATION in item.selected && item.updateMode == mode
            if (isCurrentlyInMode) {
                // Tapping the currently selected option deselects it
                item.copy(selected = item.selected - ImportPart.STATION)
            } else {
                item.copy(
                    selected = item.selected + ImportPart.STATION,
                    updateMode = mode
                )
            }
        }
    }

    /** Toggles the expanded state of the field diff checklist for an existing station. */
    fun toggleStationDetails(stationUuid: String) = updateStations { item ->
        if (item.stationUuid != stationUuid) item
        else item.copy(isDetailsExpanded = !item.isDetailsExpanded)
    }

    /** Toggles whether a specific field should be updated for an existing station. */
    fun toggleStationField(stationUuid: String, field: StationDiffField) = updateStations { item ->
        if (item.stationUuid != stationUuid) item
        else {
            val diff = item.fieldDiff
            val newDiff = when (field) {
                StationDiffField.NAME -> diff.copy(updateName = !diff.updateName)
                StationDiffField.URL -> diff.copy(updateUrl = !diff.updateUrl)
                StationDiffField.TAGS -> diff.copy(updateTags = !diff.updateTags)
                StationDiffField.FAVICON -> diff.copy(updateFavicon = !diff.updateFavicon)
                StationDiffField.HOMEPAGE -> diff.copy(updateHomepage = !diff.updateHomepage)
                StationDiffField.COUNTRY -> diff.copy(updateCountry = !diff.updateCountry)
                StationDiffField.LANGUAGE -> diff.copy(updateLanguage = !diff.updateLanguage)
                StationDiffField.AUDIO -> diff.copy(updateAudio = !diff.updateAudio)
            }
            item.copy(fieldDiff = newDiff)
        }
    }

    /** Ticks or unticks every station in the "new" or "already in library" section. */
    fun toggleSection(existing: Boolean) {
        val review = _uiState.value as? ImportUiState.Review ?: return
        val selectAll = review.sectionState(existing) != ToggleableState.On
        updateStations { item ->
            if (item.isInLibrary != existing) item
            else item.copy(selected = if (selectAll) item.availableParts.toSet() else emptySet())
        }
    }

    /** Ticks or unticks [part] for every station that has it. */
    fun togglePartForAll(part: ImportPart) {
        val review = _uiState.value as? ImportUiState.Review ?: return
        val selectAll = review.partState(part) != ToggleableState.On
        updateStations { item ->
            when {
                !item.canChoose(part) -> item
                selectAll -> item.copy(selected = item.selected + part)
                else -> item.copy(selected = item.selected - part)
            }
        }
    }

    fun setKeepAllPlays(keep: Boolean) = _uiState.update { state ->
        if (state is ImportUiState.Review) state.copy(keepAllPlays = keep) else state
    }

    fun cancel() {
        loadJob?.cancel()
        parsed = emptyMap()
        _uiState.value = ImportUiState.Idle
    }

    fun import() {
        val review = _uiState.value as? ImportUiState.Review ?: return
        if (review.isImporting || review.selectedCount == 0) return
        _uiState.value = review.copy(isImporting = true)

        viewModelScope.launch(Dispatchers.IO) {
            val chosen = review.stations
                .filter { it.selected.isNotEmpty() && it.stationUuid in parsed }
                .sortedBy { parsed.getValue(it.stationUuid).fileOrder }
            val oldLimit = settingsRepository.appPreferencesFlow.first().trackHistoryLimit
            val raiseLimit = review.keepAllPlays && review.exceedsHistoryLimit

            try {
                // The import trims history to the limit, so raise it first; put back below on failure.
                if (raiseLimit) settingsRepository.setTrackHistoryLimit(review.playsNeeded)

                // One flag per chosen station: true if it was added, false if it was already there.
                val wasAdded = transactionRunner.run {
                    // New stations go after the user's own, in the file's order, the same
                    // as stations added from Browse.
                    chosen.map { item ->
                        val uuid = item.stationUuid
                        val source = parsed.getValue(uuid)
                        val existing = libraryRepository.getLibraryStation(uuid)
                        if (ImportPart.STATION in item.selected) {
                            val fromFile = source.station.toLibraryStation()
                            val station = when {
                                existing == null -> fromFile
                                item.updateMode == StationUpdateMode.UPDATE -> merge(existing, fromFile, item.fieldDiff)
                                else -> replace(existing, fromFile, item.fieldDiff, keepVolume = source.station.volumeLevel == null)
                            }
                            libraryRepository.import(station)
                        }
                        if (ImportPart.HISTORY in item.selected) {
                            trackHistoryRepository.importTracks(uuid, source.tracks.map { it.toTrackHistoryEntity(uuid) })
                        }
                        if (ImportPart.STARRED in item.selected) {
                            trackHistoryRepository.importStarredTracks(uuid, source.starred.map { it.toStarredTrackEntity(uuid) })
                        }
                        existing == null
                    }
                }

                val added = wasAdded.count { it }
                _result.value = ImportEvent.Finished(added, wasAdded.size - added, review.failedFiles)
            } catch (e: Exception) {
                Log.e(TAG, "Import failed, nothing was saved", e)
                if (raiseLimit) settingsRepository.setTrackHistoryLimit(oldLimit)
                _result.value = ImportEvent.Failed
            }

            parsed = emptyMap()
            _uiState.value = ImportUiState.Idle
        }
    }

    /** Called once Settings has shown the result message. */
    fun resultShown() {
        _result.value = null
    }

    /** Shows the review for stations already read from the picked files. */
    internal suspend fun showReview(stations: List<BackupStation>, failedFiles: Int = 0) {
        _uiState.value = buildReview(stations, failedFiles)
    }

    /** Fills [existing] in with what the file has, for the fields the user left on. */
    private fun merge(existing: LibraryStation, fromFile: LibraryStation, diff: StationFieldDiff): LibraryStation {
        val old = existing.details
        val new = fromFile.details
        return existing.copy(
            urlResolved = if (diff.updateUrl && fromFile.urlResolved.isNotBlank()) fromFile.urlResolved else existing.urlResolved,
            details = old.copy(
                name = if (diff.updateName && new.name.isNotBlank()) new.name else old.name,
                url = if (diff.updateUrl && new.url.isNotBlank()) new.url else old.url,
                favicon = if (diff.updateFavicon && new.favicon.isNotBlank()) new.favicon else old.favicon,
                tags = if (diff.updateTags) (old.tags + new.tags).map { it.lowercase() }.distinct() else old.tags,
                homepage = if (diff.updateHomepage && new.homepage.isNotBlank()) new.homepage else old.homepage,
                countryCode = if (diff.updateCountry && new.countryCode.isNotBlank()) new.countryCode else old.countryCode,
                languageCodes = if (diff.updateLanguage) (old.languageCodes + new.languageCodes).distinct() else old.languageCodes,
                codec = if (diff.updateAudio && new.codec.isNotBlank() && new.codec != "unknown") new.codec else old.codec,
                bitrate = if (diff.updateAudio && new.bitrate > 0) new.bitrate else old.bitrate
            )
        )
    }

    /** Takes the file's version, except for fields the user turned off and the user's own play data. */
    private fun replace(
        existing: LibraryStation,
        fromFile: LibraryStation,
        diff: StationFieldDiff,
        keepVolume: Boolean
    ): LibraryStation {
        val old = existing.details
        val new = fromFile.details
        return fromFile.copy(
            addedAt = existing.addedAt,
            lastPlayedAt = existing.lastPlayedAt,
            volumeLevel = if (keepVolume) existing.volumeLevel else fromFile.volumeLevel,
            details = new.copy(
                name = if (diff.nameDiffers && !diff.updateName) old.name else new.name,
                url = if (diff.urlDiffers && !diff.updateUrl) old.url else new.url,
                tags = if (diff.tagsDiffer && !diff.updateTags) old.tags else new.tags,
                favicon = if (diff.faviconDiffers && !diff.updateFavicon) old.favicon else new.favicon,
                homepage = if (diff.homepageDiffers && !diff.updateHomepage) old.homepage else new.homepage,
                countryCode = if (diff.countryDiffers && !diff.updateCountry) old.countryCode else new.countryCode,
                languageCodes = if (diff.languageDiffers && !diff.updateLanguage) old.languageCodes else new.languageCodes,
                codec = if (diff.audioDiffers && !diff.updateAudio) old.codec else new.codec,
                bitrate = if (diff.audioDiffers && !diff.updateAudio) old.bitrate else new.bitrate
            )
        )
    }

    private suspend fun buildReview(stations: List<BackupStation>, failedFiles: Int): ImportUiState.Review {
        // The same station can appear in several files: newest copy wins, history and stars are combined.
        val byUuid = stations.groupBy { it.stationUuid }.entries.withIndex().associate { (index, entry) ->
            val (uuid, copies) = entry
            uuid to ParsedStation(
                fileOrder = index,
                station = copies.last(),
                tracks = copies.flatMap { it.tracks.orEmpty() }.distinctBy { it.timestamp },
                starred = copies.flatMap { it.allStarredTracks() }
                    .distinctBy { it.trackTitle.trim().lowercase(Locale.ROOT) }
            )
        }
        parsed = byUuid

        val historyLimit = settingsRepository.appPreferencesFlow.first().trackHistoryLimit
        val items = byUuid.values.map { source ->
            val uuid = source.station.stationUuid
            val existing = libraryRepository.getLibraryStation(uuid)?.details
            val isInLibrary = existing != null
            val playsAfterImport = if (source.tracks.isEmpty()) 0 else {
                val local = trackHistoryRepository.getTrackTimestamps(uuid)
                (local + source.tracks.map { it.timestamp }).toSet().size
            }
            val fromFile = source.station.toLibraryStation()
            val incoming = fromFile.details
            val fieldDiff = if (existing != null) {
                val nameDiffers = incoming.name.isNotBlank() && incoming.name != existing.name
                val urlDiffers = incoming.url.isNotBlank() && incoming.url != existing.url
                val newTags = incoming.tags.filter { it.isNotBlank() && it !in existing.tags }
                val tagsDiffer = incoming.tags != existing.tags
                val faviconDiffers = incoming.favicon.isNotBlank() && incoming.favicon != existing.favicon
                val homepageDiffers = incoming.homepage.isNotBlank() && incoming.homepage != existing.homepage
                val countryDiffers = incoming.countryCode.isNotBlank() && incoming.countryCode != existing.countryCode
                val languageDiffers = incoming.languageCodes.isNotEmpty() && incoming.languageCodes != existing.languageCodes
                val newCodec = if (incoming.codec.isNotBlank() && incoming.codec != "unknown") incoming.codec else ""
                val audioDiffers = (newCodec.isNotBlank() && newCodec != existing.codec) || (incoming.bitrate > 0 && incoming.bitrate != existing.bitrate)
                StationFieldDiff(
                    nameDiffers = nameDiffers,
                    oldName = existing.name,
                    newName = incoming.name,
                    updateName = true,

                    urlDiffers = urlDiffers,
                    oldUrl = existing.url,
                    newUrl = incoming.url,
                    updateUrl = true,

                    tagsDiffer = tagsDiffer,
                    oldTags = existing.tags,
                    newTags = if (incoming.tags.isNotEmpty()) incoming.tags else emptyList(),
                    updateTags = true,

                    faviconDiffers = faviconDiffers,
                    oldFavicon = existing.favicon,
                    newFavicon = incoming.favicon,
                    updateFavicon = true,

                    homepageDiffers = homepageDiffers,
                    oldHomepage = existing.homepage,
                    newHomepage = incoming.homepage,
                    updateHomepage = true,

                    countryDiffers = countryDiffers,
                    oldCountryCode = existing.countryCode,
                    newCountryCode = incoming.countryCode,
                    updateCountry = true,

                    languageDiffers = languageDiffers,
                    oldLanguageCodes = existing.languageCodes,
                    newLanguageCodes = incoming.languageCodes,
                    updateLanguage = true,

                    audioDiffers = audioDiffers,
                    oldCodec = existing.codec,
                    newCodec = incoming.codec,
                    oldBitrate = existing.bitrate,
                    newBitrate = incoming.bitrate,
                    updateAudio = true
                )
            } else StationFieldDiff()

            val item = ImportStationItem(
                station = fromFile.toRadioStation(),
                isInLibrary = isInLibrary,
                playCount = source.tracks.size,
                starredCount = source.starred.size,
                playsAfterImport = playsAfterImport,
                selected = emptySet(),
                fieldDiff = fieldDiff
            )
            // New stations come in whole. For ones already in the library, history and stars are
            // merged by default, but the user's own station details are kept.
            item.copy(
                selected = if (isInLibrary) item.availableParts.toSet() - ImportPart.STATION
                else item.availableParts.toSet()
            )
        }.sortedBy { it.name.lowercase(Locale.ROOT) }

        return ImportUiState.Review(
            newStations = items.filterNot { it.isInLibrary },
            existingStations = items.filter { it.isInLibrary },
            failedFiles = failedFiles,
            historyLimit = historyLimit
        )
    }

    private fun updateStations(transform: (ImportStationItem) -> ImportStationItem) = _uiState.update { state ->
        if (state !is ImportUiState.Review || state.isImporting) state
        else state.copy(
            newStations = state.newStations.map(transform),
            existingStations = state.existingStations.map(transform)
        )
    }

    /** Gson can leave required fields null for hand-edited or damaged files. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    private fun BackupStation.isUsable(): Boolean =
        !(stationUuid as String?).isNullOrBlank() && !(name as String?).isNullOrBlank() && !(url as String?).isNullOrBlank()
}
