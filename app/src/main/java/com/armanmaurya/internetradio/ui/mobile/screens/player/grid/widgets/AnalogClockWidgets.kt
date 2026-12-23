@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

private val previewTime = ZonedDateTime.of(2026, 1, 1, 10, 10, 0, 0, ZoneOffset.UTC)

/** Clockwise degrees from 12 o'clock. */
internal data class ClockHands(val hour: Float, val minute: Float, val second: Float)

internal fun clockHands(time: LocalTime) = ClockHands(
    hour = (time.hour % 12) * 30f + time.minute * 0.5f,
    minute = time.minute * 6f,
    second = time.second * 6f
)

/** The angle at or after [previous] that points at [target], so a hand never sweeps backwards. */
internal fun forwardAngle(previous: Float, target: Float): Float {
    val step = (target - previous).mod(360f)
    // A step this close to a full turn is float rounding, not movement.
    return if (step > 359.9f) previous else previous + step
}

class AnalogClockWidget<T : Enum<T>>(type: T) : PlayerWidget<T, Any>(
    type = type,
    titleRes = R.string.player_widget_analog_clock,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2,
    defaultColSpan = 3, defaultRowSpan = 3,
    allowMultiple = true,
    settings = listOf(
        CommonWidgetSettings.clockSecondHand,
        CommonWidgetSettings.clockDate,
        CommonWidgetSettings.showBackground
    )
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: Any) {
        val showSecondHand = widget.setting(CommonWidgetSettings.clockSecondHand)
        val time by rememberClockTime(showSecondHand)
        AnalogClock(
            time = time,
            showSecondHand = showSecondHand,
            showDate = widget.setting(CommonWidgetSettings.clockDate),
            showBackground = widget.setting(CommonWidgetSettings.showBackground)
        )
    }

    @Composable
    override fun Preview() {
        AnalogClock(time = previewTime, showSecondHand = false, showDate = false, showBackground = false)
    }
}

class MinimalClockWidget<T : Enum<T>>(type: T) : PlayerWidget<T, Any>(
    type = type,
    titleRes = R.string.player_widget_minimal_clock,
    category = WidgetCategory.MEDIA,
    defaultColSpan = 2, defaultRowSpan = 2,
    allowMultiple = true,
    settings = listOf(CommonWidgetSettings.clockSecondHand, CommonWidgetSettings.showBackground)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: Any) {
        val showSecondHand = widget.setting(CommonWidgetSettings.clockSecondHand)
        val time by rememberClockTime(showSecondHand)
        MinimalClock(time, showSecondHand, widget.setting(CommonWidgetSettings.showBackground))
    }

    @Composable
    override fun Preview() {
        MinimalClock(time = previewTime, showSecondHand = false, showBackground = true)
    }
}

@Composable
private fun AnalogClock(
    time: ZonedDateTime,
    showSecondHand: Boolean,
    showDate: Boolean,
    showBackground: Boolean
) {
    ClockFrame(time = time, showBackground = showBackground, showDate = showDate) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val side = minOf(maxWidth, maxHeight)
                val faceContent = MaterialTheme.colorScheme.onPrimaryContainer
                BoxWithConstraints(
                    modifier = Modifier
                        .size(side)
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie12Sided.toShape())
                        .padding(side * 0.1f)
                ) {
                    val numeralSize = with(LocalDensity.current) { (side * 0.12f).toSp() }
                    listOf(
                        "12" to Alignment.TopCenter,
                        "3" to Alignment.CenterEnd,
                        "6" to Alignment.BottomCenter,
                        "9" to Alignment.CenterStart
                    ).forEach { (numeral, alignment) ->
                        Text(
                            text = numeral,
                            style = MaterialTheme.typography.titleMediumEmphasized.copy(
                                fontSize = numeralSize,
                                lineHeight = numeralSize
                            ),
                            color = faceContent,
                            modifier = Modifier.align(alignment)
                        )
                    }
                }
                ClockHandsCanvas(
                    time = time,
                    hourColor = faceContent,
                    minuteColor = faceContent,
                    secondColor = MaterialTheme.colorScheme.tertiary.takeIf { showSecondHand },
                    // Keeps the hour and minute hands clear of the numerals.
                    handScale = 0.68f,
                    modifier = Modifier.size(side)
                )
            }
            if (showDate) ClockDate(time)
        }
    }
}

@Composable
private fun MinimalClock(time: ZonedDateTime, showSecondHand: Boolean, showBackground: Boolean) {
    ClockFrame(time = time, showBackground = showBackground) {
        ClockHandsCanvas(
            time = time,
            hourColor = MaterialTheme.colorScheme.primary,
            minuteColor = MaterialTheme.colorScheme.onSurface,
            secondColor = MaterialTheme.colorScheme.tertiary.takeIf { showSecondHand },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Draws the hands in the largest centered square. A null [secondColor] hides the second hand. */
@Composable
private fun ClockHandsCanvas(
    time: ZonedDateTime,
    hourColor: Color,
    minuteColor: Color,
    secondColor: Color?,
    modifier: Modifier = Modifier,
    handScale: Float = 1f
) {
    val hands = clockHands(time.toLocalTime())
    val hourAngle by animateHand(hands.hour)
    val minuteAngle by animateHand(hands.minute)
    val secondAngle by animateHand(hands.second)

    Canvas(modifier = modifier) {
        val side = size.minDimension * handScale
        drawHand(hourAngle, hourColor, length = side * 0.26f, thickness = side * 0.07f)
        drawHand(minuteAngle, minuteColor, length = side * 0.40f, thickness = side * 0.045f)
        if (secondColor != null) {
            drawHand(secondAngle, secondColor, length = side * 0.42f, thickness = side * 0.015f)
        }
        drawCircle(color = secondColor ?: minuteColor, radius = side * 0.035f)
    }
}

@Composable
private fun animateHand(angle: Float): State<Float> {
    val lastTarget = remember { floatArrayOf(angle) }
    lastTarget[0] = forwardAngle(lastTarget[0], angle)
    return animateFloatAsState(
        targetValue = lastTarget[0],
        animationSpec = remember { MotionScheme.expressive().fastSpatialSpec() },
        label = "clockHand"
    )
}

private fun DrawScope.drawHand(angle: Float, color: Color, length: Float, thickness: Float) {
    rotate(degrees = angle) {
        drawLine(
            color = color,
            start = center,
            end = Offset(center.x, center.y - length),
            strokeWidth = thickness,
            cap = StrokeCap.Round
        )
    }
}
