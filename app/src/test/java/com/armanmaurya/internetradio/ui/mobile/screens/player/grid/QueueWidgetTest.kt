package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.QueueContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class QueueWidgetTest {

    @get:Rule
    val compose = createComposeRule()

    private val played = mutableListOf<Int>()

    private fun setQueue(stations: List<RadioStation>, currentIndex: Int, isStrip: Boolean = false) {
        compose.setContent {
            MaterialTheme {
                Box(modifier = if (isStrip) Modifier.height(59.dp) else Modifier) {
                    QueueContent(
                        stations = stations,
                        currentIndex = currentIndex,
                        isStrip = isStrip,
                        onPlayIndex = { played += it }
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `tapping a station plays its index`() {
        setQueue(stations(3), currentIndex = 0)
        compose.onNodeWithTag("queue_item_2").performClick()
        assertEquals(listOf(2), played)
    }

    @Test
    fun `tapping the current station does nothing`() {
        setQueue(stations(3), currentIndex = 1)
        compose.onNodeWithTag("queue_item_1").performClick()
        assertEquals(emptyList<Int>(), played)
    }

    @Test
    fun `duplicate stations render and only current index is selected`() {
        setQueue(listOf(station(7), station(7)), currentIndex = 1)
        compose.onNodeWithTag("queue_item_1").assertIsSelected()
        compose.onNodeWithTag("queue_item_0").assertIsNotSelected()
    }

    @Test
    fun `opens at the current station`() {
        setQueue(stations(50), currentIndex = 40)
        compose.onNodeWithTag("queue_item_40").assertIsDisplayed()
    }

    @Test
    fun `blank favicon shows fallback icon`() {
        setQueue(stations(1), currentIndex = 0)
        compose.onNodeWithTag("queue_fallback_0", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `strip mode plays tapped index`() {
        setQueue(stations(3), currentIndex = 0, isStrip = true)
        compose.onNodeWithTag("queue_item_2").performClick()
        assertEquals(listOf(2), played)
    }

    private fun stations(count: Int) = List(count) { station(it) }

    private fun station(id: Int) = RadioStation(
        changeUuid = "change-$id",
        stationUuid = "station-$id",
        name = "Station $id",
        url = "https://example.com/$id",
        urlResolved = "https://example.com/$id",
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
}
