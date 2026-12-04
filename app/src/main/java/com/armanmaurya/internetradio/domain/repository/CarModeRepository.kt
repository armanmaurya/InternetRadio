package com.armanmaurya.internetradio.domain.repository

import com.armanmaurya.internetradio.domain.model.CarBackgroundStyle
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import kotlinx.coroutines.flow.Flow

interface CarModeRepository {
    val settings: Flow<CarModeSettings>
    suspend fun setEnabled(enabled: Boolean)
    suspend fun setGridRows(rows: Int)
    suspend fun setStationBannerEnabled(enabled: Boolean)
    suspend fun setBackground(style: CarBackgroundStyle)
    /** Stores [path] as the picture and switches the background to it. */
    suspend fun setBackgroundImage(path: String)
}
