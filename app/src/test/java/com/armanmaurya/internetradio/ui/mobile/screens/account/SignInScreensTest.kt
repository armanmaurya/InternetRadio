package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.AccountCard
import com.armanmaurya.internetradio.ui.shared.viewmodels.DeleteAccountUiState
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInError
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp")
class SignInScreensTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `send code is enabled once the email is valid`() {
        var sent = false
        compose.setContent {
            var state by remember { mutableStateOf(SignInUiState()) }
            SignInScreen(
                uiState = state,
                onEmailChange = { state = state.copy(email = it) },
                onSendCode = { sent = true },
                onBackClick = {}
            )
        }
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("me@mail.com")
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        assertTrue(sent)
    }

    @Test
    fun `code step shows the email, countdown and error, and accepts typing`() {
        var typed = ""
        compose.setContent {
            VerifyCodeScreen(
                uiState = SignInUiState(email = "me@mail.com", error = SignInError.WrongCode, resendSeconds = 12),
                onCodeChange = { typed = it },
                onVerify = {},
                onResend = {},
                onBackClick = {}
            )
        }
        compose.onNodeWithText("me@mail.com").assertIsDisplayed()
        compose.onNodeWithText("That code isn't right. Try again.").assertIsDisplayed()
        compose.onNodeWithText("Resend code in 00:12").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("482913")
        assertEquals("482913", typed)
    }

    @Test
    fun `connection problems and long waits are explained`() {
        var error by mutableStateOf<CloudError>(CloudError.Offline)
        compose.setContent {
            SignInScreen(
                uiState = SignInUiState(email = "me@mail.com", error = SignInError.Cloud(error)),
                onEmailChange = {},
                onSendCode = {},
                onBackClick = {}
            )
        }
        compose.onNodeWithText("Couldn't reach the server. Check your connection and try again.").assertIsDisplayed()
        error = CloudError.TooManyRequests(300)
        compose.onNodeWithText("Too many requests. Try again in 05:00.").assertIsDisplayed()
    }

    @Test
    fun `a complete code can be tried again after a connection problem`() {
        var retried = false
        compose.setContent {
            VerifyCodeScreen(
                uiState = SignInUiState(
                    email = "me@mail.com", code = "482913", error = SignInError.Cloud(CloudError.Offline)
                ),
                onCodeChange = {},
                onVerify = { retried = true },
                onResend = {},
                onBackClick = {}
            )
        }
        compose.onNodeWithText("Try again").performClick()
        assertTrue(retried)
    }

    private val account = Account("u1", "me@mail.com")

    @Test
    fun `account card opens the account only when signed in`() {
        var state by mutableStateOf<AccountState>(AccountState.SignedOut)
        val opened = mutableListOf<String>()
        compose.setContent {
            AccountCard(state, onSignInClick = { opened += "sign in" }, onAccountClick = { opened += "account" })
        }
        compose.onNodeWithText("Sign in").performClick()
        state = AccountState.SignedIn(account)
        compose.onNodeWithText("me@mail.com").performClick()
        state = AccountState.LoginExpired(account)
        compose.onNodeWithText("Sign in again to keep syncing").performClick()
        assertEquals(listOf("sign in", "account", "sign in"), opened)
    }

    @Test
    fun `signing out and deleting the account need confirming`() {
        val done = mutableListOf<String>()
        compose.setContent {
            AccountScreen(
                email = "me@mail.com",
                deleteState = DeleteAccountUiState(error = CloudError.Offline),
                syncState = StationSyncState.Off,
                backupFailed = false,
                onSyncEnabledChange = {},
                onSyncNow = {},
                onFixIds = {},
                onAddStations = {},
                onReplaceStations = {},
                onDontSync = {},
                onBackupFailureShown = {},
                onLinkTv = {},
                onSignOut = { done += "sign out" },
                onDeleteAccount = { done += "delete" },
                onDeleteErrorShown = {},
                onBackClick = {}
            )
        }
        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Sign out?").assertIsDisplayed()
        assertEquals(emptyList<String>(), done)
        compose.onAllNodesWithText("Sign out").onLast().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Delete account").performClick()
        compose.onNodeWithText("Couldn't reach the server. Check your connection and try again.").assertIsDisplayed()
        assertEquals(listOf("sign out"), done)
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf("sign out", "delete"), done)
    }
}
