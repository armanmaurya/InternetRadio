package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R

enum class PlayerOrientation {
    PORTRAIT,
    LANDSCAPE
}

data class GridSpec(
    val columns: Int,
    val rows: Int
)

data class PlacedWidget<T>(
    val id: String,
    val type: T,
    val page: Int,
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
    val settings: Map<String, String> = emptyMap()
)

data class WidgetMeta<T>(
    val type: T,
    val titleRes: Int,
    val minColSpan: Int = 1,
    val minRowSpan: Int = 1,
    val maxColSpan: Int = Int.MAX_VALUE,
    val maxRowSpan: Int = Int.MAX_VALUE,
    val defaultColSpan: Int = 1,
    val defaultRowSpan: Int = 1,
    val allowMultiple: Boolean = false,
    val settings: List<WidgetSetting> = emptyList()
)

data class PlayerGridLayout<T>(
    val pageCount: Int,
    val items: List<PlacedWidget<T>>,
    val authoredSpec: GridSpec? = null
)

enum class StationWidgetType {
    COLLAPSE,
    TIMER_INFO,
    CAST,
    FAVORITE,
    ARTWORK,
    TITLE,
    EDIT_STATION,
    TRACK_PILL,
    WAVEFORM,
    BAR_VISUALIZER,
    VOLUME,
    SLEEP_TIMER,
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    RECORD,
    LYRICS,
    TRACK_HISTORY,
    SAVED_TRACKS,
    INFO,
    MODE_SWITCHER,
    QUEUE,
    STATION_RECORDINGS,
    DIGITAL_CLOCK,
    STACKED_CLOCK,
    ANALOG_CLOCK,
    MINIMAL_CLOCK,
    SPEAKERS,
    DANCING_PET
}

enum class RecordingWidgetType {
    COLLAPSE,
    SPEED,
    GO_TO_RECORDING,
    ARTWORK,
    TITLE,
    NOTE,
    TRACK_PILL,
    REWIND,
    SEEK_BAR,
    FORWARD,
    WAVEFORM,
    BAR_VISUALIZER,
    VOLUME,
    SLEEP_TIMER,
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    LOOP,
    LYRICS,
    TRACK_HISTORY,
    INFO,
    MODE_SWITCHER,
    DIGITAL_CLOCK,
    STACKED_CLOCK,
    ANALOG_CLOCK,
    MINIMAL_CLOCK,
    SPEAKERS,
    DANCING_PET
}

object PlayerGridDefaults {

    private val TARGET_CELL_WIDTH_DP = 55.dp
    private val TARGET_CELL_HEIGHT_DP = 59.dp
    private val GRID_HORIZONTAL_CHROME_DP = 16.dp
    private val GRID_VERTICAL_CHROME_DP = 18.dp

    fun compactSpec(): GridSpec = GridSpec(columns = 6, rows = 14)
    fun widescreenSpec(): GridSpec = GridSpec(columns = 16, rows = 9)

    fun specFor(isWidescreen: Boolean): GridSpec =
        if (isWidescreen) widescreenSpec() else compactSpec()

    /**
     * Computes fluid Launcher-style grid dimensions directly from container dp so cells stay
     * ~55-64dp across small phones, tall phones, landscape, split-screen, and tablets without scrolling.
     */
    fun gridSpecFor(availableWidth: Dp, availableHeight: Dp): GridSpec {
        val gridWidth = (availableWidth - GRID_HORIZONTAL_CHROME_DP).coerceAtLeast(1.dp)
        val gridHeight = (availableHeight - GRID_VERTICAL_CHROME_DP).coerceAtLeast(1.dp)
        val columns = (gridWidth / TARGET_CELL_WIDTH_DP).toInt().coerceAtLeast(4)
        val rows = (gridHeight / TARGET_CELL_HEIGHT_DP).toInt().coerceAtLeast(4)
        return GridSpec(columns = columns, rows = rows)
    }

    /** The grid of the same screen turned on its side, worked out from the size of its cells. */
    fun rotatedSpec(spec: GridSpec): GridSpec = gridSpecFor(
        availableWidth = TARGET_CELL_HEIGHT_DP * spec.rows + GRID_VERTICAL_CHROME_DP,
        availableHeight = TARGET_CELL_WIDTH_DP * spec.columns + GRID_HORIZONTAL_CHROME_DP
    )

    fun orientationFor(availableWidth: Dp, availableHeight: Dp): PlayerOrientation =
        if (availableWidth > availableHeight) PlayerOrientation.LANDSCAPE else PlayerOrientation.PORTRAIT

    val stationCatalog: Map<StationWidgetType, WidgetMeta<StationWidgetType>>
        get() = StationWidgetRegistry.catalog

    val recordingCatalog: Map<RecordingWidgetType, WidgetMeta<RecordingWidgetType>>
        get() = RecordingWidgetRegistry.catalog

    fun defaultStationLayout(isWidescreen: Boolean): PlayerGridLayout<StationWidgetType> =
        defaultStationLayout(specFor(isWidescreen))

    fun defaultStationLayout(spec: GridSpec): PlayerGridLayout<StationWidgetType> {
        val widgets = when {
            spec.columns < 5 || spec.rows < 8 -> buildCompactStationWidgets(spec)
            spec.columns >= 14 && spec.rows >= 9 -> buildMultiPanelStationWidgets(spec)
            spec.columns >= 10 && spec.rows >= 9 -> buildTabletPortraitStationWidgets(spec)
            spec.columns >= 8 && spec.rows < 9 -> buildLandscapeStationWidgets(spec)
            else -> buildPortraitStationWidgets(spec)
        }
        return buildValidatedLayout(spec, stationCatalog, widgets)
    }

