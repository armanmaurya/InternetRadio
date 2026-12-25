package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.PetMood
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.petMood
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.smoothLevel
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.steadyBeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayfulWidgetsLogicTest {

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
    fun `pet mood follows playback`() {
        assertEquals(PetMood.PUZZLED, petMood(isPlaying = true, isLoading = true))
        assertEquals(PetMood.DANCING, petMood(isPlaying = true, isLoading = false))
        assertEquals(PetMood.SLEEPING, petMood(isPlaying = false, isLoading = false))
    }
}
