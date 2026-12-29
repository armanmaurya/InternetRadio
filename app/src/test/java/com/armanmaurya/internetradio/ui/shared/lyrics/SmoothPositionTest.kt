package com.armanmaurya.internetradio.ui.shared.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothPositionTest {

    @Test
    fun `keeps moving between position updates`() {
        val next = smoothPosition(smoothedMs = 1_000.0, rawMs = 1_000L, lastRawMs = 1_000L, elapsedMs = 16.0, speed = 1f)
        assertTrue("was $next", next > 1_000.0 && next <= 1_016.0)
    }

    @Test
    fun `never runs far ahead of a stalled position`() {
        var position = 1_000.0
        repeat(200) { position = smoothPosition(position, 1_000L, 1_000L, 16.0, 2f) }
        assertTrue("was $position", position <= 1_080.0)
    }

    @Test
    fun `never moves back for a small correction`() {
        assertEquals(1_100.0, smoothPosition(1_100.0, 1_000L, 990L, 16.0, 1f), 0.0)
    }

    @Test
    fun `jumps straight to the position after a seek`() {
        assertEquals(60_000.0, smoothPosition(1_000.0, 60_000L, 1_000L, 16.0, 1f), 0.0)
        assertEquals(500.0, smoothPosition(60_000.0, 500L, 60_000L, 16.0, 1f), 0.0)
    }
}
