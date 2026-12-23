package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.domain.model.PlaybackSession
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationRecordingsWidgetTest {

    @Test
    fun `station recordings widget is registered as a panel`() {
        val widget = StationWidgetRegistry.byType[StationWidgetType.STATION_RECORDINGS]
        assertEquals(WidgetCategory.PANELS, widget?.category)
    }

    @Test
    fun `station data defaults to loading recordings`() {
        val data = StationPlayerData(session = MutableStateFlow(PlaybackSession()))
        assertNull(data.stationRecordings.value)
    }
}
