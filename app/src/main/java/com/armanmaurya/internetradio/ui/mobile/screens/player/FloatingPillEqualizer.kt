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
@Composable
fun FloatingPillEqualizer(
    audioFrame: AudioSampleFrame,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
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
        val bandCount = ((maxWidth + spacing) / targetPitch).toInt().coerceAtLeast(4)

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
            val spacingPx = with(density) { spacing.toPx() }
            val maxHeightPx = size.height.coerceAtLeast(1f)
            val totalGapWidth = spacingPx * (bandCount - 1)
            val fittedWidth = ((size.width - totalGapWidth) / bandCount).coerceAtLeast(with(density) { 4.dp.toPx() })
            val pillWidthPx = minOf(fittedWidth, maxHeightPx * 0.72f)
            val contentWidth = bandCount * pillWidthPx + totalGapWidth
            val startX = ((size.width - contentWidth) / 2f).coerceAtLeast(0f)
            val minPillHeightPx = pillWidthPx.coerceAtMost(maxHeightPx)
            val cornerRadius = CornerRadius(pillWidthPx / 2f)

            for (i in 0 until bandCount) {
                val level = displayBands.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                val pillHeight = minPillHeightPx + level * (maxHeightPx - minPillHeightPx)
                val x = startX + i * (pillWidthPx + spacingPx)
                val top = size.height - pillHeight

                val pillColor = when {
                    level <= 0.02f -> restingColor
                    level < 0.65f -> lerp(restingColor, activeColor, (level / 0.65f).coerceIn(0f, 1f))
                    else -> lerp(activeColor, peakColor, ((level - 0.65f) / 0.35f).coerceIn(0f, 1f))
                }

                drawRoundRect(
                    color = pillColor,
                    topLeft = Offset(x, top),
                    size = Size(pillWidthPx, pillHeight),
                    cornerRadius = cornerRadius
                )
            }
        }
    }
}

private const val ATTACK_RATE = 24f
private const val DECAY_RATE = 8.5f
private const val SETTLE_THRESHOLD = 0.002f
