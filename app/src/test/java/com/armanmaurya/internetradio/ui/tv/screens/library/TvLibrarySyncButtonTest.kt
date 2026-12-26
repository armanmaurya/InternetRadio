package com.armanmaurya.internetradio.ui.tv.screens.library

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeStationSyncRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.emptyLibraryViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.librarySyncViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvLibrarySyncButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(sync: FakeStationSyncRepository) {
        val library = emptyLibraryViewModel()
        val syncViewModel = librarySyncViewModel(sync)
        compose.setContent {
            TvInternetRadioTheme {
                LibraryScreen(
                    viewModel = library,
                    playingStationUuid = null,
                    isPlaybackActive = false,
                    onStationClick = { _, _, _ -> },
                    onAddStation = {},
                    onEditStation = {},
                    syncViewModel = syncViewModel
                )
            }
        }
        compose.waitForIdle()
    }

    private fun button(text: String) =
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText(text)), useUnmergedTree = true)

    @Test
    fun `the button keeps the focus while it syncs, then says it is done`() {
        val sync = FakeStationSyncRepository()
        show(sync)
        compose.mainClock.autoAdvance = false // The loading indicator never settles.
        button("Sync now").performSemanticsAction(SemanticsActions.RequestFocus)
        button("Sync now").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1, sync.syncs)
        button("Syncing…").assertIsFocused()

        sync.answer.complete(StationSyncResult.Synced)
        compose.mainClock.advanceTimeBy(500)
        button("Synced just now").assertIsFocused()
        compose.mainClock.advanceTimeBy(3_000)
        button("Sync now").assertIsFocused()
        compose.onNodeWithText("Add Station", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `a failed sync says why`() {
        val sync = FakeStationSyncRepository()
        show(sync)
        compose.mainClock.autoAdvance = false
        button("Sync now").performSemanticsAction(SemanticsActions.OnClick)
        sync.answer.complete(StationSyncResult.Failed(CloudError.Offline))
        compose.mainClock.advanceTimeBy(500)
        assertEquals("You're offline. It will sync when you're back online.", ShadowToast.getTextOfLatestToast())
        button("Sync now").assertIsDisplayed()
    }

    @Test
    fun `with sync off there is no button`() {
        show(FakeStationSyncRepository(on = false))
        compose.onNodeWithText("Sync now").assertDoesNotExist()
    }
}
