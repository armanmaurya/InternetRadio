package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.armanmaurya.internetradio.core.media.dsp.AudioSpectrumAnalyzer
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.coroutineContext
import kotlin.math.exp

private const val MAX_FRAME_MS = 64L
private const val ATTACK_PER_SECOND = 30f
private const val DECAY_PER_SECOND = 9f
private const val SETTLED = 0.004f

/** No samples for this long while playing means they go elsewhere, e.g. to a cast device. */
private const val NO_SAMPLES_MS = 500L
private const val BEAT_MS = 600L
private const val BAND_COUNT = 16

/**
 * Whether a widget is really visible; the pager keeps neighbouring pages composed off
 * screen, and the sheet keeps the whole player composed while collapsed.
 */
@Stable
internal class OnScreenState(private val awake: State<Boolean>) {
    private var isInWindow by mutableStateOf(false)
    val isVisible: Boolean get() = isInWindow && awake.value

    val modifier: Modifier = Modifier.onGloballyPositioned { isInWindow = !it.boundsInWindow().isEmpty }
}

@Composable
internal fun rememberOnScreenState(): OnScreenState {
    val awake = LocalPlayerAwake.current
    return remember(awake) { OnScreenState(awake) }
}

/**
 * Calls [onFrame] with the milliseconds since the last frame until it returns false, and again
 * whenever [key] changes. Stops off screen, in the background, and with system animations off.
 */
@Composable
internal fun FrameLoop(key: Any?, isOnScreen: Boolean, onFrame: (deltaMs: Long) -> Boolean) {
    val currentOnFrame by rememberUpdatedState(onFrame)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, key, isOnScreen) {
        if (!isOnScreen) return@LaunchedEffect
        val motionScale = coroutineContext[MotionDurationScale]
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (motionScale?.scaleFactor == 0f) return@repeatOnLifecycle
            var lastMs = withFrameMillis { it }
            var isRunning = true
            while (isRunning) {
                withFrameMillis { nowMs ->
                    val deltaMs = (nowMs - lastMs).coerceIn(0L, MAX_FRAME_MS)
                    lastMs = nowMs
                    isRunning = currentOnFrame(deltaMs)
                }
            }
        }
    }
}

/** Loudness from 0 to 1. Read it while drawing, so a change redraws without recomposing. */
@Stable
internal class AudioLevels {
    var bass by mutableFloatStateOf(0f)
    var treble by mutableFloatStateOf(0f)
}

/** Turns samples into bass and treble hits: how far each is above its own recent average. */
private class LevelSource {
    private val analyzer = AudioSpectrumAnalyzer()
    private val bands = FloatArray(BAND_COUNT)
    private var bassAverage = 0f
    private var trebleAverage = 0f
    private var lastSequence = -1L
    var bass = 0f
        private set
    var treble = 0f
        private set
    var silentMs = 0L

    fun update(frame: AudioSampleFrame) {
        if (frame.isEmpty || frame.sequence == lastSequence) return
        lastSequence = frame.sequence
        silentMs = 0L
        analyzer.computeBands(frame, bands)
        val rawBass = (bands[0] + bands[1] + bands[2] + bands[3]) / 4f
        val rawTreble = (bands[11] + bands[12] + bands[13] + bands[14]) / 4f
        bassAverage += (rawBass - bassAverage) * 0.05f
        trebleAverage += (rawTreble - trebleAverage) * 0.05f
        bass = ((rawBass - bassAverage * 0.75f) * 2f).coerceIn(0f, 1f)
        treble = ((rawTreble - trebleAverage * 0.75f) * 2f).coerceIn(0f, 1f)
    }
}

internal fun smoothLevel(current: Float, target: Float, deltaMs: Long): Float {
    val rate = if (target > current) ATTACK_PER_SECOND else DECAY_PER_SECOND
    val next = current + (target - current) * (1f - exp(-rate * deltaMs / 1_000f))
    return if (kotlin.math.abs(next - target) < SETTLED) target else next
}

/** A gentle pulse for when the real audio is not available. */
internal fun steadyBeat(timeMs: Long): Float = 0.5f * exp(-6f * timeMs.mod(BEAT_MS) / BEAT_MS)

@Composable
internal fun rememberAudioLevels(
    frames: Flow<AudioSampleFrame>,
    isPlaying: Boolean,
    isOnScreen: Boolean
): AudioLevels {
    val levels = remember { AudioLevels() }
    val source = remember { LevelSource() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, frames, isPlaying, isOnScreen) {
        if (!isPlaying || !isOnScreen) return@LaunchedEffect
        source.silentMs = 0L
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { frames.collect(source::update) }
    }

    FrameLoop(key = isPlaying, isOnScreen = isOnScreen) { deltaMs ->
        source.silentMs += deltaMs
        val useBeat = source.silentMs > NO_SAMPLES_MS
        val beat = if (useBeat) steadyBeat(source.silentMs) else 0f
        val bass = if (!isPlaying) 0f else if (useBeat) beat else source.bass
        val treble = if (!isPlaying) 0f else if (useBeat) beat * 0.6f else source.treble
        levels.bass = smoothLevel(levels.bass, bass, deltaMs)
        levels.treble = smoothLevel(levels.treble, treble, deltaMs)
        isPlaying || levels.bass > 0f || levels.treble > 0f
    }
    return levels
}
