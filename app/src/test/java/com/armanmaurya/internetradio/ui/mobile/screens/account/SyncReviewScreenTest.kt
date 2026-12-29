package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeStationSyncRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.SyncReviewViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1200dp")
class SyncReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val sync = FakeStationSyncRepository()
    private var closed = 0
    private val changed = SyncConflict.Changed(
        "a", SyncStation("My Jazz", SyncStream("http://s")), SyncStation("Jazz FM", SyncStream("http://s")), listOf(StationField.NAME)
    )
    private val removed = SyncConflict.Removed(
        "b", SyncStation("My Rock", SyncStream("http://r")), SyncStation("Rock", SyncStream("http://r")), songs = 2
    )

    private fun show() {
        sync.conflicts.value = listOf(changed, removed)
        val viewModel = SyncReviewViewModel(sync)
        compose.setContent {
            MaterialTheme {
                SyncReviewScreen(viewModel, onClose = { closed++ }, onPlayStation = {}, playingStationUuid = null, isPlaybackActive = false)
            }
        }
        compose.waitForIdle()
    }

    private fun chip(text: String) = compose.onNode(hasText(text) and hasClickAction() and !hasText("Name"))

    @Test
    fun `both versions are shown, and what would go with a removed station`() {
        show()
        compose.onNodeWithText("My Jazz  →  Jazz FM", substring = true).assertIsDisplayed()
        chip("This device").assertIsSelected()
        compose.onNodeWithText("Name: Rock → My Rock").assertIsDisplayed()
        compose.onNodeWithText("2 saved tracks on this device go with the station").assertIsDisplayed()
        chip("Keep station").assertIsSelected()
    }

    @Test
    fun `it settles what the user chose and closes`() {
        show()
        chip("Account").performClick()
        chip("Remove").performClick()
        assertTrue(sync.choices.isEmpty())
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        assertEquals(setOf(StationField.NAME), sync.choices[0].fromAccount)
        assertTrue(sync.choices[1].remove)
        assertEquals(1, closed)
    }

    @Test
    fun `closing it settles nothing`() {
        show()
        chip("Remove").performClick()
        compose.onNodeWithContentDescription("Cancel").performClick()
        assertEquals(1, closed)
        assertTrue(sync.choices.isEmpty())
        assertEquals(2, sync.conflicts.value.size)
    }
}
