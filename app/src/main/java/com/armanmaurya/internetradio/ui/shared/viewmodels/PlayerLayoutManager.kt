package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayouts
import com.armanmaurya.internetradio.domain.repository.PlayerLayoutRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Shared coordinator for the saved player grid layouts across Station and Recording ViewModels.
 */
class PlayerLayoutManager<T : Enum<T>>(
    private val scope: CoroutineScope,
    private val repository: PlayerLayoutRepository,
    layoutsFlow: Flow<PlayerLayouts<T>>,
    val builtins: BuiltinLayouts<T>
) {
    val layouts: StateFlow<PlayerLayouts<T>> =
        layoutsFlow.stateIn(scope, SharingStarted.Eagerly, PlayerLayouts())

    fun updateGridLayout(orientation: PlayerOrientation, layout: PlayerGridLayout<T>, authoredSpec: GridSpec) {
        scope.launch { repository.saveEdit(builtins, orientation, layout, authoredSpec) }
    }

    /** Selects a custom layout or a built-in preset for both orientations; null is Default. */
    fun selectLayout(layoutId: String?) {
        scope.launch { repository.selectLayout(builtins.mode, layoutId) }
    }

    /** Copies a custom or built-in layout; null is Default. [spec] is the current grid. */
    fun duplicateLayout(layoutId: String?, copyName: String, orientation: PlayerOrientation, spec: GridSpec) {
        scope.launch {
            if (layoutId == null || PlayerGridPresets.isPresetId(layoutId)) {
                repository.duplicateBuiltin(builtins, layoutId, copyName, orientation, spec)
            } else {
                repository.duplicateLayout(layoutId, copyName)
            }
        }
    }

    /** Creates and selects a layout with one empty page in each orientation. */
    fun createBlankLayout(name: String, orientation: PlayerOrientation, spec: GridSpec) {
        scope.launch { repository.createBlankLayout(builtins.mode, name, orientation, spec) }
    }

    fun renameLayout(layoutId: String, newName: String) {
        scope.launch { repository.renameLayout(layoutId, newName) }
    }

    fun deleteLayout(layoutId: String) {
        scope.launch { repository.deleteLayout(layoutId) }
    }

    /** Exports one layout, or for null all of them, from both players. */
    suspend fun exportLayoutsJson(layoutId: String?): String =
        repository.exportLayoutsJson(layoutId?.let(::setOf))

    suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult> =
        repository.importLayoutsJson(json)
}
