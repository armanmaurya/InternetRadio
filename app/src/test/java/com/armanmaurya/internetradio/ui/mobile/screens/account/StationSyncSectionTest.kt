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
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncQuestion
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
        choice: FirstSyncQuestion? = null,
        notSynced: Int = 0,
        accountFull: Boolean = false,
        unsyncable: Int = 0
    ) = StationSyncState.On(syncing, lastSyncedAt, error, choice, notSynced, accountFull, unsyncable)

    private fun show(backupFailed: Boolean = false) = compose.setContent {
        StationSyncSection(
            email = "me@mail.com",
            state = state,
            backupFailed = backupFailed,
            onEnabledChange = { events += "enabled $it" },
            onSyncNow = { events += "sync now" },
            onFixIds = { events += "fix ids" },
            onAdd = { events += "add" },
            onReplace = { events += "replace" },
            onDontSync = { events += "don't sync" },
            onBackupFailureShown = { events += "backup failure shown" }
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
    fun `the first sync asks with the counts and offers all three answers`() {
        state = on(choice = FirstSyncQuestion(accountStations = 40, deviceStations = 12, removedByAdd = 2))
        show()
        compose.onNodeWithText("Your account already has stations").assertIsDisplayed()
        compose.onNodeWithText("This phone has 12 stations, and me@mail.com has 40.").assertIsDisplayed()
        compose.onNodeWithText(
            "Stations on both keep the account's version. 2 stations you removed on other devices will be removed here."
        ).assertIsDisplayed()

        compose.onNodeWithText("Add this phone's stations").assertIsDisplayed()
        compose.onNodeWithText("Replace with the account's").assertIsDisplayed()
        // Choosing closes the sheet first; "Choose" opens it again.
        compose.onNodeWithText("Don't sync").performClick()
        compose.waitForIdle()
        assertEquals(listOf("don't sync"), events)
        compose.onNodeWithText("Add this phone's stations").assertDoesNotExist()
        compose.onNodeWithText("Choose").performClick()
        compose.onNodeWithText("Add this phone's stations").performClick()
        compose.waitForIdle()
        assertEquals(listOf("don't sync", "add"), events)
    }

    @Test
    fun `stations with old IDs can be fixed`() {
        state = on(unsyncable = 2)
        show()
        compose.onNodeWithText("2 stations can't sync").assertIsDisplayed()
        compose.onNodeWithText("Fix").performClick()
        assertEquals(listOf("fix ids"), events)
    }

    @Test
    fun `a failed backup is reported`() {
        state = on()
        show(backupFailed = true)
        compose.onNodeWithText("Couldn't save the backup, so nothing was replaced.").assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        assertEquals(listOf("backup failure shown"), events)
    }
}