    fun defaultRecordingLayout(isWidescreen: Boolean): PlayerGridLayout<RecordingWidgetType> =
        defaultRecordingLayout(specFor(isWidescreen))

    fun defaultRecordingLayout(spec: GridSpec): PlayerGridLayout<RecordingWidgetType> {
        val widgets = when {
            spec.columns < 5 || spec.rows < 8 -> buildCompactRecordingWidgets(spec)
            spec.columns >= 14 && spec.rows >= 9 -> buildMultiPanelRecordingWidgets(spec)
            spec.columns >= 10 && spec.rows >= 9 -> buildTabletPortraitRecordingWidgets(spec)
            spec.columns >= 8 && spec.rows < 9 -> buildLandscapeRecordingWidgets(spec)
            else -> buildPortraitRecordingWidgets(spec)
        }
        return buildValidatedLayout(spec, recordingCatalog, widgets)
    }

    internal fun <T> buildValidatedLayout(
        spec: GridSpec,
        catalog: Map<T, WidgetMeta<T>>,
        widgets: List<PlacedWidget<T>>
    ): PlayerGridLayout<T> {
        var layout = PlayerGridLayout<T>(pageCount = 1, items = emptyList(), authoredSpec = spec)
        for (widget in widgets) {
            layout = PlayerGridEngine.placeOrPaginate(layout, spec, widget, catalog[widget.type])
        }
        return layout
    }

    internal fun <T> MutableList<PlacedWidget<T>>.addTransportRow(
        page: Int,
        startCol: Int,
        widthCols: Int,
        row: Int,
        rowSpan: Int = 1,
        leftId: String, leftType: T,
        prevId: String, prevType: T,
        playId: String, playType: T,
        nextId: String, nextType: T,
        rightId: String, rightType: T
    ) {
        if (widthCols >= 5) {
            val playSpan = if (widthCols == 9) 3 else (widthCols - 4).coerceIn(1, 4)
            val playCol = startCol + (widthCols - playSpan) / 2
            this += PlacedWidget(leftId, leftType, page, startCol, row, 1, rowSpan)
            this += PlacedWidget(prevId, prevType, page, (playCol - 1).coerceAtLeast(startCol + 1), row, 1, rowSpan)
            this += PlacedWidget(playId, playType, page, playCol, row, playSpan, rowSpan)
            this += PlacedWidget(nextId, nextType, page, (playCol + playSpan).coerceAtMost(startCol + widthCols - 2), row, 1, rowSpan)
            this += PlacedWidget(rightId, rightType, page, startCol + widthCols - 1, row, 1, rowSpan)
        } else {
            val playSpan = (widthCols - 2).coerceIn(1, 2)
            this += PlacedWidget(prevId, prevType, page, startCol, row, 1, rowSpan)
            this += PlacedWidget(playId, playType, page, startCol + 1, row, playSpan, rowSpan)
            this += PlacedWidget(nextId, nextType, page, (startCol + 1 + playSpan).coerceAtMost(startCol + widthCols - 1), row, 1, rowSpan)
        }
    }

    private fun MutableList<PlacedWidget<StationWidgetType>>.addStationTransportRow(
        page: Int,
        startCol: Int,
        widthCols: Int,
        row: Int,
        rowSpan: Int = 1
    ) = addTransportRow(
        page = page, startCol = startCol, widthCols = widthCols, row = row, rowSpan = rowSpan,
        leftId = "st_sleep", leftType = StationWidgetType.SLEEP_TIMER,
        prevId = "st_prev", prevType = StationWidgetType.PREVIOUS,
        playId = "st_play", playType = StationWidgetType.PLAY_PAUSE,
        nextId = "st_next", nextType = StationWidgetType.NEXT,
        rightId = "st_rec", rightType = StationWidgetType.RECORD
    )

    private fun MutableList<PlacedWidget<RecordingWidgetType>>.addRecordingTransportRow(
        page: Int,
        startCol: Int,
        widthCols: Int,
        row: Int,
        rowSpan: Int = 1
    ) = addTransportRow(
        page = page, startCol = startCol, widthCols = widthCols, row = row, rowSpan = rowSpan,
        leftId = "rec_sleep", leftType = RecordingWidgetType.SLEEP_TIMER,
        prevId = "rec_prev", prevType = RecordingWidgetType.PREVIOUS,
        playId = "rec_play", playType = RecordingWidgetType.PLAY_PAUSE,
        nextId = "rec_next", nextType = RecordingWidgetType.NEXT,
        rightId = "rec_loop", rightType = RecordingWidgetType.LOOP
    )

