package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.CassettePosition
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.PetMood
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.hubSpeed
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.livePosition
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.petMood
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.recordingPosition
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.smoothLevel
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.steadyBeat
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.tapeRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayfulWidgetsLogicTest {

    private val minute = 60_000L

    @Test
    fun `levels rise fast, fall slowly and settle at zero`() {
        assertTrue(smoothLevel(0f, 1f, 16) > 1f - smoothLevel(1f, 0f, 16))
        assertEquals(0f, smoothLevel(0.001f, 0f, 16), 0f)
        assertTrue(smoothLevel(0f, 1f, 5_000) <= 1f)
    }

    @Test
    fun `steady beat stays gentle and repeats`() {
        val beats = (0L..2_000L step 10).map(::steadyBeat)
        assertTrue(beats.all { it in 0f..0.6f })
        assertTrue(beats.max() > 0.4f && beats.min() < 0.05f)
    }

    @Test
    fun `live tape winds a side in 30 minutes then flips`() {
        assertEquals(CassettePosition(isSideB = false, progress = 0f), livePosition(0))
        assertEquals(CassettePosition(isSideB = false, progress = 0.5f), livePosition(15 * minute))
        assertEquals(CassettePosition(isSideB = true, progress = 0f), livePosition(30 * minute))
        assertEquals(CassettePosition(isSideB = false, progress = 0f), livePosition(60 * minute))
    }

    @Test
    fun `recording tape follows playback and tolerates unknown duration`() {
        assertEquals(0.25f, recordingPosition(positionMs = 1_000, durationMs = 4_000).progress, 0f)
        assertEquals(0f, recordingPosition(positionMs = 1_000, durationMs = 0).progress, 0f)
        assertEquals(1f, recordingPosition(positionMs = 9_000, durationMs = 4_000).progress, 0f)
    }

    @Test
    fun `the emptier hub turns faster`() {
        assertTrue(tapeRadius(1f) > tapeRadius(0.5f) && tapeRadius(0.5f) > tapeRadius(0f))
        assertTrue(hubSpeed(0f) > hubSpeed(1f))
    }

    @Test
    fun `pet mood follows playback`() {
        assertEquals(PetMood.PUZZLED, petMood(isPlaying = true, isLoading = true))
        assertEquals(PetMood.DANCING, petMood(isPlaying = true, isLoading = false))
        assertEquals(PetMood.SLEEPING, petMood(isPlaying = false, isLoading = false))
    }
}
