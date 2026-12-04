package com.armanmaurya.internetradio.domain.model

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation

enum class PlayerLayoutMode {
    STATION,
    RECORDING
}

data class SavedPlayerLayout<T>(
    val id: String,
    val name: String,
    val mode: PlayerLayoutMode,
    val orientation: PlayerOrientation,
    val isActive: Boolean,
    val layout: PlayerGridLayout<T>,
    val updatedAt: Long
)

data class PlayerLayoutImportResult(
    val importedCount: Int,
    val replacedCount: Int
) {
    val totalProcessed: Int get() = importedCount + replacedCount
}
