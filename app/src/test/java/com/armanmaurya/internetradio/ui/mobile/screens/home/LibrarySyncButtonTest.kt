package com.armanmaurya.internetradio.ui.mobile.screens.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.ui.mobile.screens.home.tabs.library.LibraryContent
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeStationSyncRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.emptyLibraryViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.librarySyncViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class LibrarySyncButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(sync: FakeStationSyncRepository) {
        val library = emptyLibraryViewModel()
        val syncViewModel = librarySyncViewModel(sync)
        compose.setContent {
            MaterialTheme {
                LibraryContent(
                    onStationClick = { _, _, _ -> },
                    onEditStation = {},
                    viewModel = library,
                    syncViewModel = syncViewModel
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `the button syncs, shows it is syncing, and says why it failed`() {
        val sync = FakeStationSyncRepository()
        show(sync)
        compose.mainClock.autoAdvance = false // The loading indicator never settles.
        compose.onNodeWithContentDescription("Sync now").performClick()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1, sync.syncs)
        compose.onNodeWithContentDescription("Syncing…").assertIsDisplayed()

        sync.answer.complete(StationSyncResult.Failed(CloudError.Offline))
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Sync now").assertIsDisplayed()
        compose.onNodeWithText("You're offline. It will sync when you're back online.").assertIsDisplayed()
    }

    @Test
    fun `pulling down syncs`() {
        val sync = FakeStationSyncRepository()
        show(sync)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1, sync.syncs)
    }

    @Test
    fun `with sync off there is no button and pulling does nothing`() {
        val sync = FakeStationSyncRepository(on = false)
        show(sync)
        compose.onNodeWithContentDescription("Sync now").assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(0, sync.syncs)
    }
}
