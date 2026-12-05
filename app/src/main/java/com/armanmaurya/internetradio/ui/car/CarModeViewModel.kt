package com.armanmaurya.internetradio.ui.car

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.model.CarBackgroundStyle
import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.CarOrientation
import com.armanmaurya.internetradio.domain.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.repository.CarModeRepository
import com.armanmaurya.internetradio.domain.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class CarModeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val carModeRepository: CarModeRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    /** Null until the stored settings have loaded. */
    val settings: StateFlow<CarModeSettings?> = carModeRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The library in preset order: null while loading. Presets stay where they are, like the
     * buttons on a car radio, so sorting by when stations were last played (which moves a station
     * the moment it plays) uses the custom order instead.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val presets: StateFlow<List<RadioStation>?> = settingsRepository.appPreferencesFlow
        .map { presetOrder(it.librarySortOption) }
        .distinctUntilChanged()
        .flatMapLatest { order ->
            when (order) {
                LibrarySortOption.NAME_A_Z -> libraryRepository.getStationsByName()
                LibrarySortOption.NAME_Z_A -> libraryRepository.getStationsByNameDescending()
                LibrarySortOption.RECENTLY_ADDED -> libraryRepository.getAllStations()
                LibrarySortOption.OLDEST_ADDED -> libraryRepository.getStationsByOldestAdded()
                else -> libraryRepository.getStationsByCustomOrder()
            } as Flow<List<RadioStation>?>
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _backgroundImageFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Fires when a picked picture couldn't be read. */
    val backgroundImageFailed: SharedFlow<Unit> = _backgroundImageFailed.asSharedFlow()

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { carModeRepository.setEnabled(enabled) }
    }

    fun setGrid(portrait: Boolean, grid: CarGrid) {
        viewModelScope.launch { carModeRepository.setGrid(portrait, grid) }
    }

    fun setOrientation(orientation: CarOrientation) {
        viewModelScope.launch { carModeRepository.setOrientation(orientation) }
    }

    fun setStationBannerEnabled(enabled: Boolean) {
        viewModelScope.launch { carModeRepository.setStationBannerEnabled(enabled) }
    }

    fun setBackground(style: CarBackgroundStyle) {
        viewModelScope.launch { carModeRepository.setBackground(style) }
    }

    /**
     * Copies the picked picture into the app's storage, so it keeps working after the original is
     * moved or deleted, and makes it the background.
     */
    fun setBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val previous = settings.value?.backgroundImage
            val copy = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, BACKGROUND_DIR).apply { mkdirs() }
                    // A new name each time, so the image cache doesn't show the old picture.
                    val file = File(dir, "background_${System.currentTimeMillis()}")
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    file
                }.getOrNull()
            }
            if (copy == null) {
                _backgroundImageFailed.tryEmit(Unit)
                return@launch
            }
            carModeRepository.setBackgroundImage(copy.absolutePath)
            if (previous != null && previous != copy.absolutePath) {
                withContext(Dispatchers.IO) { runCatching { File(previous).delete() } }
            }
        }
    }

    /**
     * Stores [ordered] (the whole library, in its new preset order) as the library's custom order.
     * Presets sorted by name or date can't be moved, so the library switches to the custom order,
     * which starts out as the order on screen.
     */
    fun savePresetOrder(ordered: List<RadioStation>) {
        viewModelScope.launch {
            val positions = ordered.withIndex().associate { (index, station) -> station.stationUuid to index }
            val updated = libraryRepository.getAllStationEntities().mapNotNull { entity ->
                positions[entity.stationUuid]?.let { entity.copy(orderIndex = it) }
            }
            libraryRepository.updateStations(updated)
            val sort = settingsRepository.appPreferencesFlow.first().librarySortOption
            if (presetOrder(sort) != LibrarySortOption.CUSTOM) {
                settingsRepository.setLibrarySortOption(LibrarySortOption.CUSTOM)
            }
        }
    }

    companion object {
        private const val BACKGROUND_DIR = "car_background"

        /**
         * [stations] with the station [uuid] taken out and put in at [toIndex], the others
         * shifting along to make room. Unchanged if [uuid] isn't there.
         */
        fun movePreset(stations: List<RadioStation>, uuid: String, toIndex: Int): List<RadioStation> {
            val from = stations.indexOfFirst { it.stationUuid == uuid }
            if (from < 0) return stations
            return stations.toMutableList().apply {
                add(toIndex.coerceIn(0, lastIndex), removeAt(from))
            }
        }

        /** The order presets follow for the library's [sort]. */
        fun presetOrder(sort: LibrarySortOption): LibrarySortOption = when (sort) {
            LibrarySortOption.RECENTLY_PLAYED,
            LibrarySortOption.LEAST_RECENTLY_PLAYED -> LibrarySortOption.CUSTOM
            else -> sort
        }
    }
}
