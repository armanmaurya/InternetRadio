package com.armanmaurya.internetradio.ui.mobile.screens.player

import com.armanmaurya.internetradio.core.media.dsp.AudioSpectrumAnalyzer
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class BarVisualizerStateTest {

    @Test
    fun `animates toward tone and settles cleanly to zero on pause`() {
        val state = BarVisualizerState(bandCount = 8, analyzer = AudioSpectrumAnalyzer())
        val frame = toneFrame(freqHz = 440f, sequence = 1L)

        state.onInput(frame, isPlaying = true)
        assertTrue(state.needsAnimation(isPlaying = true))

        repeat(10) {
            state.step(deltaMs = 16L, isPlaying = true)
        }
        assertTrue("Expected at least one bar to rise", state.displayBands.max() > 0.3f)
        assertTrue("Expected drawVersion to advance", state.drawVersion > 0)

        state.onInput(frame, isPlaying = false)
        var keepRunning = true
        var ticks = 0
        while (keepRunning && ticks < 200) {
            keepRunning = state.step(deltaMs = 16L, isPlaying = false)
            ticks++
        }

        assertFalse("Expected loop to stop once paused and settled", keepRunning)
        assertTrue("Expected all bars at rest", state.displayBands.all { it == 0f })
    }

    @Test
    fun `stale frozen frame decays to rest while playing instead of staying stuck`() {
        val state = BarVisualizerState(bandCount = 8, analyzer = AudioSpectrumAnalyzer())
        val frame = toneFrame(freqHz = 220f, sequence = 1L)

        state.onInput(frame, isPlaying = true)
        // Drive past attack so bars are tall and settled on the frozen frame
        var keepRunning = true
        var ticks = 0
        while (keepRunning && ticks < 300) {
            // Duplicate re-emission of the exact same frame must not reset stale timer
            state.onInput(frame, isPlaying = true)
            keepRunning = state.step(deltaMs = 16L, isPlaying = true)
            ticks++
        }

        assertFalse("Expected loop to stop after stale timeout and decay", keepRunning)
        assertTrue("Expected stale timer to reach timeout", state.staleMs >= STALE_FRAME_TIMEOUT_MS)
        assertTrue("Expected bars to decay to zero on stale stream", state.displayBands.all { it == 0f })
    }

    @Test
    fun `new frame with reset sequence is accepted as fresh after service restart`() {
        val state = BarVisualizerState(bandCount = 8, analyzer = AudioSpectrumAnalyzer())
        val firstFrame = toneFrame(freqHz = 300f, sequence = 1L)
        state.onInput(firstFrame, isPlaying = true)
        repeat(20) { state.step(deltaMs = 16L, isPlaying = true) }
        assertTrue(state.staleMs > 0L)

        // Simulate restarted PlaybackService emitting a brand-new buffer with sequence = 1L again
        val restartedFrame = toneFrame(freqHz = 1_200f, sequence = 1L)
        state.onInput(restartedFrame, isPlaying = true)

        assertEquals(0L, state.staleMs)
        assertTrue(state.needsAnimation(isPlaying = true))
    }

    @Test
    fun `non-finite samples and corrupted display bands self-heal and settle`() {
        val state = BarVisualizerState(bandCount = 6, analyzer = AudioSpectrumAnalyzer())
        val badSamples = FloatArray(1024) { Float.NaN }
        val badFrame = AudioSampleFrame(badSamples, sampleRate = 44_100, channelCount = 2, sequence = 1L)

        state.displayBands[2] = Float.NaN
        state.displayBands[4] = Float.POSITIVE_INFINITY
        state.targetBands[1] = Float.NaN

        state.onInput(badFrame, isPlaying = true)
        var keepRunning = true
        var ticks = 0
        while (keepRunning && ticks < 100) {
            keepRunning = state.step(deltaMs = 16L, isPlaying = true)
            ticks++
        }

        assertFalse(keepRunning)
        assertTrue(state.displayBands.all { it.isFinite() && it == 0f })
        assertTrue(state.targetBands.all { it.isFinite() && it == 0f })
    }

    @Test
    fun `empty frame while playing decays bars to zero`() {
        val state = BarVisualizerState(bandCount = 8, analyzer = AudioSpectrumAnalyzer())
        state.onInput(toneFrame(freqHz = 500f, sequence = 1L), isPlaying = true)
        repeat(10) { state.step(deltaMs = 16L, isPlaying = true) }
        assertTrue(state.displayBands.max() > 0.2f)

        state.onInput(AudioSampleFrame.EMPTY, isPlaying = true)
        var keepRunning = true
        var ticks = 0
        while (keepRunning && ticks < 200) {
            keepRunning = state.step(deltaMs = 16L, isPlaying = true)
            ticks++
        }

        assertFalse(keepRunning)
        assertTrue(state.displayBands.all { it == 0f })
    }

    @Test
    fun `reset clears bars immediately and clamps invalid deltaMs`() {
        val state = BarVisualizerState(bandCount = 6, analyzer = AudioSpectrumAnalyzer())
        state.onInput(toneFrame(freqHz = 440f, sequence = 1L), isPlaying = true)
        state.step(deltaMs = -50L, isPlaying = true)
        assertEquals(0L, state.staleMs)

        state.step(deltaMs = 10_000L, isPlaying = true)
        assertTrue("Expected deltaMs clamped to MAX_FRAME_MS", state.staleMs <= 60L)
        assertTrue(state.displayBands.max() > 0f)

        val versionBeforeReset = state.drawVersion
        state.reset()
        assertTrue(state.displayBands.all { it == 0f })
        assertTrue(state.targetBands.all { it == 0f })
        assertEquals(0L, state.staleMs)
        assertEquals(versionBeforeReset + 1, state.drawVersion)

        // Calling reset again when already at zero should not trigger extra redraws
        state.reset()
        assertEquals(versionBeforeReset + 1, state.drawVersion)
    }

    private fun toneFrame(freqHz: Float, sequence: Long): AudioSampleFrame {
        val sampleRate = 44_100
        val samples = FloatArray(1024) { i ->
            (0.8 * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
        }
        return AudioSampleFrame(samples = samples, sampleRate = sampleRate, channelCount = 2, sequence = sequence)
    }
}
