package com.armanmaurya.internetradio.ui.mobile.screens.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.StationListCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1000dp")
class StationMenuTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(status: StationSyncStatus) = compose.setContent {
        StationListCard(
            station = station(),
            onClick = {},
            isFavorite = true,
            onToggleFavoriteClick = { events += "remove" },
            onEditClick = { events += "edit" },
            syncStatus = status,
            onDeviceOnlyChange = { events += "device only $it" }
        )
    }

    private fun station() = RadioStation(
        changeUuid = "change-a",
        stationUuid = "a",
        name = "Jazz FM",
        url = "https://example.com/a",
        urlResolved = "https://example.com/a",
        homepage = "",
        favicon = "",
        tags = emptyList(),
        country = "India",
        countryCode = "IN",
        state = "",
        iso3166_2 = null,
        language = "",
        languageCodes = emptyList(),
        votes = 0,
        lastChangeTime = "",
        codec = "MP3",
        bitrate = 128,
        lastCheckOk = true,
        lastCheckTime = "",
        lastCheckOkTime = "",
        lastLocalCheckTime = "",
        clickTimestamp = "",
        clickCount = 0,
        clickTrend = 0,
        sslError = false,
        geoLat = null,
        geoLong = null,
        geoDistance = null,
        hasExtendedInfo = false
    )

    private fun openMenu() {
        compose.onNodeWithContentDescription("More Options").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the menu shows the station's sync status and asks before keeping it here only`() {
        show(StationSyncStatus.SYNCED)
        openMenu()
        compose.onNodeWithText("Synced to account").assertIsNotEnabled()
        compose.onNodeWithText("Keep on this device only").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Keep on this device only?").assertIsDisplayed()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText("Keep here only").performClick()
        compose.waitForIdle()
        assertEquals(listOf("device only true"), events)
    }

    @Test
    fun `a device-only station syncs again without asking`() {
        show(StationSyncStatus.DEVICE_ONLY)
        compose.onNodeWithContentDescription("This device only").assertIsDisplayed()
        openMenu()
        compose.onNodeWithText("Sync this station").performClick()
        compose.waitForIdle()
        assertEquals(listOf("device only false"), events)
    }

    @Test
    fun `other items still work from the grouped menu`() {
        show(StationSyncStatus.SYNCED)
        openMenu()
        compose.onNodeWithText("Edit Station").performClick()
        compose.waitForIdle()
        assertEquals(listOf("edit"), events)
    }
}
