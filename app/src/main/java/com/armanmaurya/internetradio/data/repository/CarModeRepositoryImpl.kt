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
import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.CarOrientation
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
        // The landscape rows keep the key from when every grid was six across.
        val LANDSCAPE_ROWS = intPreferencesKey("car_mode_grid_rows")
        val LANDSCAPE_COLUMNS = intPreferencesKey("car_mode_landscape_columns")
        val PORTRAIT_ROWS = intPreferencesKey("car_mode_portrait_rows")
        val PORTRAIT_COLUMNS = intPreferencesKey("car_mode_portrait_columns")
        val ORIENTATION = stringPreferencesKey("car_mode_orientation")
        val STATION_BANNER = booleanPreferencesKey("car_mode_station_banner")
        val BACKGROUND = stringPreferencesKey("car_mode_background")
        val BACKGROUND_IMAGE = stringPreferencesKey("car_mode_background_image")
    }

    override val settings: Flow<CarModeSettings> = context.carModeDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            CarModeSettings(
                enabled = prefs[Keys.ENABLED] ?: false,
                landscapeGrid = CarGrid.of(
                    columns = prefs[Keys.LANDSCAPE_COLUMNS] ?: CarGrid.DEFAULT_LANDSCAPE.columns,
                    rows = prefs[Keys.LANDSCAPE_ROWS] ?: CarGrid.DEFAULT_LANDSCAPE.rows
                ),
                portraitGrid = CarGrid.of(
                    columns = prefs[Keys.PORTRAIT_COLUMNS] ?: CarGrid.DEFAULT_PORTRAIT.columns,
                    rows = prefs[Keys.PORTRAIT_ROWS] ?: CarGrid.DEFAULT_PORTRAIT.rows
                ),
                orientation = CarOrientation.entries.find { it.name == prefs[Keys.ORIENTATION] }
                    ?: CarOrientation.AUTO,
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

    override suspend fun setGrid(portrait: Boolean, grid: CarGrid) {
        val checked = CarGrid.of(grid.columns, grid.rows)
        context.carModeDataStore.edit {
            if (portrait) {
                it[Keys.PORTRAIT_COLUMNS] = checked.columns
                it[Keys.PORTRAIT_ROWS] = checked.rows
            } else {
                it[Keys.LANDSCAPE_COLUMNS] = checked.columns
                it[Keys.LANDSCAPE_ROWS] = checked.rows
            }
        }
    }

    override suspend fun setOrientation(orientation: CarOrientation) {
        context.carModeDataStore.edit { it[Keys.ORIENTATION] = orientation.name }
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
