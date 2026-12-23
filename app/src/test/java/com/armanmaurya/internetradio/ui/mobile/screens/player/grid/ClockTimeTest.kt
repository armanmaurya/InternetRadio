package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.app.Application
import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.ClockText
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.clockText
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.millisUntilNextTick
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.rememberClockTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalTime
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class ClockTimeTest {

    @get:Rule
    val compose = createComposeRule()

    private val originalZone = TimeZone.getDefault()

    @After
    fun restoreZone() = TimeZone.setDefault(originalZone)

    @Test
    fun `ticks land on the next minute or second`() {
        assertEquals(15_000L, millisUntilNextTick(45_000L, showSeconds = false))
        assertEquals(60_000L, millisUntilNextTick(120_000L, showSeconds = false))
        assertEquals(750L, millisUntilNextTick(45_250L, showSeconds = true))
    }

    @Test
    fun `midnight and noon read as 12 in 12-hour format`() {
        assertEquals(ClockText("12", "00", "00", "AM"), clockText(LocalTime.MIDNIGHT, false, Locale.US))
        assertEquals(ClockText("12", "00", "00", "PM"), clockText(LocalTime.NOON, false, Locale.US))
    }

    @Test
    fun `formats 12 and 24 hour time`() {
        assertEquals(ClockText("9", "05", "07", "PM"), clockText(LocalTime.of(21, 5, 7), false, Locale.US))
        assertEquals(ClockText("00", "00", "00", null), clockText(LocalTime.MIDNIGHT, true, Locale.US))
    }

    @Test
    fun `clock refreshes on time zone change`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        compose.setContent {
            val time by rememberClockTime(showSeconds = false)
            Text(time.zone.id)
        }
        compose.onNodeWithText("Asia/Kolkata").assertIsDisplayed()

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        // Delivered directly: a real broadcast also starts the app's Hilt receivers, which need the real app.
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = Intent(Intent.ACTION_TIMEZONE_CHANGED)
        val receivers = shadowOf(app).registeredReceivers
            .filter { it.intentFilter.hasAction(Intent.ACTION_TIMEZONE_CHANGED) }
            .filter { it.broadcastReceiver.javaClass.name.contains("ClockTime") }
        assertEquals(1, receivers.size)
        compose.runOnIdle { receivers.forEach { it.broadcastReceiver.onReceive(app, intent) } }

        compose.onNodeWithText("Europe/Paris").assertIsDisplayed()
    }
}
