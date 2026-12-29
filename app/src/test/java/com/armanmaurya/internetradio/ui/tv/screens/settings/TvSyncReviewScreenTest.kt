package com.armanmaurya.internetradio.ui.tv.screens.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeStationSyncRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.SyncReviewViewModel
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvSyncReviewScreenTest {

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

    private fun row(text: String) =
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText(text)), useUnmergedTree = true)

    private fun press(text: String) {
        row(text).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test
    fun `a station opens its two versions, and nothing is settled until Apply`() {
        sync.conflicts.value = listOf(changed, removed)
        val viewModel = SyncReviewViewModel(sync)
        compose.setContent { TvInternetRadioTheme { TvSyncReviewScreen(viewModel, onClose = { closed++ }) } }
        compose.waitForIdle()
        row("Apply").assertIsFocused()

        press("My Jazz")
        compose.onNodeWithText("Name: My Jazz", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Name: Jazz FM", useUnmergedTree = true).assertIsDisplayed()
        press("Account")
        row("My Jazz").assertIsFocused()

        press("My Rock")
        compose.onNodeWithText("2 saved tracks", substring = true, useUnmergedTree = true).assertIsDisplayed()
        press("Keep station")
        assertTrue(sync.choices.isEmpty())

        press("Apply")
        assertEquals(listOf(setOf(StationField.NAME), emptySet()), sync.choices.map { it.fromAccount })
        assertTrue(sync.choices.none { it.remove })
        assertEquals(1, closed)
    }
}