    private fun MutableList<PlacedWidget<StationWidgetType>>.addStationSecondaryPages(
        cols: Int,
        rows: Int,
        startPage: Int,
        includeModeOnLyricsPage: Boolean = false
    ) {
        if (includeModeOnLyricsPage && rows >= 4) {
            this += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, startPage, 0, 0, cols, 1)
            this += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, startPage, 0, 1, cols, rows - 1)
        } else {
            this += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, startPage, 0, 0, cols, rows)
        }

        if (rows >= 10) {
            val histRows = (rows * 0.58f).toInt().coerceIn(5, rows - 3)
            this += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, startPage + 1, 0, 0, cols, histRows)
            this += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, startPage + 1, 0, histRows, cols, rows - histRows)
            this += PlacedWidget("st_info", StationWidgetType.INFO, startPage + 2, 0, 0, cols, rows)
        } else {
            this += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, startPage + 1, 0, 0, cols, rows)
            this += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, startPage + 2, 0, 0, cols, rows)
            this += PlacedWidget("st_info", StationWidgetType.INFO, startPage + 3, 0, 0, cols, rows)
        }
    }

    private fun MutableList<PlacedWidget<RecordingWidgetType>>.addRecordingSecondaryPages(
        cols: Int,
        rows: Int,
        startPage: Int
    ) {
        this += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, startPage, 0, 0, cols, rows)
        if (rows >= 10) {
            val tracksRows = (rows * 0.55f).toInt().coerceIn(4, rows - 4)
            this += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, startPage + 1, 0, 0, cols, tracksRows)
            this += PlacedWidget("rec_info", RecordingWidgetType.INFO, startPage + 1, 0, tracksRows, cols, rows - tracksRows)
        } else {
            this += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, startPage + 1, 0, 0, cols, rows)
            this += PlacedWidget("rec_info", RecordingWidgetType.INFO, startPage + 2, 0, 0, cols, rows)
        }
    }

    private fun buildCompactStationWidgets(spec: GridSpec): List<PlacedWidget<StationWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val ctrlRow = (rows - 1).coerceAtLeast(1)
        val list = mutableListOf<PlacedWidget<StationWidgetType>>()

        if (cols >= 5 && rows >= 5) {
            val timerSpan = (cols - 3).coerceIn(2, 3)
            val timerCol = if (cols == 5) 1 else (cols - timerSpan) / 2
            list += PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
            list += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 0, timerCol, 0, timerSpan, 1)
            list += PlacedWidget("st_cast", StationWidgetType.CAST, 0, cols - 2, 0, 1, 1)
            list += PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1)
            list += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 1, 2, 2)
            list += PlacedWidget("st_title", StationWidgetType.TITLE, 0, 2, 1, cols - 3, 1)
            list += PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 0, cols - 1, 1, 1, 1)
            list += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, 2, 2, cols - 2, 1)

            if (rows >= 6) {
                list += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, 0, 3, cols - 1, 1)
                list += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, cols - 1, 3, 1, 1)
            }
            if (rows >= 7) {
                list += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, 0, 4, cols, 1)
            }
            list.addStationTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)

            if (rows >= 6) {
                list.addStationSecondaryPages(cols, rows, startPage = 1, includeModeOnLyricsPage = rows < 7)
            } else {
                list += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 1, 0, 0, cols - 1, 1)
                list += PlacedWidget("st_vol", StationWidgetType.VOLUME, 1, cols - 1, 0, 1, 1)
                list += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 1, 0, 1, cols, 1)
                list += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 1, 0, 2, cols, rows - 2)
                list += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 2, 0, 0, cols, rows)
                list += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 3, 0, 0, cols, rows)
                list += PlacedWidget("st_info", StationWidgetType.INFO, 4, 0, 0, cols, rows)
            }
            return list
        }

        // Tiny / narrow grids (e.g. 4x4)
        list += PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
        list += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 3).coerceAtLeast(1), 1)
        list += PlacedWidget("st_cast", StationWidgetType.CAST, 0, cols - 2, 0, 1, 1)
        list += PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1)

        if (rows >= 5) {
            val artCols = minOf(2, cols)
            list += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 1, artCols, 2)
            list += PlacedWidget("st_title", StationWidgetType.TITLE, 0, artCols, 1, cols - artCols, 1)
            list += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, artCols, 2, cols - artCols, 1)
            if (rows >= 6) {
                list += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, 0, 3, cols - 1, 1)
                list += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, cols - 1, 3, 1, 1)
            }
            list.addStationTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)
            list += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 1, 0, 0, minOf(2, cols), 1)
            list += PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 1, minOf(2, cols - 1), 0, 1, 1)
            list += PlacedWidget("st_sleep", StationWidgetType.SLEEP_TIMER, 1, 0, 1, 1, 1)
            list += PlacedWidget("st_rec", StationWidgetType.RECORD, 1, 1, 1, 1, 1)
            if (rows < 6) {
                list += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 1, 0, 2, cols - 1, 1)
                list += PlacedWidget("st_vol", StationWidgetType.VOLUME, 1, cols - 1, 2, 1, 1)
            }
            list.addStationSecondaryPages(cols, rows, startPage = 2)
        } else {
            list += PlacedWidget("st_title", StationWidgetType.TITLE, 0, 0, 1, cols, 1)
            list += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, 0, 2, cols, 1)
            list.addStationTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)

            val artCols = (cols - 1).coerceAtLeast(2)
            val artRows = (rows - 1).coerceAtLeast(2)
            list += PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 1, 0, 0, artCols, artRows)
            list += PlacedWidget("st_vol", StationWidgetType.VOLUME, 1, artCols, 0, 1, artRows)
            list += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 1, 0, artRows, cols - 1, 1)
            list += PlacedWidget("st_rec", StationWidgetType.RECORD, 1, cols - 1, artRows, 1, 1)

            list += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 2, 0, 0, minOf(2, cols), 1)
            list += PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 2, minOf(2, cols - 1), 0, 1, 1)
            list += PlacedWidget("st_sleep", StationWidgetType.SLEEP_TIMER, 2, cols - 1, 0, 1, 1)
            list += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 2, 0, 1, cols, (rows - 1).coerceAtLeast(3))
            list += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 3, 0, 0, cols, rows)
            list += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 4, 0, 0, cols, rows)
            list += PlacedWidget("st_info", StationWidgetType.INFO, 5, 0, 0, cols, rows)
        }
        return list
    }

    private fun buildCompactRecordingWidgets(spec: GridSpec): List<PlacedWidget<RecordingWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val ctrlRow = (rows - 1).coerceAtLeast(1)
        val list = mutableListOf<PlacedWidget<RecordingWidgetType>>()

        if (cols >= 5 && rows >= 5) {
            list += PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
            list += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 3).coerceIn(1, 3), 1)
            list += PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 2, 0, 1, 1)
            list += PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, cols - 1, 0, 1, 1)
            list += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 1, 2, 2)
            list += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, 2, 1, cols - 3, 1)
            list += PlacedWidget("rec_note", RecordingWidgetType.NOTE, 0, cols - 1, 1, 1, 1)
            list += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, 2, 2, cols - 2, 1)

            if (rows >= 6) {
                list += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, 0, 3, 1, 1)
                list += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, 1, 3, cols - 2, 1)
                list += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, 3, 1, 1)
            }
            if (rows >= 7) {
                list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, 0, 4, cols - 1, 1)
                list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, cols - 1, 4, 1, 1)
            }
            list.addRecordingTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)

            when {
                rows >= 7 -> list.addRecordingSecondaryPages(cols, rows, startPage = 1)
                rows == 6 -> {
                    list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 1, 0, 0, cols - 1, 1)
                    list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, cols - 1, 0, 1, 1)
                    list += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 1, 0, 1, cols, rows - 1)
                    list += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 2, 0, 0, cols, rows)
                    list += PlacedWidget("rec_info", RecordingWidgetType.INFO, 3, 0, 0, cols, rows)
                }
                else -> {
                    list += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 1, 0, 0, 1, 1)
                    list += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 1, 1, 0, cols - 2, 1)
                    list += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 1, cols - 1, 0, 1, 1)
                    list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 1, 0, 1, cols - 1, 1)
                    list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, cols - 1, 1, 1, 1)
                    list += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 1, 0, 2, cols, rows - 2)
                    list += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 2, 0, 0, cols, rows)
                    list += PlacedWidget("rec_info", RecordingWidgetType.INFO, 3, 0, 0, cols, rows)
                }
            }
            return list
        }

        // Tiny / narrow grids (e.g. 4x4)
        list += PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1)
        list += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 3).coerceAtLeast(1), 1)
        list += PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 2, 0, 1, 1)
        list += PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, cols - 1, 0, 1, 1)

        if (rows >= 5) {
            val artCols = minOf(2, cols)
            list += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 1, artCols, 2)
            list += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, artCols, 1, cols - artCols, 1)
            list += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, artCols, 2, cols - artCols, 1)
            if (rows >= 6) {
                list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, 0, 3, cols - 1, 1)
                list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, cols - 1, 3, 1, 1)
            }
            list.addRecordingTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)
            list += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 1, 0, 0, cols, 1)
            list += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 1, 0, 1, 1, 1)
            list += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 1, 1, 1, 1, 1)
            list += PlacedWidget("rec_sleep", RecordingWidgetType.SLEEP_TIMER, 1, 2.coerceAtMost(cols - 1), 1, 1, 1)
            list += PlacedWidget("rec_loop", RecordingWidgetType.LOOP, 1, 3.coerceAtMost(cols - 1), 1, 1, 1)
            list += PlacedWidget("rec_note", RecordingWidgetType.NOTE, 1, 0, 2, cols, (rows - 2).coerceAtLeast(2))
            if (rows < 6) {
                list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 2, 0, 0, cols - 1, 1)
                list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 2, cols - 1, 0, 1, 1)
                list += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 2, 0, 1, cols, (rows - 1).coerceAtLeast(3))
                list.addRecordingSecondaryPages(cols, rows, startPage = 3)
            } else {
                list.addRecordingSecondaryPages(cols, rows, startPage = 2)
            }
        } else {
            list += PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, 0, 1, cols, 1)
            list += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, 0, 2, cols, 1)
            list.addRecordingTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)

            val artCols = (cols - 1).coerceAtLeast(2)
            val artRows = (rows - 1).coerceAtLeast(2)
            list += PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 1, 0, 0, artCols, artRows)
            list += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, artCols, 0, 1, artRows)
            list += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 1, 0, artRows, cols - 1, 1)
            list += PlacedWidget("rec_loop", RecordingWidgetType.LOOP, 1, cols - 1, artRows, 1, 1)

            list += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 2, 0, 0, cols, 1)
            list += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 2, 0, 1, 1, 1)
            list += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 2, 1, 1, 1, 1)
            list += PlacedWidget("rec_sleep", RecordingWidgetType.SLEEP_TIMER, 2, 2.coerceAtMost(cols - 1), 1, minOf(2, cols - 2).coerceAtLeast(1), 1)
            list += PlacedWidget("rec_note", RecordingWidgetType.NOTE, 2, 0, 2, cols, (rows - 2).coerceAtLeast(2))

            list.addRecordingSecondaryPages(cols, rows, startPage = 3)
        }
        return list
    }

    private fun buildPortraitStationWidgets(spec: GridSpec): List<PlacedWidget<StationWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val includeModeBottom = rows >= 10
        val includeVolumeRow = rows >= 12
        val waveRows = when {
            rows >= 15 && cols <= 6 -> 3
            rows >= 14 -> 2
            else -> 1
        }
        val fixedBelowHeader = 1 + 1 + waveRows + (if (includeVolumeRow) 1 else 0) + 1 + (if (includeModeBottom) 1 else 0)
        val maxArtRows = if (cols >= 7) 7 else 6
        val artRows = (rows - 1 - fixedBelowHeader).coerceIn(2, maxArtRows)
        val artCols = if (cols >= 8) cols - 2 else cols
        val artCol = (cols - artCols) / 2

        val timerSpan = when {
            cols <= 6 -> 2
            cols <= 8 -> 3
            else -> 4
        }
        val timerCol = if (cols == 5) 1 else (cols - timerSpan) / 2

        val titleRow = 1 + artRows
        val trackRow = titleRow + 1
        val waveRow = trackRow + 1
        val volRow = waveRow + waveRows
        val ctrlRow = volRow + (if (includeVolumeRow) 1 else 0)
        val modeRow = ctrlRow + 1

        val widgets = mutableListOf(
            PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1),
            PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 0, timerCol, 0, timerSpan, 1),
            PlacedWidget("st_cast", StationWidgetType.CAST, 0, cols - 2, 0, 1, 1),
            PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1),
            PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, artCol, 1, artCols, artRows),
            PlacedWidget("st_title", StationWidgetType.TITLE, 0, 0, titleRow, cols - 1, 1),
            PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 0, cols - 1, titleRow, 1, 1),
            PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, 0, trackRow, cols, 1)
        )

        if (includeVolumeRow) {
            widgets += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, 0, waveRow, cols, waveRows)
            widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, 0, volRow, cols, 1)
        } else {
            widgets += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, 0, waveRow, cols - 1, waveRows)
            widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, cols - 1, waveRow, 1, 1)
        }

        widgets.addStationTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)
        if (includeModeBottom) {
            widgets += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, 0, modeRow, cols, 1)
        }

        widgets.addStationSecondaryPages(
            cols = cols,
            rows = rows,
            startPage = 1,
            includeModeOnLyricsPage = !includeModeBottom
        )
        return widgets
    }

    private fun buildPortraitRecordingWidgets(spec: GridSpec): List<PlacedWidget<RecordingWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val includeModeBottom = rows >= 10
        val includeVolumeRow = rows >= 13
        val waveRows = if (rows >= 15) 2 else 1
        val fixedBelowHeader = 1 + 1 + 1 + waveRows + (if (includeVolumeRow) 1 else 0) + 1 + (if (includeModeBottom) 1 else 0)
        val maxArtRows = if (cols >= 7) 7 else 6
        val artRows = (rows - 1 - fixedBelowHeader).coerceIn(2, maxArtRows)
        val artCols = if (cols >= 8) cols - 2 else cols
        val artCol = (cols - artCols) / 2

        val titleRow = 1 + artRows
        val trackRow = titleRow + 1
        val seekRow = trackRow + 1
        val waveRow = seekRow + 1
        val volRow = waveRow + waveRows
        val ctrlRow = volRow + (if (includeVolumeRow) 1 else 0)
        val modeRow = ctrlRow + 1

        val widgets = mutableListOf(
            PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1),
            PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 2, 0, 1, 1),
            PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, cols - 1, 0, 1, 1),
            PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, artCol, 1, artCols, artRows),
            PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, 0, titleRow, cols - 1, 1),
            PlacedWidget("rec_note", RecordingWidgetType.NOTE, 0, cols - 1, titleRow, 1, 1),
            PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, 0, trackRow, cols, 1),
            PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, 0, seekRow, 1, 1),
            PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, 1, seekRow, cols - 2, 1),
            PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, seekRow, 1, 1)
        )

        if (includeVolumeRow) {
            widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, 0, waveRow, cols, waveRows)
            widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, 0, volRow, cols, 1)
        } else {
            widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, 0, waveRow, cols - 1, waveRows)
            widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, cols - 1, waveRow, 1, 1)
        }

        widgets.addRecordingTransportRow(page = 0, startCol = 0, widthCols = cols, row = ctrlRow)
        if (includeModeBottom) {
            widgets += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 0, modeRow, cols, 1)
        } else {
            widgets += PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 1, 0, (cols - 3).coerceIn(1, 3), 1)
        }

        widgets.addRecordingSecondaryPages(cols = cols, rows = rows, startPage = 1)
        return widgets
    }

    private fun buildTabletPortraitStationWidgets(spec: GridSpec): List<PlacedWidget<StationWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val artCols = (cols * 0.46f).toInt().coerceIn(4, 6)
        val rightCol = artCols
        val rightCols = cols - artCols
        val artRows = (rows - 4).coerceIn(5, if (rows >= 15) 6 else 5)
        val waveRows = (artRows - 4).coerceIn(1, 2)
        val ctrlRow = 1 + artRows - 1
        val bottomStart = 1 + artRows
        val bottomRows = rows - bottomStart
        val leftBottomCols = cols / 2

        val timerSpan = if (cols >= 12) 3 else 2
        val modeCol = 1 + timerSpan
        val modeSpan = (cols - 2 - modeCol).coerceAtLeast(2)

        val widgets = mutableListOf(
            PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, 0, 0, 1, 1),
            PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 0, 1, 0, timerSpan, 1),
            PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, modeCol, 0, modeSpan, 1),
            PlacedWidget("st_cast", StationWidgetType.CAST, 0, cols - 2, 0, 1, 1),
            PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1),
            PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 1, artCols, artRows),
            PlacedWidget("st_title", StationWidgetType.TITLE, 0, rightCol, 1, rightCols - 1, 1),
            PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 0, cols - 1, 1, 1, 1),
            PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1),
            PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, rightCol, 3, rightCols, waveRows),
            PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, rightCol, 3 + waveRows, rightCols, 1)
        )
        widgets.addStationTransportRow(page = 0, startCol = rightCol, widthCols = rightCols, row = ctrlRow)

        widgets += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 0, 0, bottomStart, leftBottomCols, bottomRows)
        widgets += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 0, leftBottomCols, bottomStart, cols - leftBottomCols, bottomRows)

        widgets += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 1, 0, 0, leftBottomCols, rows)
        widgets += PlacedWidget("st_info", StationWidgetType.INFO, 1, leftBottomCols, 0, cols - leftBottomCols, rows)
        return widgets
    }

    private fun buildTabletPortraitRecordingWidgets(spec: GridSpec): List<PlacedWidget<RecordingWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val artCols = (cols * 0.46f).toInt().coerceIn(4, 6)
        val rightCol = artCols
        val rightCols = cols - artCols
        val artRows = (rows - 4).coerceIn(5, if (rows >= 15) 6 else 5)
        val includeVolRow = artRows >= 6
        val ctrlRow = 1 + artRows - 1
        val bottomStart = 1 + artRows
        val bottomRows = rows - bottomStart
        val leftBottomCols = cols / 2

        val widgets = mutableListOf(
            PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, 0, 0, 1, 1),
            PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, 1, 0, cols - 3, 1),
            PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 2, 0, 1, 1),
            PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, cols - 1, 0, 1, 1),
            PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 1, artCols, artRows),
            PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, rightCol, 1, rightCols - 1, 1),
            PlacedWidget("rec_note", RecordingWidgetType.NOTE, 0, cols - 1, 1, 1, 1),
            PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1),
            PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, rightCol, 3, 1, 1),
            PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, rightCol + 1, 3, rightCols - 2, 1),
            PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, 3, 1, 1)
        )
        if (includeVolRow) {
            widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, rightCol, 4, rightCols, 1)
            widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, rightCol, 5, rightCols, 1)
        } else {
            widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, rightCol, 4, rightCols - 1, 1)
            widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, cols - 1, 4, 1, 1)
        }
        widgets.addRecordingTransportRow(page = 0, startCol = rightCol, widthCols = rightCols, row = ctrlRow)

        widgets += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 0, 0, bottomStart, leftBottomCols, bottomRows)
        widgets += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 0, leftBottomCols, bottomStart, cols - leftBottomCols, bottomRows)
        widgets += PlacedWidget("rec_info", RecordingWidgetType.INFO, 1, 0, 0, cols, rows)
        return widgets
    }

    private fun buildLandscapeStationWidgets(spec: GridSpec): List<PlacedWidget<StationWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val artCols = rows.coerceIn(3, (cols * 0.42f).toInt().coerceAtLeast(3))
        val rightCol = artCols
        val rightCols = cols - artCols
        val ctrlRow = rows - 1
        val leftHalf = cols / 2

        val widgets = mutableListOf(
            PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 0, artCols, rows),
            PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, rightCol, 0, 1, 1),
            PlacedWidget("st_cast", StationWidgetType.CAST, 0, cols - 2, 0, 1, 1),
            PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, cols - 1, 0, 1, 1),
            PlacedWidget("st_title", StationWidgetType.TITLE, 0, rightCol, 1, rightCols - 1, 1),
            PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 0, cols - 1, 1, 1, 1)
        )

        val timerPlacedOnPage0 = rightCols >= 7
        if (timerPlacedOnPage0) {
            widgets += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 0, rightCol + 1, 0, 2, 1)
            widgets += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, rightCol + 3, 0, (rightCols - 5).coerceAtLeast(1), 1)
        } else {
            widgets += PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, rightCol + 1, 0, (rightCols - 3).coerceAtLeast(1), 1)
        }

        if (rows >= 5) {
            widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1)
        } else {
            widgets += PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 1, 0, 0, cols, 1)
        }

        when {
            rows >= 6 -> {
                val waveRows = (rows - 5).coerceIn(1, 3)
                widgets += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, rightCol, 3, rightCols, waveRows)
                widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, rightCol, 3 + waveRows, rightCols, 1)
            }
            rows == 5 -> {
                widgets += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, rightCol, 3, rightCols - 1, 1)
                widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, cols - 1, 3, 1, 1)
            }
            else -> {
                widgets += PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 1, 0, 1, cols - 1, 1)
                widgets += PlacedWidget("st_vol", StationWidgetType.VOLUME, 1, cols - 1, 1, 1, 1)
            }
        }
        widgets.addStationTransportRow(page = 0, startCol = rightCol, widthCols = rightCols, row = ctrlRow)

        if (rows >= 5) {
            widgets += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 1, 0, 0, leftHalf, rows)
            widgets += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 1, leftHalf, 0, cols - leftHalf, rows)
            if (timerPlacedOnPage0) {
                widgets += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 2, 0, 0, leftHalf, rows)
            } else {
                widgets += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 2, 0, 0, minOf(4, leftHalf), 1)
                widgets += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 2, 0, 1, leftHalf, rows - 1)
            }
            widgets += PlacedWidget("st_info", StationWidgetType.INFO, 2, leftHalf, 0, cols - leftHalf, rows)
        } else {
            if (!timerPlacedOnPage0) {
                widgets += PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 1, 0, 2, minOf(4, cols), 1)
            }
            widgets += PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 2, 0, 0, leftHalf, rows)
            widgets += PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 2, leftHalf, 0, cols - leftHalf, rows)
            widgets += PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 3, 0, 0, leftHalf, rows)
            widgets += PlacedWidget("st_info", StationWidgetType.INFO, 3, leftHalf, 0, cols - leftHalf, rows)
        }
        return widgets
    }

    private fun buildLandscapeRecordingWidgets(spec: GridSpec): List<PlacedWidget<RecordingWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val artCols = rows.coerceIn(3, (cols * 0.42f).toInt().coerceAtLeast(3))
        val rightCol = artCols
        val rightCols = cols - artCols
        val ctrlRow = rows - 1
        val leftHalf = cols / 2

        val widgets = mutableListOf(
            PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 0, artCols, rows),
            PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, rightCol, 0, 1, 1),
            PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, rightCol + 1, 0, (rightCols - 3).coerceAtLeast(1), 1),
            PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, cols - 2, 0, 1, 1),
            PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, cols - 1, 0, 1, 1),
            PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, rightCol, 1, rightCols - 1, 1),
            PlacedWidget("rec_note", RecordingWidgetType.NOTE, 0, cols - 1, 1, 1, 1)
        )

        if (rows >= 5) {
            widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, rightCol, 2, rightCols, 1)
            widgets += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, rightCol, 3, 1, 1)
            widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, rightCol + 1, 3, rightCols - 2, 1)
            widgets += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, cols - 1, 3, 1, 1)
        } else {
            widgets += PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 1, 0, 0, cols, 1)
            widgets += PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 1, 0, 1, 1, 1)
            widgets += PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 1, 1, 1, cols - 2, 1)
            widgets += PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 1, cols - 1, 1, 1, 1)
        }

        when {
            rows >= 7 -> {
                val waveRows = (rows - 6).coerceIn(1, 3)
                widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, rightCol, 4, rightCols, waveRows)
                widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, rightCol, 4 + waveRows, rightCols, 1)
            }
            rows == 6 -> {
                widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, rightCol, 4, rightCols - 1, 1)
                widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, cols - 1, 4, 1, 1)
            }
            rows == 5 -> {
                widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 1, 0, 0, cols - 1, 1)
                widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, cols - 1, 0, 1, 1)
            }
            else -> {
                widgets += PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 1, 0, 2, cols - 1, 1)
                widgets += PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 1, cols - 1, 2, 1, 1)
            }
        }
        widgets.addRecordingTransportRow(page = 0, startCol = rightCol, widthCols = rightCols, row = ctrlRow)

        when {
            rows >= 6 -> {
                widgets += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 1, 0, 0, leftHalf, rows)
                widgets += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 1, leftHalf, 0, cols - leftHalf, rows)
                widgets += PlacedWidget("rec_info", RecordingWidgetType.INFO, 2, 0, 0, cols, rows)
            }
            rows == 5 -> {
                widgets += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 1, 0, 1, leftHalf, rows - 1)
                widgets += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 1, leftHalf, 1, cols - leftHalf, rows - 1)
                widgets += PlacedWidget("rec_info", RecordingWidgetType.INFO, 2, 0, 0, cols, rows)
            }
            else -> {
                widgets += PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 2, 0, 0, leftHalf, rows)
                widgets += PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 2, leftHalf, 0, cols - leftHalf, rows)
                widgets += PlacedWidget("rec_info", RecordingWidgetType.INFO, 3, 0, 0, cols, rows)
            }
        }
        return widgets
    }

    private fun buildMultiPanelStationWidgets(spec: GridSpec): List<PlacedWidget<StationWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val centerCols = (cols / 3).coerceIn(6, 8)
        val leftCols = (cols - centerCols) / 2
        val rightCols = cols - leftCols - centerCols
        val centerCol = leftCols
        val rightCol = leftCols + centerCols

        val artRows = minOf(leftCols, (rows * 0.58f).toInt()).coerceIn(4, rows - 3)
        val lyricsRows = (rows / 2).coerceIn(3, rows - 3)
        val titleRows = if (rows >= 11) 2 else 1
        val ctrlRows = if (rows >= 12) 2 else 1
        val trackRows = if (rows >= 12) 2 else 1
        val trackStartRow = 1 + titleRows
        val waveStartRow = trackStartRow + trackRows
        val ctrlRow = rows - 1 - ctrlRows
        val volRow = ctrlRow - 1
        val waveRows = (volRow - waveStartRow).coerceIn(1, 3)

        val widgets = mutableListOf(
            PlacedWidget("st_artwork", StationWidgetType.ARTWORK, 0, 0, 0, leftCols, artRows),
            PlacedWidget("st_saved", StationWidgetType.SAVED_TRACKS, 0, 0, artRows, leftCols, rows - artRows),
            PlacedWidget("st_collapse", StationWidgetType.COLLAPSE, 0, centerCol, 0, 1, 1),
            PlacedWidget("st_timer", StationWidgetType.TIMER_INFO, 0, centerCol + 1, 0, (centerCols - 3).coerceIn(2, 4), 1),
            PlacedWidget("st_cast", StationWidgetType.CAST, 0, rightCol - 2, 0, 1, 1),
            PlacedWidget("st_fav", StationWidgetType.FAVORITE, 0, rightCol - 1, 0, 1, 1),
            PlacedWidget("st_title", StationWidgetType.TITLE, 0, centerCol, 1, centerCols - 1, titleRows),
            PlacedWidget("st_edit", StationWidgetType.EDIT_STATION, 0, rightCol - 1, 1, 1, titleRows),
            PlacedWidget("st_track", StationWidgetType.TRACK_PILL, 0, centerCol, trackStartRow, centerCols, trackRows),
            PlacedWidget("st_wave", StationWidgetType.WAVEFORM, 0, centerCol, waveStartRow, centerCols, waveRows),
            PlacedWidget("st_vol", StationWidgetType.VOLUME, 0, centerCol, volRow, centerCols, 1),
            PlacedWidget("st_mode", StationWidgetType.MODE_SWITCHER, 0, centerCol, rows - 1, centerCols, 1),
            PlacedWidget("st_lyrics", StationWidgetType.LYRICS, 0, rightCol, 0, rightCols, lyricsRows),
            PlacedWidget("st_history", StationWidgetType.TRACK_HISTORY, 0, rightCol, lyricsRows, rightCols, rows - lyricsRows)
        )
        widgets.addStationTransportRow(page = 0, startCol = centerCol, widthCols = centerCols, row = ctrlRow, rowSpan = ctrlRows)

        val infoCols = minOf(cols, 10)
        widgets += PlacedWidget("st_info", StationWidgetType.INFO, 1, (cols - infoCols) / 2, 0, infoCols, rows)
        return widgets
    }

    private fun buildMultiPanelRecordingWidgets(spec: GridSpec): List<PlacedWidget<RecordingWidgetType>> {
        val cols = spec.columns
        val rows = spec.rows
        val centerCols = (cols / 3).coerceIn(6, 8)
        val leftCols = (cols - centerCols) / 2
        val rightCols = cols - leftCols - centerCols
        val centerCol = leftCols
        val rightCol = leftCols + centerCols

        val artRows = minOf(leftCols, (rows * 0.58f).toInt()).coerceIn(4, rows - 3)
        val lyricsRows = (rows / 2).coerceIn(3, rows - 3)
        val titleRows = if (rows >= 11) 2 else 1
        val ctrlRows = if (rows >= 12) 2 else 1
        val trackRow = 1 + titleRows
        val seekRow = trackRow + 1
        val waveStartRow = seekRow + 1
        val ctrlRow = rows - 1 - ctrlRows
        val volRow = ctrlRow - 1
        val waveRows = (volRow - waveStartRow).coerceIn(1, 3)

        val widgets = mutableListOf(
            PlacedWidget("rec_artwork", RecordingWidgetType.ARTWORK, 0, 0, 0, leftCols, artRows),
            PlacedWidget("rec_note", RecordingWidgetType.NOTE, 0, 0, artRows, leftCols, rows - artRows),
            PlacedWidget("rec_collapse", RecordingWidgetType.COLLAPSE, 0, centerCol, 0, 1, 1),
            PlacedWidget("rec_speed", RecordingWidgetType.SPEED, 0, rightCol - 2, 0, 1, 1),
            PlacedWidget("rec_goto", RecordingWidgetType.GO_TO_RECORDING, 0, rightCol - 1, 0, 1, 1),
            PlacedWidget("rec_title", RecordingWidgetType.TITLE, 0, centerCol, 1, centerCols, titleRows),
            PlacedWidget("rec_track", RecordingWidgetType.TRACK_PILL, 0, centerCol, trackRow, centerCols, 1),
            PlacedWidget("rec_r5", RecordingWidgetType.REWIND, 0, centerCol, seekRow, 1, 1),
            PlacedWidget("rec_seek", RecordingWidgetType.SEEK_BAR, 0, centerCol + 1, seekRow, centerCols - 2, 1),
            PlacedWidget("rec_f5", RecordingWidgetType.FORWARD, 0, rightCol - 1, seekRow, 1, 1),
            PlacedWidget("rec_wave", RecordingWidgetType.WAVEFORM, 0, centerCol, waveStartRow, centerCols, waveRows),
            PlacedWidget("rec_vol", RecordingWidgetType.VOLUME, 0, centerCol, volRow, centerCols, 1),
            PlacedWidget("rec_mode", RecordingWidgetType.MODE_SWITCHER, 0, centerCol, rows - 1, centerCols, 1),
            PlacedWidget("rec_lyrics", RecordingWidgetType.LYRICS, 0, rightCol, 0, rightCols, lyricsRows),
            PlacedWidget("rec_history", RecordingWidgetType.TRACK_HISTORY, 0, rightCol, lyricsRows, rightCols, rows - lyricsRows)
        )
        widgets.addRecordingTransportRow(page = 0, startCol = centerCol, widthCols = centerCols, row = ctrlRow, rowSpan = ctrlRows)

        val infoCols = minOf(cols, 10)
        widgets += PlacedWidget("rec_info", RecordingWidgetType.INFO, 1, (cols - infoCols) / 2, 0, infoCols, rows)
        return widgets
    }
}
