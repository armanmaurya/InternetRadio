package com.armanmaurya.internetradio.ui.car

import com.armanmaurya.internetradio.domain.model.CarGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarGridFitTest {

    @Test
    fun `upright phones fit three across and three down`() {
        // 360 x 780 (most Android phones), 393 x 873 (Pixel 8), 412 x 892 (Pixel 7 Pro).
        assertEquals(CarGrid(3, 3), CarScreen(360f, 780f).recommendedGrid)
        assertEquals(CarGrid(3, 3), CarScreen(393f, 873f).recommendedGrid)
        assertEquals(CarGrid(3, 3), CarScreen(412f, 892f).recommendedGrid)
    }

    @Test
    fun `a phone turned sideways fits one row`() {
        assertEquals(1, CarScreen(873f, 393f).recommendedGrid.rows)
        assertTrue(CarScreen(873f, 393f).recommendedGrid.columns >= 6)
    }

    @Test
    fun `a head unit fits two rows of at least six`() {
        val fits = CarScreen(1024f, 600f).recommendedGrid
        assertEquals(2, fits.rows)
        assertTrue(fits.columns >= 6)
    }

    @Test
    fun `a tiny window still fits one preset`() {
        assertEquals(CarGrid(1, 1), CarScreen(100f, 150f).recommendedGrid)
    }

    @Test
    fun `nothing is recommended past the largest grid`() {
        assertEquals(CarGrid(CarGrid.MAX_COLUMNS, CarGrid.MAX_ROWS), CarScreen(4000f, 4000f).recommendedGrid)
    }

    @Test
    fun `tiles exactly the smallest size still count`() {
        // Three tiles of 100 and two gaps of 10.
        assertEquals(3, CarGridFit.mostThatFit(available = 320f, minTile = 100f, limit = 8))
        assertEquals(2, CarGridFit.mostThatFit(available = 319f, minTile = 100f, limit = 8))
    }

    @Test
    fun `turning the screen swaps width and height`() {
        val upright = CarScreen(400f, 800f)
        assertTrue(upright.isPortrait)
        assertFalse(upright.turned().isPortrait)
        assertEquals(CarScreen(800f, 400f), upright.turned())
    }

    @Test
    fun `a grid fits when it is no bigger either way`() {
        val limit = CarGrid(3, 3)
        assertTrue(CarGrid(3, 2).fitsWithin(limit))
        assertFalse(CarGrid(4, 1).fitsWithin(limit))
        assertFalse(CarGrid(1, 4).fitsWithin(limit))
    }
}
