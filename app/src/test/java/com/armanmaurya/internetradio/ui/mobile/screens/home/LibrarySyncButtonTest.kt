package com.armanmaurya.internetradio.ui.mobile.screens.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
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

    private var reviews = 0

    private fun show(sync: FakeStationSyncRepository) {
        val library = emptyLibraryViewModel()
        val syncViewModel = librarySyncViewModel(sync)
        compose.setContent {
            MaterialTheme {
                LibraryContent(
                    onStationClick = { _, _, _ -> },
                    onEditStation = {},
                    viewModel = library,
                    syncViewModel = syncViewModel,
                    onReviewSync = { reviews++ }
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `stations to review have a banner until none are left`() {
        val sync = FakeStationSyncRepository()
        sync.state.value = StationSyncState.On(syncing = false, lastSyncedAt = 1, error = null, conflicts = 3)
        show(sync)
        compose.onNodeWithText("Changes on this device aren't sent until you review them.").assertIsDisplayed()
        compose.onNodeWithText("3 stations to review").performClick()
        assertEquals(1, reviews)
        sync.state.value = StationSyncState.On(syncing = false, lastSyncedAt = 1, error = null)
        compose.waitForIdle()
        compose.onNodeWithText("3 stations to review").assertDoesNotExist()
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
    fun `the button opens the review if a sync needs one`() {
        val sync = FakeStationSyncRepository()
        sync.answer.complete(StationSyncResult.NeedsReview)
        show(sync)
        compose.onNodeWithContentDescription("Sync now").performClick()
        compose.waitForIdle()
        assertEquals(1, reviews)
    }

    @Test
    fun `with sync off there is no button`() {
        val sync = FakeStationSyncRepository(on = false)
        show(sync)
        compose.onNodeWithContentDescription("Sync now").assertDoesNotExist()
    }
}
