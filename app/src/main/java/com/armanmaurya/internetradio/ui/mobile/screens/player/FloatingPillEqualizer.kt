package com.armanmaurya.internetradio.ui.mobile.screens.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.core.media.dsp.AudioSpectrumAnalyzer
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import kotlin.math.abs
import kotlin.math.exp

/**
 * Expressive floating-pill frequency equalizer driven directly by raw [AudioSampleFrame] FFT bands.
 *
 * Smoothly animates pills toward the latest spectral targets and stops requesting frames automatically
 * once settled at rest or on pause.
 */
enum class EqualizerStyle {
    /** Solid pills. */
    BARS,
    /** Stacked dots; unlit dots stay faintly visible. */
    DOTS
}

@Composable
fun FloatingPillEqualizer(
    audioFrame: AudioSampleFrame,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    style: EqualizerStyle = EqualizerStyle.BARS,
    /** Grow bars up and down equally from the vertical center instead of up from the bottom. */
    mirrored: Boolean = false,
    /** Fixed number of bands (clamped to what fits), or null to fit as many as the width allows. */
    fixedBandCount: Int? = null,
    restingColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
    activeColor: Color = MaterialTheme.colorScheme.primary,
    peakColor: Color = MaterialTheme.colorScheme.tertiary
) {
    val analyzer = remember { AudioSpectrumAnalyzer() }

    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val spacing = 6.dp
        val targetPillWidth = 10.dp
        val targetPitch = targetPillWidth + spacing
        val maxFittingBands = (maxWidth / MIN_BAND_PITCH).toInt().coerceAtLeast(2)
        val bandCount = fixedBandCount?.coerceIn(2, maxFittingBands)
            ?: ((maxWidth + spacing) / targetPitch).toInt().coerceAtLeast(4)

        val targetBands = remember(bandCount) { FloatArray(bandCount) }
        val displayBands = remember(bandCount) {
            mutableStateListOf<Float>().apply { repeat(bandCount) { add(0f) } }
        }
        var isAnimating by remember(bandCount) { mutableStateOf(false) }

        LaunchedEffect(audioFrame, isPlaying, bandCount) {
            if (!isPlaying || audioFrame.isEmpty) {
                targetBands.fill(0f)
            } else {
                analyzer.computeBands(audioFrame, targetBands)
            }
            for (i in 0 until bandCount) {
                if (abs(displayBands[i] - targetBands[i]) > SETTLE_THRESHOLD) {
                    isAnimating = true
                    break
                }
            }
        }

        LaunchedEffect(isAnimating, bandCount) {
            if (!isAnimating) return@LaunchedEffect
            var lastFrameNs = 0L
            while (true) {
                var settled = true
                withFrameNanos { frameTimeNs ->
                    val dtSec = if (lastFrameNs == 0L) {
                        0.016f
                    } else {
                        ((frameTimeNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    }
                    lastFrameNs = frameTimeNs

                    val attackAlpha = 1f - exp(-ATTACK_RATE * dtSec)
                    val decayAlpha = 1f - exp(-DECAY_RATE * dtSec)

                    for (i in 0 until bandCount) {
                        val current = displayBands[i]
                        val target = targetBands[i]
                        val alpha = if (target > current) attackAlpha else decayAlpha
                        val next = current + (target - current) * alpha
                        if (abs(target - next) <= SETTLE_THRESHOLD) {
                            displayBands[i] = target
                        } else {
                            displayBands[i] = next
                            settled = false
                        }
                    }
                }
                if (settled) {
                    isAnimating = false
                    break
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Many fixed bands in a narrow widget shrink the gaps instead of overflowing
            val spacingPx = minOf(with(density) { spacing.toPx() }, size.width / bandCount * 0.4f)
            val maxHeightPx = size.height.coerceAtLeast(1f)
            val totalGapWidth = spacingPx * (bandCount - 1)
            val fittedWidth = ((size.width - totalGapWidth) / bandCount).coerceAtLeast(with(density) { 4.dp.toPx() })
            val pillWidthPx = minOf(fittedWidth, maxHeightPx * 0.72f)
            val contentWidth = bandCount * pillWidthPx + totalGapWidth
            val startX = ((size.width - contentWidth) / 2f).coerceAtLeast(0f)
            val minPillHeightPx = pillWidthPx.coerceAtMost(maxHeightPx)
            val cornerRadius = CornerRadius(pillWidthPx / 2f)

            fun levelColor(level: Float): Color = when {
                level <= 0.02f -> restingColor
                level < 0.65f -> lerp(restingColor, activeColor, (level / 0.65f).coerceIn(0f, 1f))
                else -> lerp(activeColor, peakColor, ((level - 0.65f) / 0.35f).coerceIn(0f, 1f))
            }

            for (i in 0 until bandCount) {
                val level = displayBands.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                val x = startX + i * (pillWidthPx + spacingPx)

                when (style) {
                    EqualizerStyle.BARS -> {
                        val pillHeight = minPillHeightPx + level * (maxHeightPx - minPillHeightPx)
                        val top = if (mirrored) (size.height - pillHeight) / 2f else size.height - pillHeight
                        drawRoundRect(
                            color = levelColor(level),
                            topLeft = Offset(x, top),
                            size = Size(pillWidthPx, pillHeight),
                            cornerRadius = cornerRadius
                        )
                    }
                    EqualizerStyle.DOTS -> {
                        val dotGap = (spacingPx * 0.5f).coerceAtLeast(1f)
                        val dotCount = ((maxHeightPx + dotGap) / (pillWidthPx + dotGap)).toInt().coerceAtLeast(1)
                        val stackHeight = dotCount * pillWidthPx + (dotCount - 1) * dotGap
                        val stackBottom = size.height - (maxHeightPx - stackHeight) / 2f
                        val minLit = 1f / dotCount
                        for (d in 0 until dotCount) {
                            // d = 0 is the bottom-most dot; reach is how far it sits from where bars grow (0..1]
                            val reach = if (mirrored) {
                                abs((d + 0.5f) - dotCount / 2f) / (dotCount / 2f)
                            } else {
                                (d + 1f) / dotCount
                            }
                            val lit = reach <= maxOf(level, minLit)
                            val dotTop = stackBottom - (d + 1) * pillWidthPx - d * dotGap
                            drawRoundRect(
                                color = if (lit) levelColor(maxOf(reach, 0.03f)) else restingColor.copy(alpha = restingColor.alpha * 0.5f),
                                topLeft = Offset(x, dotTop),
                                size = Size(pillWidthPx, pillWidthPx),
                                cornerRadius = cornerRadius
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val ATTACK_RATE = 24f
private const val DECAY_RATE = 8.5f
private const val SETTLE_THRESHOLD = 0.002f
/** Narrowest pill (4dp) plus a 1dp gap: the most bands a fixed count can squeeze in. */
private val MIN_BAND_PITCH = 5.dp
