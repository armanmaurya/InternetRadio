package com.armanmaurya.internetradio.ui.mobile

import android.content.pm.ActivityInfo
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.CarOrientation
import org.junit.Assert.assertEquals
import org.junit.Test

class CarOrientationTest {

    @Test
    fun `the lock only holds in the car layout`() {
        val settings = CarModeSettings(enabled = false, orientation = CarOrientation.PORTRAIT)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, MobileActivity.screenOrientationFor(settings))
    }

    @Test
    fun `each choice maps to its screen orientation`() {
        fun orientationFor(choice: CarOrientation) =
            MobileActivity.screenOrientationFor(CarModeSettings(enabled = true, orientation = choice))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientationFor(CarOrientation.AUTO))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, orientationFor(CarOrientation.PORTRAIT))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, orientationFor(CarOrientation.LANDSCAPE))
    }
}
