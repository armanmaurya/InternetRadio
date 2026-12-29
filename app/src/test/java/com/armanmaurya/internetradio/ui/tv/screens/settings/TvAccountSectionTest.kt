package com.armanmaurya.internetradio.ui.tv.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvAccountSectionTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `with stations to review the status doesn't say it is synced`() {
        val synced = StationSyncState.On(syncing = false, lastSyncedAt = System.currentTimeMillis(), error = null)
        var sync by mutableStateOf(synced.copy(conflicts = 2))
        compose.setContent {
            TvInternetRadioTheme {
                TvAccountSection(
                    account = AccountState.SignedIn(Account("id", "me@example.com")),
                    sync = sync,
                    signInFocus = FocusRequester(), signOutFocus = FocusRequester(),
                    onSignIn = {}, onSignOut = {}, onSetSync = {}, onSyncNow = {}, onFixIds = {}, onReview = {}
                )
            }
        }
        compose.onNodeWithText(
            "Waiting for your review · Changes on this device aren't sent until you review them."
        ).assertIsDisplayed()

        sync = synced
        compose.onNodeWithText("Synced just now").assertIsDisplayed()
    }
}
