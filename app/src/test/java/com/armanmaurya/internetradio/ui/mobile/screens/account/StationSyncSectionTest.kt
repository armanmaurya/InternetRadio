package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp")
class StationSyncSectionTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private var state by mutableStateOf<StationSyncState>(StationSyncState.Off)

    private fun on(
        syncing: Boolean = false,
        lastSyncedAt: Long? = null,
        error: CloudError? = null,
        notSynced: Int = 0,
        accountFull: Boolean = false,
        unsyncable: Int = 0,
        songsNotSynced: Int = 0,
        songsFull: Boolean = false
    ) = StationSyncState.On(
        syncing, lastSyncedAt, error, notSynced, accountFull, unsyncable, songsNotSynced, songsFull
    )

    private fun show() = compose.setContent {
        StationSyncSection(
            state = state,
            onEnabledChange = { events += "enabled $it" },
            onSyncNow = { events += "sync now" },
            onFixIds = { events += "fix ids" },
            onReview = { events += "review" }
        )
    }

    @Test
    fun `the switch turns sync on and the status shows only while it is on`() {
        show()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        assertEquals(listOf("enabled true"), events)
        compose.onNodeWithText("Sync now").assertDoesNotExist()

        state = on(lastSyncedAt = System.currentTimeMillis())
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText("Synced just now").assertIsDisplayed()
        compose.onNodeWithText("Sync now").performClick()
        assertEquals(listOf("enabled true", "sync now"), events)
    }

    @Test
    fun `stations to review are listed with a way to open them`() {
        state = on(lastSyncedAt = 1).copy(conflicts = 2)
        show()
        compose.onNodeWithText("2 stations to review").assertIsDisplayed()
        compose.onNodeWithText("Changes on this device aren't sent until you review them.").assertIsDisplayed()
        compose.onNodeWithText("Review").performClick()
        assertEquals(listOf("review"), events)
    }

    @Test
    fun `with stations to review the status doesn't say it is synced`() {
        val synced = on(lastSyncedAt = System.currentTimeMillis())
        state = synced.copy(conflicts = 2)
        show()
        compose.onNodeWithText("Waiting for your review").assertIsDisplayed()
        compose.onNodeWithText("Synced just now").assertDoesNotExist()

        state = synced.copy(conflicts = 2, error = CloudError.Offline)
        compose.onNodeWithText("Waiting for a connection").assertIsDisplayed()

        state = synced
        compose.onNodeWithText("Synced just now").assertIsDisplayed()
    }

    @Test
    fun `the switch says what sync does`() {
        show()
        compose.onNodeWithText("Keeps your account and all your devices in sync.").assertIsDisplayed()
    }

    @Test
    fun `the status says what is going on`() {
        show()
        state = on(syncing = true)
        compose.onNodeWithText("Syncing…").assertIsDisplayed()
        compose.onNodeWithText("Sync now").assertIsNotEnabled()

        state = on(error = CloudError.Offline)
        compose.onNodeWithText("Waiting for a connection").assertIsDisplayed()

        state = on(error = CloudError.Server, notSynced = 3, accountFull = true)
        compose.onNodeWithText("Couldn't sync. It will try again.").assertIsDisplayed()
        compose.onNodeWithText("3 stations not synced: your account is full").assertIsDisplayed()

        state = on()
        compose.onNodeWithText("Not synced yet").assertIsDisplayed()
    }

    @Test
    fun `saved songs that didn't sync show below the stations`() {
        show()
        compose.onNodeWithText("Sync stations and saved tracks").assertIsDisplayed()

        state = on(notSynced = 1, songsNotSynced = 2)
        compose.onNodeWithText("1 station not synced\n2 saved tracks not synced").assertIsDisplayed()

        state = on(songsNotSynced = 1, songsFull = true)
        compose.onNodeWithText("1 saved track not synced: your account is full").assertIsDisplayed()
    }

    @Test
    fun `stations with old IDs can be fixed`() {
        state = on(unsyncable = 2)
        show()
        compose.onNodeWithText("2 stations can't sync").assertIsDisplayed()
        compose.onNodeWithText("Fix").performClick()
        assertEquals(listOf("fix ids"), events)
    }
}
