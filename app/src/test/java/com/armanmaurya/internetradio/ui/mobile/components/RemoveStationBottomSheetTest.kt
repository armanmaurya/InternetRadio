package com.armanmaurya.internetradio.ui.mobile.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.ui.shared.viewmodels.PendingStationRemoval
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp")
class RemoveStationBottomSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private var removal by mutableStateOf(
        PendingStationRemoval("station-a", "Jazz FM", scheduleCount = 0, savedSongCount = 1, hasShortcut = false)
    )

    private fun show() = compose.setContent {
        RemoveStationBottomSheet(
            removal, onDismissRequest = { events += "dismissed" }, onConfirm = { events += "confirmed" }
        )
    }

    @Test
    fun `the sheet names the saved songs that go too`() {
        show()
        compose.onNodeWithText("This station has 1 saved track. It will be deleted too.").assertIsDisplayed()

        removal = removal.copy(savedSongCount = 12)
        compose.onNodeWithText("This station has 12 saved tracks. They will be deleted too.").assertIsDisplayed()
    }

    @Test
    fun `songs and schedules are named together`() {
        removal = removal.copy(savedSongCount = 2, scheduleCount = 1)
        show()
        compose.onNodeWithText("This station has 2 saved tracks. They will be deleted too. This station has 1", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `nothing is removed before the user confirms`() {
        show()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()
        // The sheet closes first, then the station goes.
        assertEquals(listOf("dismissed", "confirmed"), events)
    }
}
