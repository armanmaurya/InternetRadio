package com.armanmaurya.internetradio.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.armanmaurya.internetradio.domain.model.CarBackgroundStyle
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.repository.CarModeRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// Kept apart from the main settings store so the car layout can be added or removed on its own.
private val Context.carModeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "car_mode",
    corruptionHandler = ReplaceFileCorruptionHandler(
        produceNewData = { emptyPreferences() }
    )
)

@Singleton
class CarModeRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : CarModeRepository {

    private object Keys {
        val ENABLED = booleanPreferencesKey("car_mode_enabled")
        val GRID_ROWS = intPreferencesKey("car_mode_grid_rows")
        val STATION_BANNER = booleanPreferencesKey("car_mode_station_banner")
        val BACKGROUND = stringPreferencesKey("car_mode_background")
        val BACKGROUND_IMAGE = stringPreferencesKey("car_mode_background_image")
    }

    override val settings: Flow<CarModeSettings> = context.carModeDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            CarModeSettings(
                enabled = prefs[Keys.ENABLED] ?: false,
                gridRows = CarModeSettings.clampRows(
                    prefs[Keys.GRID_ROWS] ?: CarModeSettings.DEFAULT_GRID_ROWS
                ),
                stationBannerEnabled = prefs[Keys.STATION_BANNER] ?: true,
                background = CarBackgroundStyle.entries.find { it.name == prefs[Keys.BACKGROUND] }
                    ?: CarBackgroundStyle.APP,
                backgroundImage = prefs[Keys.BACKGROUND_IMAGE]
            )
        }
        .distinctUntilChanged()

    override suspend fun setEnabled(enabled: Boolean) {
        context.carModeDataStore.edit { it[Keys.ENABLED] = enabled }
    }

    override suspend fun setGridRows(rows: Int) {
        context.carModeDataStore.edit { it[Keys.GRID_ROWS] = CarModeSettings.clampRows(rows) }
    }

    override suspend fun setStationBannerEnabled(enabled: Boolean) {
        context.carModeDataStore.edit { it[Keys.STATION_BANNER] = enabled }
    }

    override suspend fun setBackground(style: CarBackgroundStyle) {
        context.carModeDataStore.edit { it[Keys.BACKGROUND] = style.name }
    }

    override suspend fun setBackgroundImage(path: String) {
        context.carModeDataStore.edit {
            it[Keys.BACKGROUND_IMAGE] = path
            it[Keys.BACKGROUND] = CarBackgroundStyle.PICTURE.name
        }
    }
}
