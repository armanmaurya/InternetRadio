package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.rememberVinylAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class VinylAnimationTest {

    private class Scale(override val scaleFactor: Float) : MotionDurationScale

    private fun angleAfterOneSecond(scale: Float): Float {
        var angle = 0f
        runComposeUiTest(effectContext = Scale(scale)) {
            mainClock.autoAdvance = false
            setContent { angle = rememberVinylAngle(isPlaying = true).value }
            mainClock.advanceTimeBy(1_000)
        }
        return angle
    }

    @Test
    fun `vinyl spins while playing`() {
        assertTrue(angleAfterOneSecond(scale = 1f) > 10f)
    }

    @Test
    fun `vinyl does not spin when animations are off`() {
        assertEquals(0f, angleAfterOneSecond(scale = 0f))
    }
}
