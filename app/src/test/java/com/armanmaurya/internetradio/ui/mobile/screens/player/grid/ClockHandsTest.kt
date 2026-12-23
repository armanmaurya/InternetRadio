package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.ClockHands
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.clockHands
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.forwardAngle
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class ClockHandsTest {

    @Test
    fun `hands point at the time`() {
        assertEquals(ClockHands(90f, 0f, 0f), clockHands(LocalTime.of(3, 0, 0)))
        assertEquals(ClockHands(195f, 180f, 0f), clockHands(LocalTime.of(18, 30, 0)))
        assertEquals(180f, clockHands(LocalTime.of(0, 0, 30)).second)
    }

    @Test
    fun `hands always move forwards`() {
        assertEquals(360f, forwardAngle(previous = 354f, target = 0f))
        assertEquals(366f, forwardAngle(previous = 360f, target = 6f))
        assertEquals(720f, forwardAngle(previous = 720f, target = 0f))
    }

    @Test
    fun `rounding noise does not cause a full turn`() {
        assertEquals(195.5f, forwardAngle(previous = 195.5f, target = 195.49998f), 0.01f)
    }
}
