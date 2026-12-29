package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.annotation.StringRes
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults.addTransportRow

data class BuiltinLayoutPreset<T : Enum<T>>(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val build: (GridSpec) -> PlayerGridLayout<T>
)

/**
 * Curated essential built-in presets that adapt cleanly to any screen size.
 */
object PlayerGridPresets {

    private const val PRESET_ID_PREFIX = "preset:"
    const val MINIMAL_PRESET_ID = "minimal"

    fun entityId(mode: PlayerLayoutMode, presetId: String): String =
        "$PRESET_ID_PREFIX${mode.name}:$presetId"

    fun isPresetId(id: String): Boolean = id.startsWith(PRESET_ID_PREFIX)

    val stationPresets: List<BuiltinLayoutPreset<StationWidgetType>> = listOf(
        BuiltinLayoutPreset(
            id = MINIMAL_PRESET_ID,
            titleRes = R.string.player_grid_preset_minimal,
            descriptionRes = R.string.player_grid_preset_minimal_desc,
            build = ::minimalStationLayout
        )
    )

    val recordingPresets: List<BuiltinLayoutPreset<RecordingWidgetType>> = listOf(
        BuiltinLayoutPreset(
            id = MINIMAL_PRESET_ID,
            titleRes = R.string.player_grid_preset_minimal,
            descriptionRes = R.string.player_grid_preset_minimal_desc,
            build = ::minimalRecordingLayout
        )
    )

    val station: BuiltinLayouts<StationWidgetType> by lazy {
        BuiltinLayouts(
            mode = PlayerLayoutMode.STATION,
            presets = stationPresets,
            catalog = PlayerGridDefaults.stationCatalog,
            buildDefault = PlayerGridDefaults::defaultStationLayout
        )
    }

    val recording: BuiltinLayouts<RecordingWidgetType> by lazy {
        BuiltinLayouts(
            mode = PlayerLayoutMode.RECORDING,
            presets = recordingPresets,
            catalog = PlayerGridDefaults.recordingCatalog,
            buildDefault = PlayerGridDefaults::defaultRecordingLayout
        )
    }

