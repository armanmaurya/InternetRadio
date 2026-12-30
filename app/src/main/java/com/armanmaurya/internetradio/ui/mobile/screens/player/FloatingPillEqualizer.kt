package com.armanmaurya.internetradio.ui.mobile.screens.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.armanmaurya.internetradio.core.media.dsp.AudioSpectrumAnalyzer
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.exp

/**
 * Expressive floating-pill frequency equalizer driven directly by raw [AudioSampleFrame] FFT bands.
 *
 * Smoothly animates pills toward the latest spectral targets, decays cleanly to rest when playback
 * pauses or audio frames go stale (buffering, stalls, cast handoff, offload), guards against
 * non-finite values, and pauses automatically when off-screen, collapsed, or backgrounded.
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

/**
 * Self-contained animation state for [FloatingPillEqualizer].
 *
 * Kept separate from Compose effects so frame deduplication, stale-frame decay, NaN sanitization,
 * and settle detection can be tested deterministically without relying on Android frame clocks.
 */
@Stable
internal class BarVisualizerState(
    val bandCount: Int,
    private val analyzer: AudioSpectrumAnalyzer
) {
    internal val targetBands = FloatArray(bandCount)
    internal val displayBands = FloatArray(bandCount)

    /** Incremented whenever [displayBands] changes so Canvas redraws without recomposing. */
    var drawVersion by mutableIntStateOf(0)
        private set

    private var lastFrameSamples: FloatArray? = null
    private var lastFrameSequence: Long = -1L
    private var lastFrameSampleRate: Int = -1
    private var lastFrameChannelCount: Int = -1
    internal var staleMs: Long = 0L
        private set
    private var hasNonZeroTarget = false

    fun onInput(frame: AudioSampleFrame, isPlaying: Boolean) {
        if (!isPlaying || frame.isEmpty) {
            clearTargets()
            clearLastFrame()
            staleMs = 0L
            return
        }

        // Compare array identity alongside metadata so a restarted service (sequence back to 1)
        // is treated as fresh while duplicate StateFlow re-emissions do not reset the stale timer.
        val isDuplicate = frame.samples === lastFrameSamples &&
            frame.sequence == lastFrameSequence &&
            frame.sampleRate == lastFrameSampleRate &&
            frame.channelCount == lastFrameChannelCount
        if (isDuplicate) return

        lastFrameSamples = frame.samples
        lastFrameSequence = frame.sequence
        lastFrameSampleRate = frame.sampleRate
        lastFrameChannelCount = frame.channelCount
        staleMs = 0L

        analyzer.computeBands(frame, targetBands)
        var anyNonZero = false
        for (i in 0 until bandCount) {
            val sanitized = sanitizeUnit(targetBands[i])
            targetBands[i] = sanitized
            if (sanitized > 0f) anyNonZero = true
        }
        hasNonZeroTarget = anyNonZero
    }

    fun needsAnimation(isPlaying: Boolean): Boolean {
        for (i in 0 until bandCount) {
            val current = displayBands[i]
            val target = targetBands[i]
            if (!current.isFinite() || !target.isFinite()) return true
            if (abs(current - target) > SETTLE_THRESHOLD) return true
        }
        // Keep the loop alive while playing with non-zero frozen targets so stale-frame decay runs.
        return isPlaying && hasNonZeroTarget && staleMs < STALE_FRAME_TIMEOUT_MS
    }

    /** Advances smoothing by [deltaMs]. Returns `true` if another animation frame is needed. */
    fun step(deltaMs: Long, isPlaying: Boolean): Boolean {
        val clampedDeltaMs = if (deltaMs < 0L) 0L else deltaMs.coerceAtMost(MAX_FRAME_MS)
        if (!isPlaying) {
            clearTargets()
            staleMs = 0L
        } else if (hasNonZeroTarget) {
            staleMs += clampedDeltaMs
            if (staleMs >= STALE_FRAME_TIMEOUT_MS) {
                clearTargets()
            }
        }

        val dtSec = clampedDeltaMs / 1_000f
        val attackAlpha = if (dtSec > 0f) 1f - exp(-ATTACK_RATE * dtSec) else 0f
        val decayAlpha = if (dtSec > 0f) 1f - exp(-DECAY_RATE * dtSec) else 0f

        var changed = false
        var settled = true
        for (i in 0 until bandCount) {
            val rawCurrent = displayBands[i]
            val current = if (rawCurrent.isFinite()) rawCurrent.coerceIn(0f, 1f) else {
                changed = true
                0f
            }
            val target = sanitizeUnit(targetBands[i])
            targetBands[i] = target

            if (abs(target - current) <= SETTLE_THRESHOLD) {
                if (rawCurrent != target) {
                    displayBands[i] = target
                    changed = true
                }
            } else {
                val alpha = if (target > current) attackAlpha else decayAlpha
                val next = sanitizeUnit(current + (target - current) * alpha)
                if (abs(target - next) <= SETTLE_THRESHOLD) {
                    displayBands[i] = target
                } else {
                    displayBands[i] = next
                    settled = false
                }
                changed = true
            }
        }
        if (changed) {
            drawVersion++
        }
        return !settled || (isPlaying && hasNonZeroTarget && staleMs < STALE_FRAME_TIMEOUT_MS)
    }

    /** Immediately rests all bars and clears frame tracking (used when hidden or stopped). */
    fun reset() {
        clearTargets()
        clearLastFrame()
        staleMs = 0L
        var changed = false
        for (i in 0 until bandCount) {
            if (displayBands[i] != 0f) {
                displayBands[i] = 0f
                changed = true
            }
        }
        if (changed) {
            drawVersion++
        }
    }

    private fun clearTargets() {
        targetBands.fill(0f)
        hasNonZeroTarget = false
    }

    private fun clearLastFrame() {
        lastFrameSamples = null
        lastFrameSequence = -1L
        lastFrameSampleRate = -1
        lastFrameChannelCount = -1
    }

    private fun sanitizeUnit(value: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
}

@Composable
fun FloatingPillEqualizer(
    audioFrame: AudioSampleFrame,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val playerAwake = LocalPlayerAwake.current.value
    val active = isActive && playerAwake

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
        val hasFiniteRow = rowLength != Dp.Unspecified && rowLength.value.isFinite() && rowLength > 0.dp
        val maxFittingBands = if (hasFiniteRow) {
            (rowLength / MIN_BAND_PITCH).toInt().coerceIn(2, MAX_BAND_COUNT)
        } else {
            DEFAULT_BAND_COUNT
        }
        val pillCount = fixedBandCount?.coerceIn(2, maxFittingBands)
            ?: if (hasFiniteRow) {
                ((rowLength + spacing) / targetPitch).toInt().coerceIn(4.coerceAtMost(maxFittingBands), maxFittingBands)
            } else {
                DEFAULT_BAND_COUNT
            }
        // Mirrored analyzes half as many bands and reflects them around the center pill(s)
        val bandCount = if (mirrored) (pillCount + 1) / 2 else pillCount

        val state = remember(bandCount) { BarVisualizerState(bandCount, analyzer) }
        val currentFrame by rememberUpdatedState(audioFrame)
        val currentIsPlaying by rememberUpdatedState(isPlaying)
        val wakeSignal = remember(bandCount) { Channel<Unit>(Channel.CONFLATED) }

        LaunchedEffect(audioFrame, isPlaying, bandCount, active) {
            if (!active) {
                state.reset()
            } else {
                state.onInput(audioFrame, isPlaying)
                wakeSignal.trySend(Unit)
            }
        }

        LaunchedEffect(lifecycleOwner, bandCount, active) {
            if (!active) return@LaunchedEffect
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (true) {
                        wakeSignal.tryReceive()
                        state.onInput(currentFrame, currentIsPlaying)
                        if (!state.needsAnimation(currentIsPlaying)) {
                            wakeSignal.receive()
                            continue
                        }
                        var lastFrameNs = withFrameNanos { it }
                        var keepRunning = true
                        while (keepRunning) {
                            withFrameNanos { frameTimeNs ->
                                val dtMs = if (frameTimeNs <= lastFrameNs) {
                                    0L
                                } else {
                                    ((frameTimeNs - lastFrameNs) / 1_000_000L).coerceAtMost(MAX_FRAME_MS)
                                }
                                lastFrameNs = frameTimeNs
                                state.onInput(currentFrame, currentIsPlaying)
                                keepRunning = state.step(dtMs, currentIsPlaying)
                            }
                        }
                    }
                } finally {
                    state.reset()
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subscribes draw pass only to display-band updates without triggering recomposition.
            state.drawVersion

            val vertical = orientation.growsVertically
            // "row" = axis the bars are laid out along, "grow" = axis each bar extends along
            val rowPx = if (vertical) size.width else size.height
            val growPx = if (vertical) size.height else size.width
            if (!rowPx.isFinite() || !growPx.isFinite() || rowPx <= 0f || growPx <= 0f || pillCount <= 0) {
                return@Canvas
            }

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
                val rawLevel = if (band in 0 until state.bandCount) state.displayBands[band] else 0f
                val level = if (rawLevel.isFinite()) rawLevel.coerceIn(0f, 1f) else 0f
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
private const val MAX_FRAME_MS = 50L
/** No new PCM frames for this long while playing (buffering, stall, cast, offload) decays bars to rest. */
internal const val STALE_FRAME_TIMEOUT_MS = 600L
private const val DEFAULT_BAND_COUNT = 8
private const val MAX_BAND_COUNT = 64
/** Narrowest pill (4dp) plus a 1dp gap: the most bands a fixed count can squeeze in. */
private val MIN_BAND_PITCH = 5.dp
