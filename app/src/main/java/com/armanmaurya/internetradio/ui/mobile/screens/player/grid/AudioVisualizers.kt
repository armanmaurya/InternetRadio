package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class VisualizerStyle {
    VU_METER,
    WAVE_RIBBON,
    OSCILLOSCOPE,
    DOT_MATRIX,
    RADIAL_PULSE
}

@Composable
internal fun AudioVisualizerWidget(
    style: VisualizerStyle,
    amplitude: Float,
    isPlaying: Boolean,
    isRecordingAlert: Boolean = false,
    modifier: Modifier = Modifier
) {
    val activeAmplitude = if (isPlaying) amplitude else 0f
    val containerColor = if (isRecordingAlert) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val accentColor = if (isRecordingAlert) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val secondaryAccent = if (isRecordingAlert) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    val peakColor = MaterialTheme.colorScheme.error

    val animatedAmplitude by animateFloatAsState(
        targetValue = activeAmplitude,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "visualizerAmplitude"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(color = containerColor, shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        when (style) {
            VisualizerStyle.VU_METER -> VuMeterCanvas(
                amplitude = animatedAmplitude,
                isPlaying = isPlaying,
                accentColor = accentColor,
                midColor = secondaryAccent,
                peakColor = peakColor
            )
            VisualizerStyle.WAVE_RIBBON -> WaveRibbonCanvas(
                amplitude = animatedAmplitude,
                isPlaying = isPlaying,
                accentColor = accentColor,
                secondaryColor = secondaryAccent
            )
            VisualizerStyle.OSCILLOSCOPE -> OscilloscopeCanvas(
                amplitude = animatedAmplitude,
                isPlaying = isPlaying,
                accentColor = accentColor
            )
            VisualizerStyle.DOT_MATRIX -> DotMatrixCanvas(
                amplitude = animatedAmplitude,
                isPlaying = isPlaying,
                accentColor = accentColor,
                secondaryColor = secondaryAccent
            )
            VisualizerStyle.RADIAL_PULSE -> RadialPulseCanvas(
                amplitude = animatedAmplitude,
                isPlaying = isPlaying,
                accentColor = accentColor,
                secondaryColor = secondaryAccent
            )
        }
    }
}

@Composable
private fun rememberAmplitudeHistory(
    sampleCount: Int,
    animatedAmplitude: Float,
    isPlaying: Boolean
): List<Float> {
    val samples = remember { mutableStateListOf<Float>() }
    val latestAmp by rememberUpdatedState(animatedAmplitude)
    val latestCount by rememberUpdatedState(sampleCount.coerceAtLeast(8))

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                samples.add(latestAmp)
                while (samples.size > latestCount) {
                    samples.removeAt(0)
                }
                delay(33L)
            }
        } else {
            // Drain smoothly to rest when playback pauses so idle UI consumes zero loop cycles
            while (samples.any { it > 0.002f }) {
                samples.add(latestAmp)
                while (samples.size > latestCount) {
                    samples.removeAt(0)
                }
                delay(33L)
            }
            samples.clear()
        }
    }
    return samples
}

@Composable
private fun rememberMotionPhase(isPlaying: Boolean, durationMillis: Int = 2200): State<Float> {
    return if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "vizPhase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMillis, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vizPhaseValue"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
}

