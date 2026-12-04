package com.armanmaurya.internetradio.domain.repository

import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import kotlinx.coroutines.flow.Flow

interface PlayerLayoutRepository {
    fun observeStationLayouts(): Flow<List<SavedPlayerLayout<StationWidgetType>>>
    fun observeRecordingLayouts(): Flow<List<SavedPlayerLayout<RecordingWidgetType>>>

    suspend fun saveStationLayout(
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<StationWidgetType>,
        authoredSpec: GridSpec,
        defaultName: String
    ): String

    suspend fun saveRecordingLayout(
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<RecordingWidgetType>,
        authoredSpec: GridSpec,
        defaultName: String
    ): String

    suspend fun createStationLayout(
        orientation: PlayerOrientation,
        name: String,
        layout: PlayerGridLayout<StationWidgetType>,
        authoredSpec: GridSpec,
        activate: Boolean = true,
        id: String? = null
    ): String

    suspend fun createRecordingLayout(
        orientation: PlayerOrientation,
        name: String,
        layout: PlayerGridLayout<RecordingWidgetType>,
        authoredSpec: GridSpec,
        activate: Boolean = true,
        id: String? = null
    ): String

    suspend fun selectLayout(
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layoutId: String?
    )

    suspend fun renameLayout(layoutId: String, newName: String)
    suspend fun duplicateLayout(layoutId: String, copyName: String): String?
    suspend fun deleteLayout(layoutId: String)

    suspend fun exportLayoutsJson(layoutIds: Set<String>? = null): String
    suspend fun <T : Enum<T>> exportTransientLayoutJson(
        name: String,
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>
    ): String
    suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult>
}
