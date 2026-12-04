package com.armanmaurya.internetradio.domain.model

/**
 * Settings for the car (head unit) layout.
 *
 * @property enabled When on, the app opens in the car layout until it is turned off again.
 * @property gridRows Rows of station presets on one page, [MIN_GRID_ROWS]..[MAX_GRID_ROWS].
 *   Every row has [GRID_COLUMNS] presets.
 * @property stationBannerEnabled Show a banner with the station's logo and name over other apps
 *   (Waze, maps) when the station changes. Needs the "display over other apps" permission.
 * @property background What's behind the Library presets.
 * @property backgroundImage The picture for [CarBackgroundStyle.PICTURE]: a copy in the app's own
 *   storage, so it survives the original being moved or deleted.
 */
data class CarModeSettings(
    val enabled: Boolean = false,
    val gridRows: Int = DEFAULT_GRID_ROWS,
    val stationBannerEnabled: Boolean = true,
    val background: CarBackgroundStyle = CarBackgroundStyle.APP,
    val backgroundImage: String? = null
) {
    val pageSize: Int get() = gridRows * GRID_COLUMNS

    companion object {
        const val GRID_COLUMNS = 6
        const val MIN_GRID_ROWS = 1
        const val MAX_GRID_ROWS = 3
        const val DEFAULT_GRID_ROWS = 1

        fun clampRows(rows: Int): Int = rows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
    }
}

enum class CarBackgroundStyle {
    /** The app's own theme colours. */
    APP,
    /** A dark backdrop with a wave of dots, like a head unit's radio screen. */
    WAVES,
    BLACK,
    /** A picture of the user's choosing. */
    PICTURE
}
