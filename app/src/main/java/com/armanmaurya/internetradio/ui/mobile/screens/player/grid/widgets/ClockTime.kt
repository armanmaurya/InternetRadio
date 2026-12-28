package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.awaitAwake
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ClockText(
    val hour: String,
    val minute: String,
    val second: String,
    /** Null in 24-hour format. */
    val amPm: String?
)

internal fun millisUntilNextTick(nowMs: Long, showSeconds: Boolean): Long {
    val interval = if (showSeconds) 1_000L else 60_000L
    return interval - nowMs.mod(interval)
}

internal fun clockText(time: LocalTime, is24Hour: Boolean, locale: Locale): ClockText {
    fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, locale).format(time)
    return ClockText(
        hour = format(if (is24Hour) "HH" else "h"),
        minute = format("mm"),
        second = format("ss"),
        amPm = if (is24Hour) null else format("a")
    )
}

/** The current time, refreshed every minute (or second), only while the screen is visible. */
@Composable
internal fun rememberClockTime(showSeconds: Boolean): State<ZonedDateTime> {
    val time = remember { mutableStateOf(currentTime()) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val awake = LocalPlayerAwake.current

    LaunchedEffect(lifecycleOwner, showSeconds) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                awake.awaitAwake()
                time.value = currentTime()
                delay(millisUntilNextTick(System.currentTimeMillis(), showSeconds))
            }
        }
    }

    // Without this, a clock without seconds could stay wrong for up to a minute.
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                time.value = currentTime()
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return time
}

private fun currentTime(): ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())

@Composable
internal fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
internal fun localizedClockText(time: ZonedDateTime): ClockText =
    clockText(time.toLocalTime(), DateFormat.is24HourFormat(LocalContext.current), currentLocale())

@Composable
internal fun ClockDate(time: ZonedDateTime, modifier: Modifier = Modifier) {
    Text(
        text = clockDateText(time),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
private fun clockDateText(time: ZonedDateTime): String {
    val locale = currentLocale()
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    return formatter.format(time)
}

/** Card shared by all clocks. Screen readers get the time as one phrase instead of loose digits. */
@Composable
internal fun ClockFrame(
    time: ZonedDateTime,
    showBackground: Boolean,
    showDate: Boolean = false,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val text = localizedClockText(time)
    val spokenTime = listOfNotNull("${text.hour}:${text.minute}", text.amPm).joinToString(" ")
    val description = if (showDate) "$spokenTime, ${clockDateText(time)}" else spokenTime
    val shape = RoundedCornerShape(16.dp)

    Box(
        contentAlignment = contentAlignment,
        content = content,
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .then(
                if (showBackground) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
                else Modifier
            )
            .clearAndSetSemantics { contentDescription = description }
    )
}
