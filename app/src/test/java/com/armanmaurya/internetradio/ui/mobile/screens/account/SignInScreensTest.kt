package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.AccountCard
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
        compose.onNodeWithText("Send code").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("me@mail.com")
        compose.onNodeWithText("Send code").assertIsEnabled().performClick()
        assertTrue(sent)
    }

    @Test
    fun `code step shows the email, countdown and error, and accepts typing`() {
        var typed = ""
        compose.setContent {
            VerifyCodeScreen(
                uiState = SignInUiState(email = "me@mail.com", isCodeWrong = true, resendSeconds = 12),
                onCodeChange = { typed = it },
                onVerify = {},
                onResend = {},
                onBackClick = {}
            )
        }
        compose.onNodeWithText("We sent a 6-digit code to me@mail.com").assertIsDisplayed()
        compose.onNodeWithText("That code isn't right. Try again.").assertIsDisplayed()
        compose.onNodeWithText("Resend code in 12s").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("482913")
        assertEquals("482913", typed)
    }

    @Test
    fun `account card opens sign in, then offers sign out`() {
        var email by mutableStateOf<String?>(null)
        compose.setContent {
            AccountCard(
                signedInEmail = email,
                onSignInClick = { email = "me@mail.com" },
                onSignOut = { email = null }
            )
        }
        compose.onNodeWithText("Sign in").performClick()
        compose.onNodeWithText("me@mail.com").performClick()
        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Sign in").assertIsDisplayed()
    }
}
