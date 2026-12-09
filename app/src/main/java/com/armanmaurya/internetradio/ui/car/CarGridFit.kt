package com.armanmaurya.internetradio.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.armanmaurya.internetradio.domain.model.CarGrid

/**
 * How many presets fit on the car Library page before they get too small to read and hit while
 * driving. A recommendation only: any grid can be chosen, bigger ones are flagged in Settings.
 *
 * Works from the whole window, so it can be worked out in Settings too, and takes off what the
 * car layout puts around the grid. The numbers here are shared with [CarStationGrid] and the
 * Library page, so the estimate follows the layout.
 */
object CarGridFit {
    /** Narrower than this and a logo shrinks to a thumbnail. */
    const val MIN_TILE_WIDTH_DP = 100f
    /**
     * Shorter than this and the name squeezes the logo (below 100dp a tile drops the name).
     * Upright phones come out at three rows.
     */
    const val MIN_TILE_HEIGHT_DP = 110f

    /** Gap between tiles, both ways. */
    const val TILE_SPACING_DP = 10f
    /** Space around the grid, left and right. */
    const val GRID_PADDING_HORIZONTAL_DP = 16f
    /** Space around the grid, above and below. */
    const val GRID_PADDING_VERTICAL_DP = 12f
    /** The page dots under the grid. */
    const val PAGE_INDICATOR_HEIGHT_DP = 14f
    /** The grid's share of the height left after the bars; now playing has the rest. */
    const val GRID_HEIGHT_SHARE = 0.62f

    /** The status bar, the navigation bar and the car's own tab bar, taken together. */
    private const val BARS_HEIGHT_DP = 140f

    /** The biggest grid whose tiles stay readable in a window [widthDp] by [heightDp]. */
    fun recommended(widthDp: Float, heightDp: Float): CarGrid {
        val gridWidth = widthDp - 2 * GRID_PADDING_HORIZONTAL_DP
        val gridHeight = (heightDp - BARS_HEIGHT_DP) * GRID_HEIGHT_SHARE -
            2 * GRID_PADDING_VERTICAL_DP - PAGE_INDICATOR_HEIGHT_DP
        return CarGrid(
            columns = mostThatFit(gridWidth, MIN_TILE_WIDTH_DP, CarGrid.MAX_COLUMNS),
            rows = mostThatFit(gridHeight, MIN_TILE_HEIGHT_DP, CarGrid.MAX_ROWS)
        )
    }

    /** How many tiles of at least [minTile] fit in [available] with the gaps between them; 1 at least. */
    internal fun mostThatFit(available: Float, minTile: Float, limit: Int): Int {
        // n tiles and n - 1 gaps: n * minTile + (n - 1) * spacing <= available.
        val count = ((available + TILE_SPACING_DP) / (minTile + TILE_SPACING_DP)).toInt()
        return count.coerceIn(1, limit)
    }
}

/** The window's size in dp and which way it is turned. */
@Immutable
data class CarScreen(val widthDp: Float, val heightDp: Float) {
    /** Taller than wide, like a phone held upright. */
    val isPortrait: Boolean get() = heightDp > widthDp

    /** The same screen turned the other way. */
    fun turned(): CarScreen = CarScreen(widthDp = heightDp, heightDp = widthDp)

    /** The biggest readable grid for this screen. */
    val recommendedGrid: CarGrid get() = CarGridFit.recommended(widthDp, heightDp)
}

/** The current window, measured afresh when it is resized or turned. */
@Composable
fun currentCarScreen(): CarScreen {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    return CarScreen(widthDp = size.width / density, heightDp = size.height / density)
}