    fun minimalStationLayout(spec: GridSpec): PlayerGridLayout<StationWidgetType> {
        val cols = spec.columns
        val rows = spec.rows
        val widgets = mutableListOf<PlacedWidget<StationWidgetType>>()

        when {
            cols >= 8 && rows < 10 -> {
                val maxArtCols = (cols - 4).coerceAtLeast(2)
                val artCols = rows.coerceIn(3, (cols * 0.45f).toInt().coerceAtLeast(3)).coerceAtMost(maxArtCols)
                val rightCol = artCols
                val rightCols = cols - artCols
                val modeSpan = (rightCols - 2).coerceAtLeast(1)

                widgets += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 0, artCols, rows)
                widgets += PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, rightCol, 0, 1, 1)
                widgets += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, rightCol + 1, 0, modeSpan, 1)
                widgets += PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("st_title", StationWidgetType.TITLE, 0, rightCol, 1, rightCols, 1)
                if (rows >= 5) {
                    widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1)
                } else {
                    widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 1, 0, 0, cols, 1)
                }
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = rightCol,
                    widthCols = rightCols,
                    row = rows - 1,
                    sleep = StationWidgetType.SLEEP_TIMER,
                    prev = StationWidgetType.PREVIOUS,
                    play = StationWidgetType.PLAY_PAUSE,
                    next = StationWidgetType.NEXT,
                    vol = StationWidgetType.VOLUME
                )
            }

            rows >= 6 && cols >= 5 -> {
                val artRows = (rows - 4).coerceIn(2, 8)
                val artCols = if (cols >= 8) cols - 2 else cols
                val artCol = (cols - artCols) / 2
                val titleRow = 1 + artRows

                widgets += PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
                widgets += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 2).coerceAtLeast(1), 1)
                widgets += PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, artCol, 1, artCols, artRows)
                widgets += PlacedWidget("st_title", StationWidgetType.TITLE, 0, 0, titleRow, cols, 1)
                widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, 0, titleRow + 1, cols, 1)
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = 0,
                    widthCols = cols,
                    row = (titleRow + 2).coerceAtMost(rows - 1),
                    sleep = StationWidgetType.SLEEP_TIMER,
                    prev = StationWidgetType.PREVIOUS,
                    play = StationWidgetType.PLAY_PAUSE,
                    next = StationWidgetType.NEXT,
                    vol = StationWidgetType.VOLUME
                )
            }

            else -> {
                widgets += PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
                widgets += PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("st_title", StationWidgetType.TITLE, 0, 0, 1, cols, 1)
                widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, 0, 2, cols, 1)
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = 0,
                    widthCols = cols,
                    row = (rows - 1).coerceAtLeast(3),
                    sleep = StationWidgetType.SLEEP_TIMER,
                    prev = StationWidgetType.PREVIOUS,
                    play = StationWidgetType.PLAY_PAUSE,
                    next = StationWidgetType.NEXT,
                    vol = StationWidgetType.VOLUME
                )
                widgets += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 1, 0, 0, cols, (rows - 1).coerceAtLeast(2))
                widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 1, 0, (rows - 1).coerceAtLeast(2), cols, 1)
            }
        }

        return PlayerGridDefaults.buildValidatedLayout(spec, PlayerGridDefaults.stationCatalog, widgets)
    }

    fun minimalRecordingLayout(spec: GridSpec): PlayerGridLayout<RecordingWidgetType> {
        val cols = spec.columns
        val rows = spec.rows
        val widgets = mutableListOf<PlacedWidget<RecordingWidgetType>>()

        when {
            cols >= 8 && rows < 10 -> {
                val maxArtCols = (cols - 4).coerceAtLeast(2)
                val artCols = rows.coerceIn(3, (cols * 0.45f).toInt().coerceAtLeast(3)).coerceAtMost(maxArtCols)
                val rightCol = artCols
                val rightCols = cols - artCols
                val modeSpan = (rightCols - 2).coerceAtLeast(1)

                widgets += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 0, artCols, rows)
                widgets += PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, rightCol, 0, 1, 1)
                widgets += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, rightCol + 1, 0, modeSpan, 1)
                widgets += PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, rightCol, 1, rightCols, 1)
                if (rows >= 5) {
                    widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1)
                    widgets += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, rightCol, 3, 1, 1)
                    widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, rightCol + 1, 3, (rightCols - 2).coerceAtLeast(2), 1)
                    widgets += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, 3, 1, 1)
                } else {
                    widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 1, 0, 0, cols, 1)
                    widgets += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 1, 0, 1, 1, 1)
                    widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 1, 1, 1, (cols - 2).coerceAtLeast(2), 1)
                    widgets += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 1, cols - 1, 1, 1, 1)
                }
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = rightCol,
                    widthCols = rightCols,
                    row = rows - 1,
                    sleep = RecordingWidgetType.SLEEP_TIMER,
                    prev = RecordingWidgetType.PREVIOUS,
                    play = RecordingWidgetType.PLAY_PAUSE,
                    next = RecordingWidgetType.NEXT,
                    vol = RecordingWidgetType.VOLUME
                )
            }

            rows >= 7 && cols >= 5 -> {
                val artRows = (rows - 5).coerceIn(2, 8)
                val artCols = if (cols >= 8) cols - 2 else cols
                val artCol = (cols - artCols) / 2
                val titleRow = 1 + artRows
                val seekRow = titleRow + 2

                widgets += PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
                widgets += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 2).coerceAtLeast(1), 1)
                widgets += PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, artCol, 1, artCols, artRows)
                widgets += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, 0, titleRow, cols, 1)
                widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, 0, titleRow + 1, cols, 1)
                widgets += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, 0, seekRow, 1, 1)
                widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, 1, seekRow, (cols - 2).coerceAtLeast(2), 1)
                widgets += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, seekRow, 1, 1)
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = 0,
                    widthCols = cols,
                    row = (seekRow + 1).coerceAtMost(rows - 1),
                    sleep = RecordingWidgetType.SLEEP_TIMER,
                    prev = RecordingWidgetType.PREVIOUS,
                    play = RecordingWidgetType.PLAY_PAUSE,
                    next = RecordingWidgetType.NEXT,
                    vol = RecordingWidgetType.VOLUME
                )
            }

            else -> {
                widgets += PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
                widgets += PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 1, 0, 1, 1)
                widgets += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, 0, 1, cols, 1)
                widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, 0, 2, cols, 1)
                widgets.addMinimalTransport(
                    page = 0,
                    startCol = 0,
                    widthCols = cols,
                    row = (rows - 1).coerceAtLeast(3),
                    sleep = RecordingWidgetType.SLEEP_TIMER,
                    prev = RecordingWidgetType.PREVIOUS,
                    play = RecordingWidgetType.PLAY_PAUSE,
                    next = RecordingWidgetType.NEXT,
                    vol = RecordingWidgetType.VOLUME
                )
                val artRows = (rows - 2).coerceAtLeast(2)
                widgets += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 1, 0, 0, cols, artRows)
                widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 1, 0, artRows, cols, 1)
                widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, 0, artRows + 1, (cols - 1).coerceAtLeast(1), 1)
                widgets += PlacedWidget("rec_sleep", RecordingWidgetType.SLEEP_TIMER, 1, cols - 1, artRows + 1, 1, 1)
            }
        }

        return PlayerGridDefaults.buildValidatedLayout(spec, PlayerGridDefaults.recordingCatalog, widgets)
    }

    private fun <T> MutableList<PlacedWidget<T>>.addMinimalTransport(
        page: Int,
        startCol: Int,
        widthCols: Int,
        row: Int,
        sleep: T,
        prev: T,
        play: T,
        next: T,
        vol: T
    ) = addTransportRow(
        page = page,
        startCol = startCol,
        widthCols = widthCols,
        row = row,
        leftId = "min_sleep", leftType = sleep,
        prevId = "min_prev", prevType = prev,
        playId = "min_play", playType = play,
        nextId = "min_next", nextType = next,
        rightId = "min_vol", rightType = vol
    )
}
