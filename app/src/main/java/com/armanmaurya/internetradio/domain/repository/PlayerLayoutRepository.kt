package com.armanmaurya.internetradio.domain.repository

import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.PlayerLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import kotlinx.coroutines.flow.Flow

interface PlayerLayoutRepository {
    fun observeStationLayouts(): Flow<PlayerLayouts<StationWidgetType>>
    fun observeRecordingLayouts(): Flow<PlayerLayouts<RecordingWidgetType>>

    /**
     * Saves an edit made in [orientation] to the selected custom layout. If a built-in one is
     * selected, creates and selects a custom layout, whose other orientation is a copy of the
     * built-in. Returns the custom layout's id, or null if the edit left a built-in unchanged.
     */
    suspend fun <T : Enum<T>> saveEdit(
        builtins: BuiltinLayouts<T>,
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>,
        spec: GridSpec
    ): String?

    /** Selects a custom layout or a built-in preset for both orientations; null is Default. */
    suspend fun selectLayout(mode: PlayerLayoutMode, layoutId: String?)

    /** Returns false, changing nothing, if the name is blank or already in use. */
    suspend fun renameLayout(layoutId: String, newName: String): Boolean

    /**
     * Creates and selects a custom layout with one empty page in each orientation. [spec] is the
     * current grid, in [orientation]. Returns its id.
     */
    suspend fun createBlankLayout(
        mode: PlayerLayoutMode,
        name: String,
        orientation: PlayerOrientation,
        spec: GridSpec
    ): String

    /** Copies a built-in, null being Default, to a new custom layout and selects it. */
    suspend fun <T : Enum<T>> duplicateBuiltin(
        builtins: BuiltinLayouts<T>,
        presetId: String?,
        copyName: String,
        orientation: PlayerOrientation,
        spec: GridSpec
    ): String
    suspend fun duplicateLayout(layoutId: String, copyName: String): String?
    suspend fun deleteLayout(layoutId: String)

    /** Exports the custom layouts with these ids, or all of them for null. */
    suspend fun exportLayoutsJson(layoutIds: Set<String>? = null): String
    suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult>
}
