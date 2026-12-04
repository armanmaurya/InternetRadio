package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.domain.repository.PlayerLayoutRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinLayoutPreset
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Shared coordinator for persisted multi-preset player grid layouts across Station and Recording ViewModels.
 */
class PlayerLayoutManager<T : Enum<T>>(
    val mode: PlayerLayoutMode,
    private val scope: CoroutineScope,
    private val repository: PlayerLayoutRepository,
    layoutsFlow: Flow<List<SavedPlayerLayout<T>>>,
    private val saveActive: suspend (PlayerOrientation, PlayerGridLayout<T>, GridSpec, String) -> String,
    private val createNew: suspend (PlayerOrientation, String, PlayerGridLayout<T>, GridSpec) -> String,
    val builtinPresets: List<BuiltinLayoutPreset<T>> = emptyList(),
    private val createWithId: (suspend (PlayerOrientation, String, String, PlayerGridLayout<T>, GridSpec) -> String)? = null
) {
    val savedLayoutsByOrientation: StateFlow<Map<PlayerOrientation, List<SavedPlayerLayout<T>>>> =
        layoutsFlow
            .map { list -> list.groupBy { it.orientation } }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val customGridLayouts: StateFlow<Map<PlayerOrientation, PlayerGridLayout<T>>> =
        savedLayoutsByOrientation
            .map { grouped ->
                grouped.mapNotNull { (orientation, list) ->
                    list.firstOrNull { it.isActive }?.let { orientation to it.layout }
                }.toMap()
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val activeLayoutIds: StateFlow<Map<PlayerOrientation, String?>> =
        savedLayoutsByOrientation
            .map { grouped ->
                grouped.mapValues { (_, list) -> list.firstOrNull { it.isActive }?.id }
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun updateGridLayout(
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>,
        authoredSpec: GridSpec,
        defaultName: String = "Custom"
    ) {
        scope.launch {
            saveActive(orientation, layout, authoredSpec, defaultName)
        }
    }

    fun resetGridLayout(orientation: PlayerOrientation) {
        scope.launch {
            repository.selectLayout(mode, orientation, null)
        }
    }

    fun selectLayout(orientation: PlayerOrientation, layoutId: String?) {
        scope.launch {
            repository.selectLayout(mode, orientation, layoutId)
        }
    }

    fun presetEntityId(orientation: PlayerOrientation, presetId: String): String =
        PlayerGridPresets.entityId(mode, orientation, presetId)

    fun applyPreset(
        orientation: PlayerOrientation,
        preset: BuiltinLayoutPreset<T>,
        name: String,
        spec: GridSpec,
        restoreOriginal: Boolean = false
    ) {
        val targetId = presetEntityId(orientation, preset.id)
        scope.launch {
            val existing = savedLayoutsByOrientation.value[orientation]
                ?.firstOrNull { it.id == targetId }
            if (existing != null && !restoreOriginal) {
                repository.selectLayout(mode, orientation, targetId)
            } else {
                val built = preset.build(spec)
                val creator = createWithId
                if (creator != null) {
                    creator(orientation, targetId, name, built, spec)
                } else {
                    createNew(orientation, name, built, spec)
                }
            }
        }
    }

    fun saveLayoutAs(
        orientation: PlayerOrientation,
        name: String,
        layout: PlayerGridLayout<T>,
        authoredSpec: GridSpec
    ) {
        scope.launch {
            createNew(orientation, name, layout, authoredSpec)
        }
    }

    fun duplicateLayout(layoutId: String, copyName: String) {
        scope.launch {
            repository.duplicateLayout(layoutId, copyName)
        }
    }

    fun renameLayout(layoutId: String, newName: String) {
        scope.launch {
            repository.renameLayout(layoutId, newName)
        }
    }

    fun deleteLayout(layoutId: String) {
        scope.launch {
            repository.deleteLayout(layoutId)
        }
    }

    suspend fun exportLayoutJson(
        orientation: PlayerOrientation,
        activeName: String,
        activeLayout: PlayerGridLayout<T>,
        layoutId: String?
    ): String {
        return if (layoutId != null) {
            repository.exportLayoutsJson(setOf(layoutId))
        } else {
            repository.exportTransientLayoutJson(
                name = activeName,
                mode = mode,
                orientation = orientation,
                layout = activeLayout
            )
        }
    }

    suspend fun exportAllLayoutsJson(): String = repository.exportLayoutsJson(null)

    suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult> =
        repository.importLayoutsJson(json)
}
