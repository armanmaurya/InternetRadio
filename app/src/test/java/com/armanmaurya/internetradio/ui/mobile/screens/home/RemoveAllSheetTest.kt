package com.armanmaurya.internetradio.ui.mobile.screens.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.StationSyncBadge
import com.armanmaurya.internetradio.ui.mobile.screens.home.tabs.library.RemoveAllSheet
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp")
class RemoveAllSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(syncOn: Boolean) = compose.setContent {
        RemoveAllSheet(
            count = 24,
            syncOn = syncOn,
            onRemove = { events += if (it) "everywhere" else "device" },
            onDismiss = { events += "cancel" }
        )
    }

    @Test
    fun `with sync on, the user can remove them from this device only`() {
        show(syncOn = true)
        compose.onNodeWithText("Remove all 24 stations?").assertIsDisplayed()
        compose.onNodeWithText("Remove from this device only").performClick()
        compose.waitForIdle()
        assertEquals("device", events.last())
        assertEquals(1, events.count { it != "cancel" })
    }

    @Test
    fun `with sync on, the user can remove them everywhere`() {
        show(syncOn = true)
        compose.onNodeWithText("Remove everywhere").performClick()
        compose.waitForIdle()
        assertEquals("everywhere", events.last())
        assertEquals(1, events.count { it != "cancel" })
    }

    @Test
    fun `with sync off, it only asks to confirm`() {
        show(syncOn = false)
        compose.onNodeWithText("Remove everywhere").assertDoesNotExist()
        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()
        assertEquals("everywhere", events.last())
        assertEquals(1, events.count { it != "cancel" })
    }

    @Test
    fun `only stations that aren't synced get a badge`() {
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                StationSyncBadge(StationSyncStatus.SYNCED, tint = Color.Gray)
                StationSyncBadge(StationSyncStatus.DEVICE_ONLY, tint = Color.Gray)
                StationSyncBadge(StationSyncStatus.ACCOUNT_FULL, tint = Color.Gray)
            }
        }
        compose.onNodeWithContentDescription("Synced to account").assertDoesNotExist()
        compose.onNodeWithContentDescription("This device only").assertIsDisplayed()
        compose.onNodeWithContentDescription("Not synced: account is full").assertIsDisplayed()
    }
}
