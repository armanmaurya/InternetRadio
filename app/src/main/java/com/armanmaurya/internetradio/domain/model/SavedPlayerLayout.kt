package com.armanmaurya.internetradio.domain.model

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation

enum class PlayerLayoutMode {
    STATION,
    RECORDING
}

/** A custom layout: a full arrangement for each orientation, each with its own canvas size. */
data class SavedPlayerLayout<T>(
    val id: String,
    val name: String,
    val mode: PlayerLayoutMode,
    val portrait: PlayerGridLayout<T>,
    val landscape: PlayerGridLayout<T>,
    val updatedAt: Long
) {
    fun layoutFor(orientation: PlayerOrientation): PlayerGridLayout<T> = when (orientation) {
        PlayerOrientation.PORTRAIT -> portrait
        PlayerOrientation.LANDSCAPE -> landscape
    }
}

/**
 * The custom layouts of one player, and which layout is selected for both orientations.
 * [selectedId] is null for Default, a built-in preset's id, or the id of one of [saved].
 */
data class PlayerLayouts<T>(
    val saved: List<SavedPlayerLayout<T>> = emptyList(),
    val selectedId: String? = null
)

data class PlayerLayoutImportResult(
    val importedCount: Int,
    val replacedCount: Int
) {
    val totalProcessed: Int get() = importedCount + replacedCount
}
