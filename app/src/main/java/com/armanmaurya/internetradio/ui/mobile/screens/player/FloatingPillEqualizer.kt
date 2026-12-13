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
/** Edge the bars grow from; VERTICAL / HORIZONTAL grow both ways from the middle line. */
enum class EqualizerOrientation(val growsVertically: Boolean) {
    BOTTOM(true),
    TOP(true),
    LEFT(false),
    RIGHT(false),
    VERTICAL(true),
    HORIZONTAL(false)
}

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
    orientation: EqualizerOrientation = EqualizerOrientation.BOTTOM,
    /** Reflect the spectrum along the bar row: lows in the middle, highs out to both ends. */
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
        // Bars are laid out across the axis they don't grow along
        val rowLength = if (orientation.growsVertically) maxWidth else maxHeight
        val maxFittingBands = (rowLength / MIN_BAND_PITCH).toInt().coerceAtLeast(2)
        val pillCount = fixedBandCount?.coerceIn(2, maxFittingBands)
            ?: ((rowLength + spacing) / targetPitch).toInt().coerceAtLeast(4)
        // Mirrored analyzes half as many bands and reflects them around the center pill(s)
        val bandCount = if (mirrored) (pillCount + 1) / 2 else pillCount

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
            val vertical = orientation.growsVertically
            // "row" = axis the bars are laid out along, "grow" = axis each bar extends along
            val rowPx = if (vertical) size.width else size.height
            val growPx = (if (vertical) size.height else size.width).coerceAtLeast(1f)

            // Many fixed bands in a small widget shrink the gaps instead of overflowing
            val spacingPx = minOf(with(density) { spacing.toPx() }, rowPx / pillCount * 0.4f)
            val totalGap = spacingPx * (pillCount - 1)
            val fittedThickness = ((rowPx - totalGap) / pillCount).coerceAtLeast(with(density) { 4.dp.toPx() })
            val thicknessPx = minOf(fittedThickness, growPx * 0.72f)
            val contentLength = pillCount * thicknessPx + totalGap
            val rowStart = ((rowPx - contentLength) / 2f).coerceAtLeast(0f)
            val minLengthPx = thicknessPx.coerceAtMost(growPx)
            val cornerRadius = CornerRadius(thicknessPx / 2f)

            fun levelColor(level: Float): Color = when {
                level <= 0.02f -> restingColor
                level < 0.65f -> lerp(restingColor, activeColor, (level / 0.65f).coerceIn(0f, 1f))
                else -> lerp(activeColor, peakColor, ((level - 0.65f) / 0.35f).coerceIn(0f, 1f))
            }

            /** Start offset along the grow axis for a segment of [length]. */
            fun growStart(length: Float): Float = when (orientation) {
                EqualizerOrientation.BOTTOM, EqualizerOrientation.RIGHT -> growPx - length
                EqualizerOrientation.TOP, EqualizerOrientation.LEFT -> 0f
                EqualizerOrientation.VERTICAL, EqualizerOrientation.HORIZONTAL -> (growPx - length) / 2f
            }

            fun drawSegment(color: Color, rowPos: Float, growPos: Float, length: Float) {
                drawRoundRect(
                    color = color,
                    topLeft = if (vertical) Offset(rowPos, growPos) else Offset(growPos, rowPos),
                    size = if (vertical) Size(thicknessPx, length) else Size(length, thicknessPx),
                    cornerRadius = cornerRadius
                )
            }

            val centerIndex = (pillCount - 1) / 2f
            for (i in 0 until pillCount) {
                val band = if (mirrored) abs(i - centerIndex).toInt() else i
                val level = displayBands.getOrElse(band) { 0f }.coerceIn(0f, 1f)
                val rowPos = rowStart + i * (thicknessPx + spacingPx)

                when (style) {
                    EqualizerStyle.BARS -> {
                        val length = minLengthPx + level * (growPx - minLengthPx)
                        drawSegment(levelColor(level), rowPos, growStart(length), length)
                    }
                    EqualizerStyle.DOTS -> {
                        val dotGap = (spacingPx * 0.5f).coerceAtLeast(1f)
                        val dotCount = ((growPx + dotGap) / (thicknessPx + dotGap)).toInt().coerceAtLeast(1)
                        val stackLength = dotCount * thicknessPx + (dotCount - 1) * dotGap
                        val stackStart = (growPx - stackLength) / 2f
                        val minLit = 1f / dotCount
                        for (d in 0 until dotCount) {
                            // d = 0 is the dot nearest the top/left; reach is its distance from where bars grow (0..1]
                            val reach = when (orientation) {
                                EqualizerOrientation.BOTTOM, EqualizerOrientation.RIGHT -> (dotCount - d).toFloat() / dotCount
                                EqualizerOrientation.TOP, EqualizerOrientation.LEFT -> (d + 1f) / dotCount
                                EqualizerOrientation.VERTICAL, EqualizerOrientation.HORIZONTAL ->
                                    abs((d + 0.5f) - dotCount / 2f) / (dotCount / 2f)
                            }
                            val lit = reach <= maxOf(level, minLit)
                            drawSegment(
                                color = if (lit) levelColor(maxOf(reach, 0.03f)) else restingColor.copy(alpha = restingColor.alpha * 0.5f),
                                rowPos = rowPos,
                                growPos = stackStart + d * (thicknessPx + dotGap),
                                length = thicknessPx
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
