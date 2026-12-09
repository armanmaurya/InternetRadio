package com.armanmaurya.internetradio.domain.model

/**
 * Settings for the car (head unit) layout.
 *
 * @property enabled When on, the app opens in the car layout until it is turned off again.
 * @property landscapeGrid The presets on one page while the screen is wider than it is tall.
 * @property portraitGrid The presets on one page while the screen is taller than it is wide.
 * @property orientation Keeps the screen one way round while in the car layout, or follows it.
 * @property stationBannerEnabled Show a banner with the station's logo and name over other apps
 *   (Waze, maps) when the station changes. Needs the "display over other apps" permission.
 * @property background What's behind the Library presets.
 * @property backgroundImage The picture for [CarBackgroundStyle.PICTURE]: a copy in the app's own
 *   storage, so it survives the original being moved or deleted.
 */
data class CarModeSettings(
    val enabled: Boolean = false,
    val landscapeGrid: CarGrid = CarGrid.DEFAULT_LANDSCAPE,
    val portraitGrid: CarGrid = CarGrid.DEFAULT_PORTRAIT,
    val orientation: CarOrientation = CarOrientation.AUTO,
    val stationBannerEnabled: Boolean = true,
    val background: CarBackgroundStyle = CarBackgroundStyle.APP,
    val backgroundImage: String? = null
) {
    /** The grid for a screen that is [portrait] (taller than wide) or not. */
    fun grid(portrait: Boolean): CarGrid = if (portrait) portraitGrid else landscapeGrid
}

/**
 * One page of presets: [columns] across and [rows] down, each within 1..[MAX_COLUMNS] and
 * 1..[MAX_ROWS]. Use [of] to build one from values that may be out of range.
 */
data class CarGrid(val columns: Int, val rows: Int) {
    val pageSize: Int get() = columns * rows

    /** True when this grid is no bigger than [limit] either way. */
    fun fitsWithin(limit: CarGrid): Boolean = columns <= limit.columns && rows <= limit.rows

    companion object {
        const val MAX_COLUMNS = 8
        const val MAX_ROWS = 5

        /** The original car layout: one row of six, made for wide head units. */
        val DEFAULT_LANDSCAPE = CarGrid(columns = 6, rows = 1)
        /** Three across is as many as a phone held upright fits with a readable logo. */
        val DEFAULT_PORTRAIT = CarGrid(columns = 3, rows = 3)

        fun of(columns: Int, rows: Int): CarGrid =
            CarGrid(columns.coerceIn(1, MAX_COLUMNS), rows.coerceIn(1, MAX_ROWS))
    }
}

/** Which way round the car layout keeps the screen. */
enum class CarOrientation {
    /** Turns with the device, as the rest of the app does. */
    AUTO,
    /** Upright, either way up, however the phone is mounted. */
    PORTRAIT,
    /** Sideways, either way round. */
    LANDSCAPE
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
