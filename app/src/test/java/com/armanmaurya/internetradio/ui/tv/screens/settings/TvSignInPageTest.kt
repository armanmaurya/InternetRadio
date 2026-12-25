package com.armanmaurya.internetradio.ui.tv.screens.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.usecase.DeviceSignInState
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import com.armanmaurya.internetradio.ui.tv.components.encode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvSignInPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private val signIn = DeviceSignIn(
        "secret-1", "QFWK-XLFS", "http://localhost:8080/device",
        "http://localhost:8080/device?code=QFWKXLFS", 600, 5
    )

    private fun show(state: DeviceSignInState) = compose.setContent {
        TvInternetRadioTheme {
            TvSignInPage(
                state = state,
                signedInEmail = "me@mail.com",
                onStart = { events += "start" },
                onStop = { events += "stop" },
                onRestart = { events += "restart" },
                onUseEmail = { events += "email" },
                onDone = { events += "done" }
            )
        }
    }

    @Test
    fun `waiting shows the code, the address to type it at and the QR code`() {
        show(DeviceSignInState.Waiting(signIn))
        compose.onNodeWithText("QFWK-XLFS").assertIsDisplayed()
        compose.onNodeWithText("Or go to localhost:8080/device and enter").assertIsDisplayed()
        compose.onNodeWithContentDescription("QR code to sign in on your phone").assertIsDisplayed()
        compose.onNodeWithText("Waiting for approval…").assertIsDisplayed()
        assertEquals(listOf("start"), events)
    }

    @Test
    fun `a connection problem shows, and the code stays`() {
        show(DeviceSignInState.Waiting(signIn, CloudError.Offline))
        compose.onNodeWithText("QFWK-XLFS").assertIsDisplayed()
        compose.onNodeWithText("Still trying.", substring = true).assertIsDisplayed()
    }

    @Test
    fun `after a denial the user can get a new code`() {
        show(DeviceSignInState.Denied)
        compose.onNodeWithText("Sign-in was denied on your phone.").assertIsDisplayed()
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText("Get a new code")), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("restart", events.last())
    }

    @Test
    fun `once signed in it says who, then closes`() {
        show(DeviceSignInState.SignedIn)
        compose.onNodeWithText("Signed in as me@mail.com").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals("done", events.last())
    }

    @Test
    fun `the QR code holds the link with the code, with no margin of its own`() {
        val matrix = encode(signIn.verificationUriComplete)
        assertTrue(matrix.width >= 21)
        // A finder pattern's dark corner sits right at the edge when the margin is left out.
        assertTrue(matrix[0, 0])
    }

    @Test
    fun `addresses are shown without their scheme`() {
        assertEquals("radiocloudnetwork.com/device", "https://radiocloudnetwork.com/device/".withoutScheme())
    }
}
