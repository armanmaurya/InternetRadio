@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.TitleTextSize
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetTextAlign
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Keeps digits the same width so the time does not shift as it changes. */
private const val TABULAR_FIGURES = "tnum"

private val previewTime = ZonedDateTime.of(2026, 1, 1, 10, 42, 0, 0, ZoneOffset.UTC)

class DigitalClockWidget<T : Enum<T>>(type: T) : PlayerWidget<T, Any>(
    type = type,
    titleRes = R.string.player_widget_digital_clock,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1,
    defaultColSpan = 3, defaultRowSpan = 1,
    allowMultiple = true,
    settings = listOf(
        CommonWidgetSettings.clockSeconds,
        CommonWidgetSettings.clockDate,
        CommonWidgetSettings.titleTextSize,
        CommonWidgetSettings.textAlign,
        CommonWidgetSettings.showBackground
    )
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: Any) {
        val showSeconds = widget.setting(CommonWidgetSettings.clockSeconds)
        val time by rememberClockTime(showSeconds)
        DigitalClock(
            time = time,
            showSeconds = showSeconds,
            showDate = widget.setting(CommonWidgetSettings.clockDate),
            showBackground = widget.setting(CommonWidgetSettings.showBackground),
            align = widget.setting(CommonWidgetSettings.textAlign),
            style = digitalClockStyle(widget.setting(CommonWidgetSettings.titleTextSize), widget.rowSpan)
        )
    }

    @Composable
    override fun Preview() {
        DigitalClock(
            time = previewTime,
            showSeconds = false,
            showDate = false,
            showBackground = true,
            align = WidgetTextAlign.CENTER,
            style = MaterialTheme.typography.headlineSmallEmphasized
        )
    }
}

class StackedClockWidget<T : Enum<T>>(type: T) : PlayerWidget<T, Any>(
    type = type,
    titleRes = R.string.player_widget_stacked_clock,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2,
    defaultColSpan = 3, defaultRowSpan = 4,
    allowMultiple = true,
    settings = listOf(CommonWidgetSettings.clockDate, CommonWidgetSettings.showBackground)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: Any) {
        val time by rememberClockTime(showSeconds = false)
        StackedClock(
            time = time,
            showDate = widget.setting(CommonWidgetSettings.clockDate),
            showBackground = widget.setting(CommonWidgetSettings.showBackground)
        )
    }

    @Composable
    override fun Preview() {
        StackedClock(time = previewTime, showDate = false, showBackground = true)
    }
}

@Composable
private fun DigitalClock(
    time: ZonedDateTime,
    showSeconds: Boolean,
    showDate: Boolean,
    showBackground: Boolean,
    align: WidgetTextAlign,
    style: TextStyle
) {
    val text = localizedClockText(time)
    ClockFrame(time = time, showBackground = showBackground, showDate = showDate) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    append("${text.hour}:${text.minute}")
                    if (showSeconds) append(":${text.second}")
                    text.amPm?.let { amPm ->
                        withStyle(SpanStyle(fontSize = 0.5.em)) { append(" $amPm") }
                    }
                },
                // A relative line height lets auto-size use the full height.
                style = style.copy(fontFeatureSettings = TABULAR_FIGURES, lineHeight = 1.1.em),
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = align.textAlign,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            )
            if (showDate) {
                ClockDate(
                    time = time,
                    modifier = Modifier.align(
                        when (align) {
                            WidgetTextAlign.START -> Alignment.Start
                            WidgetTextAlign.CENTER -> Alignment.CenterHorizontally
                            WidgetTextAlign.END -> Alignment.End
                        }
                    )
                )
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun digitalClockStyle(size: TitleTextSize, rowSpan: Int): TextStyle {
    val typography = MaterialTheme.typography
    val tall = rowSpan >= 2
    return when (size) {
        TitleTextSize.SMALL -> if (tall) typography.headlineMediumEmphasized else typography.titleLargeEmphasized
        TitleTextSize.MEDIUM -> if (tall) typography.displayMediumEmphasized else typography.headlineMediumEmphasized
        TitleTextSize.LARGE -> if (tall) typography.displayLargeEmphasized else typography.displaySmallEmphasized
    }
}

@Composable
private fun StackedClock(time: ZonedDateTime, showDate: Boolean, showBackground: Boolean) {
    val text = localizedClockText(time)
    ClockFrame(time = time, showBackground = showBackground, showDate = showDate) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            StackedDigits(text.hour.padStart(2, '0'), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            StackedDigits(text.minute, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            if (showDate) ClockDate(time)
        }
    }
}

@Composable
private fun StackedDigits(digits: String, color: Color, modifier: Modifier) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxWidth()) {
        Text(
            text = digits,
            style = MaterialTheme.typography.displayLargeEmphasized.copy(
                fontFeatureSettings = TABULAR_FIGURES,
                lineHeight = 1.em,
                letterSpacing = 0.sp
            ),
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 240.sp, stepSize = 2.sp),
            color = color,
            maxLines = 1
        )
    }
}
