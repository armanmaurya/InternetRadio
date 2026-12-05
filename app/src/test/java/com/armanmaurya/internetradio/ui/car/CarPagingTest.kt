package com.armanmaurya.internetradio.ui.car

import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.model.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Test

class CarPagingTest {

    @Test
    fun `an empty list still has one page`() {
        assertEquals(1, pageCount(itemCount = 0, pageSize = 6))
    }

    @Test
    fun `pages round up to fit the last partial page`() {
        assertEquals(1, pageCount(itemCount = 6, pageSize = 6))
        assertEquals(2, pageCount(itemCount = 7, pageSize = 6))
        assertEquals(3, pageCount(itemCount = 13, pageSize = 6))
        assertEquals(2, pageCount(itemCount = 19, pageSize = 18))
    }

    @Test
    fun `page size is columns times rows`() {
        assertEquals(6, CarGrid(columns = 6, rows = 1).pageSize)
        assertEquals(9, CarGrid(columns = 3, rows = 3).pageSize)
        assertEquals(40, CarGrid(columns = 8, rows = 5).pageSize)
    }

    @Test
    fun `grids are kept within one and the most across and down`() {
        assertEquals(CarGrid(1, 1), CarGrid.of(columns = 0, rows = -2))
        assertEquals(CarGrid(CarGrid.MAX_COLUMNS, CarGrid.MAX_ROWS), CarGrid.of(columns = 20, rows = 9))
        assertEquals(CarGrid(4, 2), CarGrid.of(columns = 4, rows = 2))
    }

    @Test
    fun `each way the screen is turned has its own grid`() {
        val settings = CarModeSettings(landscapeGrid = CarGrid(6, 2), portraitGrid = CarGrid(3, 3))
        assertEquals(CarGrid(6, 2), settings.grid(portrait = false))
        assertEquals(CarGrid(3, 3), settings.grid(portrait = true))
    }

    @Test
    fun `defaults are one row of six in landscape and three by three in portrait`() {
        assertEquals(CarGrid(6, 1), CarModeSettings().landscapeGrid)
        assertEquals(CarGrid(3, 3), CarModeSettings().portraitGrid)
    }

    @Test
    fun `presets keep their places when the library sorts by play history`() {
        // Playing a station changes when it was last played, which would move it under your finger.
        assertEquals(LibrarySortOption.CUSTOM, CarModeViewModel.presetOrder(LibrarySortOption.RECENTLY_PLAYED))
        assertEquals(LibrarySortOption.CUSTOM, CarModeViewModel.presetOrder(LibrarySortOption.LEAST_RECENTLY_PLAYED))
    }

    private fun stations(vararg ids: String) = ids.map {
        RadioStation(
            changeUuid = "", stationUuid = it, name = it, url = "", urlResolved = "", homepage = "",
            favicon = "", tags = emptyList(), country = "", countryCode = "", state = "",
            iso3166_2 = null, language = "", languageCodes = emptyList(), votes = 0, lastChangeTime = "",
            codec = "", bitrate = 0, lastCheckOk = true, lastCheckTime = "", lastCheckOkTime = "",
            lastLocalCheckTime = "", clickTimestamp = "", clickCount = 0, clickTrend = 0, sslError = false,
            geoLat = null, geoLong = null, geoDistance = null, hasExtendedInfo = false
        )
    }
    private fun List<RadioStation>.ids() = map { it.stationUuid }

    @Test
    fun `moving a preset forward shifts the ones in between back`() {
        val moved = CarModeViewModel.movePreset(stations("a", "b", "c", "d"), uuid = "a", toIndex = 2)
        assertEquals(listOf("b", "c", "a", "d"), moved.ids())
    }

    @Test
    fun `moving a preset back shifts the ones in between forward`() {
        val moved = CarModeViewModel.movePreset(stations("a", "b", "c", "d"), uuid = "d", toIndex = 0)
        assertEquals(listOf("d", "a", "b", "c"), moved.ids())
    }

    @Test
    fun `a preset can be moved to the last place`() {
        val moved = CarModeViewModel.movePreset(stations("a", "b", "c"), uuid = "a", toIndex = 2)
        assertEquals(listOf("b", "c", "a"), moved.ids())
    }

    @Test
    fun `moving a station that is gone changes nothing`() {
        val list = stations("a", "b")
        assertEquals(list, CarModeViewModel.movePreset(list, uuid = "x", toIndex = 0))
    }

    @Test
    fun `presets follow every other library sort`() {
        listOf(
            LibrarySortOption.NAME_A_Z,
            LibrarySortOption.NAME_Z_A,
            LibrarySortOption.RECENTLY_ADDED,
            LibrarySortOption.OLDEST_ADDED,
            LibrarySortOption.CUSTOM
        ).forEach { assertEquals(it, CarModeViewModel.presetOrder(it)) }
    }
}
