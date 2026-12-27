package com.armanmaurya.internetradio.ui.tv.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import com.armanmaurya.internetradio.ui.shared.viewmodels.PendingStationRemoval
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvRemoveStationDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Before
    fun setUp() = compose.setContent {
        TvInternetRadioTheme {
            TvRemoveStationDialog(
                PendingStationRemoval("station-a", "Jazz FM", scheduleCount = 0, savedSongCount = 3, hasShortcut = false),
                onConfirm = { events += "confirmed" },
                onDismiss = { events += "dismissed" }
            )
        }
    }

    private fun row(text: String) =
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText(text)), useUnmergedTree = true)

    @Test
    fun `it names the songs that go too, and starts on Cancel`() {
        compose.onNodeWithText("This station has 3 saved tracks. They will be deleted too.").assertIsDisplayed()
        row("Cancel").assertIsFocused()
        row("Cancel").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("dismissed"), events)
    }

    @Test
    fun `Remove confirms`() {
        row("Remove").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("confirmed"), events)
    }
}