@Composable
private fun VuMeterCanvas(
    amplitude: Float,
    isPlaying: Boolean,
    accentColor: Color,
    midColor: Color,
    peakColor: Color
) {
    val targetLevel = (amplitude * 2.4f).coerceIn(0f, 1f)
    var peakHold by remember { mutableFloatStateOf(0f) }
    var peakHoldTicks by remember { mutableFloatStateOf(0f) }
    val latestTarget by rememberUpdatedState(targetLevel)

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                val lvl = latestTarget
                if (lvl >= peakHold) {
                    peakHold = lvl
                    peakHoldTicks = 12f
                } else if (peakHoldTicks > 0f) {
                    peakHoldTicks -= 1f
                } else {
                    peakHold = (peakHold - 0.035f).coerceAtLeast(lvl)
                }
                delay(40L)
            }
        } else {
            while (peakHold > 0.01f) {
                peakHold = (peakHold - 0.06f).coerceAtLeast(0f)
                delay(40L)
            }
            peakHold = 0f
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isVertical = maxHeight > maxWidth
        val density = LocalDensity.current
        Canvas(modifier = Modifier.fillMaxSize()) {
            val majorPx = if (isVertical) size.height else size.width
            val stepPx = with(density) { 10.dp.toPx() }
            val segmentCount = (majorPx / stepPx).roundToInt().coerceIn(8, 28)
            val gapPx = with(density) { 3.dp.toPx() }
            val activeCount = (targetLevel * segmentCount).roundToInt().coerceIn(0, segmentCount)
            val peakIdx = (peakHold * (segmentCount - 1)).roundToInt().coerceIn(0, segmentCount - 1)
            val corner = CornerRadius(with(density) { 3.dp.toPx() })

            if (isVertical) {
                val segH = ((size.height - gapPx * (segmentCount - 1)) / segmentCount).coerceAtLeast(2f)
                val segW = size.width
                for (i in 0 until segmentCount) {
                    val y = size.height - (i + 1) * segH - i * gapPx
                    val norm = (i + 1).toFloat() / segmentCount
                    val baseColor = when {
                        norm > 0.85f -> peakColor
                        norm > 0.65f -> midColor
                        else -> accentColor
                    }
                    val isLit = i < activeCount || (peakHold > 0.02f && i == peakIdx)
                    drawRoundRect(
                        color = if (isLit) baseColor else accentColor.copy(alpha = 0.16f),
                        topLeft = Offset(0f, y),
                        size = Size(segW, segH),
                        cornerRadius = corner
                    )
                }
            } else {
                val segW = ((size.width - gapPx * (segmentCount - 1)) / segmentCount).coerceAtLeast(2f)
                val segH = size.height
                for (i in 0 until segmentCount) {
                    val x = i * (segW + gapPx)
                    val norm = (i + 1).toFloat() / segmentCount
                    val baseColor = when {
                        norm > 0.85f -> peakColor
                        norm > 0.65f -> midColor
                        else -> accentColor
                    }
                    val isLit = i < activeCount || (peakHold > 0.02f && i == peakIdx)
                    drawRoundRect(
                        color = if (isLit) baseColor else accentColor.copy(alpha = 0.16f),
                        topLeft = Offset(x, 0f),
                        size = Size(segW, segH),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveRibbonCanvas(
    amplitude: Float,
    isPlaying: Boolean,
    accentColor: Color,
    secondaryColor: Color
) {
    val phase by rememberMotionPhase(isPlaying = isPlaying, durationMillis = 1900)
    val backPath = remember { Path() }
    val frontPath = remember { Path() }
    val density = LocalDensity.current

    Canvas(modifier = Modifier.fillMaxSize()) {
        val midY = size.height * 0.5f
        val maxSwelling = (size.height * 0.44f).coerceAtLeast(2f)
        val level = (amplitude * 2.3f).coerceIn(0f, 1f)
        val ampBack = maxSwelling * (0.12f + level * 0.72f)
        val ampFront = maxSwelling * (0.16f + level * 0.84f)
        val strokeWidth = with(density) { 2.5.dp.toPx() }

        backPath.reset()
        frontPath.reset()

        val steps = 48
        val stepX = size.width / steps.toFloat()

        backPath.moveTo(0f, midY)
        frontPath.moveTo(0f, midY)
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = i * stepX
            // Symmetric envelope pinches cleanly to zero at left and right edges
            val envelope = sin(t * PI).toFloat()
            val backOffset = sin(t * 2f * PI.toFloat() * 1.6f - phase * 1.2f) * ampBack * envelope
            val frontOffset = sin(t * 2f * PI.toFloat() * 2.2f + phase) * ampFront * envelope

            backPath.lineTo(x, midY + backOffset)
            frontPath.lineTo(x, midY + frontOffset)
        }

        // Reflected ribbon fill
        val ribbonBack = Path().apply {
            addPath(backPath)
            for (i in steps downTo 0) {
                val t = i.toFloat() / steps.toFloat()
                val x = i * stepX
                val envelope = sin(t * PI).toFloat()
                val backOffset = sin(t * 2f * PI.toFloat() * 1.6f - phase * 1.2f) * ampBack * envelope
                lineTo(x, midY - backOffset)
            }
            close()
        }
        drawPath(path = ribbonBack, color = secondaryColor.copy(alpha = 0.28f))

        val ribbonFront = Path().apply {
            addPath(frontPath)
            for (i in steps downTo 0) {
                val t = i.toFloat() / steps.toFloat()
                val x = i * stepX
                val envelope = sin(t * PI).toFloat()
                val frontOffset = sin(t * 2f * PI.toFloat() * 2.2f + phase) * ampFront * envelope
                lineTo(x, midY - frontOffset)
            }
            close()
        }
        drawPath(path = ribbonFront, color = accentColor.copy(alpha = 0.36f))
        drawPath(
            path = frontPath,
            color = accentColor,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun OscilloscopeCanvas(
    amplitude: Float,
    isPlaying: Boolean,
    accentColor: Color
) {
    val history = rememberAmplitudeHistory(
        sampleCount = 44,
        animatedAmplitude = amplitude,
        isPlaying = isPlaying
    )
    val tracePath = remember { Path() }
    val density = LocalDensity.current

    Canvas(modifier = Modifier.fillMaxSize()) {
        val midY = size.height * 0.5f
        val maxY = (size.height * 0.44f).coerceAtLeast(2f)
        drawLine(
            color = accentColor.copy(alpha = 0.22f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = with(density) { 1.dp.toPx() }
        )

        val pointsCount = 44
        val stepX = size.width / (pointsCount - 1).toFloat()
        tracePath.reset()
        for (i in 0 until pointsCount) {
            val histIdx = history.size - pointsCount + i
            val sampleAmp = if (histIdx >= 0) (history[histIdx] * 2.4f).coerceIn(0f, 1f) else 0f
            val carrier = sin(i * 0.85f).toFloat()
            val y = midY - carrier * sampleAmp * maxY
            val x = i * stepX
            if (i == 0) {
                tracePath.moveTo(x, y)
            } else {
                val prevX = (i - 1) * stepX
                val ctrlX = (prevX + x) * 0.5f
                val prevHistIdx = history.size - pointsCount + (i - 1)
                val prevAmp = if (prevHistIdx >= 0) (history[prevHistIdx] * 2.4f).coerceIn(0f, 1f) else 0f
                val prevY = midY - sin((i - 1) * 0.85f).toFloat() * prevAmp * maxY
                tracePath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
            }
        }

        drawPath(
            path = tracePath,
            color = accentColor.copy(alpha = 0.24f),
            style = Stroke(
                width = with(density) { 6.dp.toPx() },
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        drawPath(
            path = tracePath,
            color = accentColor,
            style = Stroke(
                width = with(density) { 2.2.dp.toPx() },
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun DotMatrixCanvas(
    amplitude: Float,
    isPlaying: Boolean,
    accentColor: Color,
    secondaryColor: Color
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val pitchDp = 10.dp
        val cols = (maxWidth / pitchDp).toInt().coerceIn(6, 36)
        val rows = (maxHeight / pitchDp).toInt().coerceIn(3, 18)
        val history = rememberAmplitudeHistory(
            sampleCount = cols,
            animatedAmplitude = amplitude,
            isPlaying = isPlaying
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cellW = size.width / cols.toFloat()
            val cellH = size.height / rows.toFloat()
            val radius = (minOf(cellW, cellH) * 0.30f).coerceAtLeast(with(density) { 1.5.dp.toPx() })

            for (c in 0 until cols) {
                val histIdx = history.size - cols + c
                val level = if (histIdx >= 0) (history[histIdx] * 2.4f).coerceIn(0f, 1f) else 0f
                val litRows = (level * rows).roundToInt().coerceIn(0, rows)
                val cx = (c + 0.5f) * cellW

                for (r in 0 until rows) {
                    val cy = size.height - (r + 0.5f) * cellH
                    val isLit = r < litRows
                    val isTopCap = litRows > 0 && r == litRows - 1
                    val dotColor = when {
                        isTopCap -> secondaryColor
                        isLit -> accentColor
                        else -> accentColor.copy(alpha = 0.16f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = if (isLit) radius * 1.08f else radius * 0.85f,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}

@Composable
private fun RadialPulseCanvas(
    amplitude: Float,
    isPlaying: Boolean,
    accentColor: Color,
    secondaryColor: Color
) {
    val phase by rememberMotionPhase(isPlaying = isPlaying, durationMillis = 2600)
    val density = LocalDensity.current

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val maxRadius = (minOf(size.width, size.height) * 0.46f).coerceAtLeast(4f)
        val level = (amplitude * 2.4f).coerceIn(0f, 1f)

        // Concentric pulsing rings
        for (ring in 1..3) {
            val ringFrac = ((phase / (2f * PI.toFloat())) + ring * 0.33f) % 1f
            val ringRadius = maxRadius * (0.28f + ringFrac * 0.72f * (0.45f + level * 0.55f))
            val alpha = (1f - ringFrac) * (0.14f + level * 0.38f)
            drawCircle(
                color = secondaryColor.copy(alpha = alpha),
                radius = ringRadius,
                center = center,
                style = Stroke(width = with(density) { 2.dp.toPx() })
            )
        }

        // Radial spikes around center ring
        val tickCount = 28
        val innerR = maxRadius * 0.34f
        val strokeW = with(density) { 2.5.dp.toPx() }
        for (i in 0 until tickCount) {
            val angle = (2f * PI.toFloat() * i / tickCount) + phase * 0.25f
            val waveMod = 0.45f + 0.55f * ((sin(i * 1.3f - phase * 2f) + 1f) * 0.5f)
            val spikeLen = maxRadius * 0.10f + (maxRadius - innerR) * level * waveMod
            val outerR = (innerR + spikeLen).coerceAtMost(maxRadius)
            val cosA = cos(angle)
            val sinA = sin(angle)
            drawLine(
                color = accentColor.copy(alpha = 0.35f + level * 0.65f),
                start = Offset(center.x + cosA * innerR, center.y + sinA * innerR),
                end = Offset(center.x + cosA * outerR, center.y + sinA * outerR),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }

        // Pulsing center core
        val coreRadius = maxRadius * (0.18f + level * 0.14f)
        drawCircle(
            color = accentColor.copy(alpha = 0.25f + level * 0.35f),
            radius = coreRadius * 1.25f,
            center = center
        )
        drawCircle(
            color = accentColor,
            radius = coreRadius,
            center = center
        )
    }
}
