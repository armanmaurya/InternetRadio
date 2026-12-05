package com.armanmaurya.internetradio.domain.repository

import com.armanmaurya.internetradio.domain.model.CarBackgroundStyle
import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.CarOrientation
import kotlinx.coroutines.flow.Flow

interface CarModeRepository {
    val settings: Flow<CarModeSettings>
    suspend fun setEnabled(enabled: Boolean)
    /** Stores [grid] for a screen that is [portrait], or for one that is landscape. */
    suspend fun setGrid(portrait: Boolean, grid: CarGrid)
    suspend fun setOrientation(orientation: CarOrientation)
    suspend fun setStationBannerEnabled(enabled: Boolean)
    suspend fun setBackground(style: CarBackgroundStyle)
    /** Stores [path] as the picture and switches the background to it. */
    suspend fun setBackgroundImage(path: String)
}
