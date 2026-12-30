package com.armanmaurya.internetradio.ui.mobile.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.ui.mobile.screens.account.AccountScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.AccountCard
import com.armanmaurya.internetradio.ui.shared.viewmodels.DeleteAccountUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class AccountTransitionTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController
    private var pushing by mutableStateOf(true)

    private fun show() {
        compose.setContent {
            nav = rememberNavController()
            SharedTransitionLayout {
                val shared = this
                NavHost(nav, "settings", Modifier.fillMaxSize()) {
                    composable(
                        "settings",
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None }
                    ) {
                        val transition = AccountTransition.forSettings(
                            shared, this, pushOnEnter = pushing, pushOnExit = pushing
                        )
                        Column(Modifier.fillMaxSize()) {
                            Text("Title", transition.above.testTag("title"))
                            AccountCard(
                                state = AccountState.SignedIn(Account("u1", "me@mail.com")),
                                onSignInClick = {},
                                onAccountClick = {},
                                modifier = transition.container,
                                iconModifier = transition.icon.testTag("cardIcon")
                            )
                            Text("Appearance", transition.below.testTag("below"))
                        }
                    }
                    composable("account", enterTransition = { fadeIn() }, popExitTransition = { fadeOut() }) {
                        val transition = AccountTransition.forAccount(shared, this)
                        AccountScreen(
                            email = "me@mail.com",
                            deleteState = DeleteAccountUiState(),
                            syncState = StationSyncState.Off,
                            onSyncEnabledChange = {},
                            onSyncNow = {},
                            onFixIds = {},
                            onLinkTv = {},
                            onSignOut = {},
                            onDeleteAccount = {},
                            onReviewSync = {},
                            onDeleteErrorShown = {},
                            onBackClick = {},
                            transition = AccountTransitionModifiers(
                                transition.container, transition.icon.testTag("screenIcon")
                            )
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** In dp, and not cut off at the edges of the screen. */
    private fun place(tag: String): Rect = with(compose.density) {
        val c = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates
        var root = c
        while (root.parentLayoutCoordinates != null) root = root.parentLayoutCoordinates!!
        val r = root.localBoundingBoxOf(c, clipBounds = false)
        Rect(r.left / density, r.top / density, r.right / density, r.bottom / density)
    }

    private fun go(action: () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread(action)
        compose.mainClock.advanceTimeBy(150)
    }

    private fun settle() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun `the icon travels and settings are pushed away, and come back`() {
        show()
        val icon = place("cardIcon")
        val below = place("below")
        assertEquals(56f, icon.width, 1f)

        go { nav.navigate("account") }
        val opening = place("screenIcon")
        assertTrue("icon $opening", opening.width > 57f && opening.width < 95f && opening.left > icon.left)
        assertTrue("below ${place("below")}", place("below").top > below.top + 20f)
        assertTrue("title ${place("title")}", place("title").top < 0f)

        settle()
        assertEquals(96f, place("screenIcon").width, 1f)
        assertEquals(180f, place("screenIcon").center.x, 1f)
        compose.onNodeWithText("Appearance").assertDoesNotExist()

        go { nav.popBackStack() }
        val closing = place("cardIcon")
        assertTrue("icon $closing", closing.width > 57f && closing.width < 95f)
        assertTrue("below ${place("below")}", place("below").top > below.top + 20f)

        settle()
        assertEquals(icon, place("cardIcon"))
        assertEquals(below, place("below"))
        compose.onNodeWithText("Link a TV").assertDoesNotExist()
    }

    @Test
    fun `other screens don't push settings apart`() {
        pushing = false
        show()
        val below = place("below")
        go { nav.navigate("account") }
        assertEquals(below, place("below"))
    }
}
