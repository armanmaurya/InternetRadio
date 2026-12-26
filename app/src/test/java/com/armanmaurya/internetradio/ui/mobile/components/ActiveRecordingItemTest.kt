package com.armanmaurya.internetradio.ui.mobile.components

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toDomain
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingSession
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ActiveRecordingItemTest {

    @get:Rule
    val compose = createComposeRule()

    private val seconds = MutableStateFlow(754L)
    private val reconnecting = MutableStateFlow(false)
    private val events = mutableListOf<String>()

    @Test
    fun `it counts up, says when it reconnects, and can only be stopped`() {
        val station = StationEntity(stationUuid = "a", name = "Station", url = "http://a").toDomain()
        val recording = RecordingFile(
            fileName = "show.mp3",
            file = File("/recordings/Station/show.mp3"),
            uri = Uri.parse("content://recordings/show"),
            lastModified = 0L,
            sizeBytes = 1024L,
            activeSession = RecordingSession(station, durationSeconds = seconds, isReconnecting = reconnecting)
        )
        compose.setContent {
            MaterialTheme {
                RecordingFileItem(
                    recording = recording,
                    onClick = { events += "play" },
                    onLongClick = { events += "select" },
                    onDelete = { events += "delete" },
                    onStopRecording = { events += "stop $it" }
                )
            }
        }
        compose.onNodeWithText("Recording • 12:34").assertIsDisplayed()
        seconds.value = 755L
        compose.onNodeWithText("Recording • 12:35").assertIsDisplayed()
        reconnecting.value = true
        compose.onNodeWithText("Reconnecting…").assertIsDisplayed()

        compose.onNodeWithText("show.mp3").performClick()
        compose.onNodeWithText("show.mp3").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("More options").assertDoesNotExist()
        compose.onNodeWithContentDescription("Stop Recording").performClick()
        assertEquals(listOf("stop a"), events)
    }
}
