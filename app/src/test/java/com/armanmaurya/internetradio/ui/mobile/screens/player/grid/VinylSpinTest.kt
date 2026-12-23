package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.VinylSpin
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.advance
import org.junit.Assert.assertEquals
import org.junit.Test

class VinylSpinTest {

    @Test
    fun `stays still while paused`() {
        assertEquals(VinylSpin(0f, 0f), VinylSpin(0f, 0f).advance(isPlaying = false, deltaMs = 16))
    }

    @Test
    fun `eases up to full speed and down to a stop`() {
        assertEquals(90f, VinylSpin(0f, 0f).advance(true, 800).velocity, 0.01f)
        assertEquals(45f, VinylSpin(0f, 90f).advance(false, 400).velocity, 0.01f)
        assertEquals(0f, VinylSpin(0f, 90f).advance(false, 5_000).velocity, 0f)
    }

    @Test
    fun `angle wraps after a full turn`() {
        assertEquals(10f, VinylSpin(350f, 90f).advance(true, 222).angle, 0.1f)
    }
}
