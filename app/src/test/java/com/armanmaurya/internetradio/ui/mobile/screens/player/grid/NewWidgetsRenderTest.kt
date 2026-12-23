package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.net.Uri
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.domain.model.RecordingFile
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class NewWidgetsRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private var toggles = 0
    private val stationData = StationPlayerData(
        session = MutableStateFlow(PlaybackSession()),
        onTogglePlayPause = { toggles++ }
    )
    private val recordingData = RecordingPlayerData(
        currentRecording = MutableStateFlow<RecordingFile?>(null),
        folderArtworkUri = MutableStateFlow<Uri?>(null),
        onTogglePlayPause = { toggles++ }
    )

    private val names = listOf(
        "DIGITAL_CLOCK", "STACKED_CLOCK", "ANALOG_CLOCK", "MINIMAL_CLOCK", "VINYL",
        "SPEAKERS", "CASSETTE", "DANCING_PET"
    )

    /** Renders each widget at its minimum and default size with every toggle on, then its preview. */
    private fun <T : Enum<T>, D> renderAll(widgets: List<PlayerWidget<T, D>>, data: D) {
        var shown by mutableStateOf(widgets.first() to false)
        compose.setContent {
            MaterialTheme {
                SharedTransitionLayout {
                    val (widget, isMinimum) = shown
                    val cols = if (isMinimum) widget.minColSpan else widget.defaultColSpan
                    val rows = if (isMinimum) widget.minRowSpan else widget.defaultRowSpan
                    val placed = PlacedWidget(
                        id = "w", type = widget.type, page = 0, col = 0, row = 0,
                        colSpan = cols, rowSpan = rows,
                        settings = widget.settings.filterIsInstance<WidgetSetting.Toggle>()
                            .associate { it.key to "true" }
                    )
                    Box(Modifier.size((cols * 55).dp, (rows * 59).dp)) {
                        with(widget) { Content(placed, data) }
                    }
                    Box(Modifier.size(120.dp)) { widget.Preview() }
                }
            }
        }
        widgets.forEach { widget ->
            listOf(true, false).forEach { isMinimum ->
                shown = widget to isMinimum
                compose.waitForIdle()
            }
        }
    }

    @Test
    fun `new widgets render in the station player`() {
        val widgets = StationWidgetRegistry.widgets.filter { it.type.name in names }
        assertEquals(names.size, widgets.size)
        renderAll(widgets, stationData)
    }

    @Test
    fun `new widgets render in the recording player`() {
        val widgets = RecordingWidgetRegistry.widgets.filter { it.type.name in names }
        assertEquals(names.size, widgets.size)
        renderAll(widgets, recordingData)
    }

    @Test
    fun `tapping the record toggles playback`() {
        val vinyl = StationWidgetRegistry.byType.getValue(StationWidgetType.VINYL)
        compose.setContent {
            MaterialTheme {
                SharedTransitionLayout {
                    Box(Modifier.size(220.dp)) {
                        with(vinyl) {
                            Content(PlacedWidget("v", StationWidgetType.VINYL, 0, 0, 0, 4, 4), stationData)
                        }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Play").assertIsDisplayed().performClick()
        assertEquals(1, toggles)
    }
}
