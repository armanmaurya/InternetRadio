package com.armanmaurya.internetradio.ui.car

import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.LibrarySortOption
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
    fun `page size is rows times six`() {
        assertEquals(6, CarModeSettings(gridRows = 1).pageSize)
        assertEquals(12, CarModeSettings(gridRows = 2).pageSize)
        assertEquals(18, CarModeSettings(gridRows = 3).pageSize)
    }

    @Test
    fun `rows are kept between one and three`() {
        assertEquals(1, CarModeSettings.clampRows(0))
        assertEquals(3, CarModeSettings.clampRows(7))
        assertEquals(2, CarModeSettings.clampRows(2))
    }

    @Test
    fun `presets keep their places when the library sorts by play history`() {
        // Playing a station changes when it was last played, which would move it under your finger.
        assertEquals(LibrarySortOption.CUSTOM, CarModeViewModel.presetOrder(LibrarySortOption.RECENTLY_PLAYED))
        assertEquals(LibrarySortOption.CUSTOM, CarModeViewModel.presetOrder(LibrarySortOption.LEAST_RECENTLY_PLAYED))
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
