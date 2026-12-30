package com.armanmaurya.internetradio.service.playback.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.computePcmRms
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
class AudioSampleProcessorTest {

    @Test
    fun `onConfigure accepts pcm 16bit and pcm float and rejects unsupported encodings`() {
        val processor = AudioSampleProcessor(
            isSampleCaptureActive = { false },
            onFrameCaptured = {}
        )

        val pcm16 = AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        val pcmFloat = AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT)
        val invalid = AudioFormat(44_100, 2, C.ENCODING_PCM_8BIT)

        assertEquals(pcm16, processor.configure(pcm16))
        assertEquals(pcmFloat, processor.configure(pcmFloat))
        assertEquals(AudioFormat.NOT_SET, processor.configure(invalid))
    }

    @Test
    fun `inactive capture still passes audio bytes through and emits zero frames`() {
        var nowNs = 0L
        var active = false
        val captured = mutableListOf<AudioSampleFrame>()
        val processor = AudioSampleProcessor(
            isSampleCaptureActive = { active },
            onFrameCaptured = captured::add,
            windowSize = 8,
            minEmitIntervalNs = 30_000_000L,
            nanoTimeProvider = { nowNs }
        )

        processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        processor.flush(StreamMetadata(0L))

        val input = pcm16Buffer(shortArrayOf(16_384, 16_384, -16_384, -16_384))
        val expectedBytes = input.duplicate().let { ByteArray(it.remaining()).also(it::get) }

        processor.queueInput(input)
        val output = processor.output
        val actualBytes = ByteArray(output.remaining()).also(output::get)

        assertArrayEquals(expectedBytes, actualBytes)
        assertTrue(captured.isEmpty())

        // Enabling capture later must not leak stale silent/old frames
        active = true
        nowNs = 50_000_000L
        processor.queueInput(pcm16Buffer(shortArrayOf(8_192, 8_192)))

        assertEquals(1, captured.size)
        assertEquals(1, captured.single().samples.size)
        assertEquals(8_192f / 32768f, captured.single().samples[0], 1e-4f)
    }

    @Test
    fun `stereo pcm 16bit downmixes channels cleanly and increments sequence`() {
        var nowNs = 10_000_000L
        val captured = mutableListOf<AudioSampleFrame>()
        val processor = AudioSampleProcessor(
            isSampleCaptureActive = { true },
            onFrameCaptured = captured::add,
            windowSize = 16,
            minEmitIntervalNs = 30_000_000L,
            nanoTimeProvider = { nowNs }
        )

        processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        processor.flush(StreamMetadata(0L))

        // Frame 0: L=32767 (~1.0), R=-32768 (-1.0) -> avg ~0
        // Frame 1: L=16384 (0.5), R=16384 (0.5) -> avg 0.5
        processor.queueInput(pcm16Buffer(shortArrayOf(32_767, -32_768, 16_384, 16_384)))

        assertEquals(1, captured.size)
        val frame1 = captured[0]
        assertEquals(44_100, frame1.sampleRate)
        assertEquals(2, frame1.channelCount)
        assertEquals(1L, frame1.sequence)
        assertEquals(2, frame1.samples.size)
        assertEquals(0f, frame1.samples[0], 1e-3f)
        assertEquals(0.5f, frame1.samples[1], 1e-4f)

        // Within throttle interval: buffers accumulate without emitting
        nowNs = 20_000_000L
        processor.queueInput(pcm16Buffer(shortArrayOf(8_192, 8_192)))
        assertEquals(1, captured.size)

        // Past throttle interval: emits chronological window including throttled frame
        nowNs = 45_000_000L
        processor.queueInput(pcm16Buffer(shortArrayOf(-8_192, -8_192)))
        assertEquals(2, captured.size)
        val frame2 = captured[1]
        assertEquals(2L, frame2.sequence)
        assertEquals(4, frame2.samples.size)
        assertEquals(0.25f, frame2.samples[2], 1e-4f)
        assertEquals(-0.25f, frame2.samples[3], 1e-4f)
    }

    @Test
    fun `pcm float ring buffer wraps chronologically and clamps out of range samples`() {
        var nowNs = 0L
        val captured = mutableListOf<AudioSampleFrame>()
        val processor = AudioSampleProcessor(
            isSampleCaptureActive = { true },
            onFrameCaptured = captured::add,
            windowSize = 4,
            minEmitIntervalNs = 10_000_000L,
            nanoTimeProvider = { nowNs }
        )

        processor.configure(AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush(StreamMetadata(0L))

        processor.queueInput(pcmFloatBuffer(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f, 1.8f, -2.5f)))
        assertEquals(1, captured.size)
        assertArrayEquals(floatArrayOf(0.3f, 0.4f, 1.0f, -1.0f), captured.single().samples, 1e-5f)

        processor.flush(StreamMetadata(0L))
        nowNs = 20_000_000L
        processor.queueInput(pcmFloatBuffer(floatArrayOf(-0.5f)))
        assertEquals(2, captured.size)
        assertArrayEquals(floatArrayOf(-0.5f), captured.last().samples, 1e-5f)
    }

    @Test
    fun `pcm float sanitizes non-finite samples and resets window on reconfigure`() {
        var nowNs = 0L
        val captured = mutableListOf<AudioSampleFrame>()
        val processor = AudioSampleProcessor(
            isSampleCaptureActive = { true },
            onFrameCaptured = captured::add,
            windowSize = 4,
            minEmitIntervalNs = 10_000_000L,
            nanoTimeProvider = { nowNs }
        )

        processor.configure(AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush(StreamMetadata(0L))
        processor.queueInput(
            pcmFloatBuffer(floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.5f))
        )

        assertEquals(1, captured.size)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0.5f), captured.single().samples, 1e-5f)

        // Reconfiguring to a new sample rate must discard samples from the old rate
        processor.configure(AudioFormat(44_100, 1, C.ENCODING_PCM_FLOAT))
        processor.flush(StreamMetadata(0L))
        nowNs = 20_000_000L
        processor.queueInput(pcmFloatBuffer(floatArrayOf(0.25f)))
        assertEquals(2, captured.size)
        assertEquals(44_100, captured.last().sampleRate)
        assertArrayEquals(floatArrayOf(0.25f), captured.last().samples, 1e-5f)
    }

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `AudioAmplitudeManager tracks active audioFrame subscribers and resets cleanly`() = runTest(UnconfinedTestDispatcher()) {
        val manager = AudioAmplitudeManager()
        assertFalse(manager.hasFrameSubscribers())
        assertEquals(AudioSampleFrame.EMPTY, manager.audioFrame.value)

        val job = launch { manager.audioFrame.collect() }
        assertTrue(manager.hasFrameSubscribers())

        val frame = AudioSampleFrame(
            samples = floatArrayOf(0.25f, -0.5f),
            sampleRate = 44_100,
            channelCount = 2,
            sequence = 7L
        )
        manager.updateAudioFrame(frame)
        assertEquals(frame, manager.audioFrame.value)

        manager.reset()
        assertEquals(AudioSampleFrame.EMPTY, manager.audioFrame.value)

        job.cancel()
        assertFalse(manager.hasFrameSubscribers())
    }

    @Test
    fun `computePcmRms computes exact normalized root mean square`() {
        assertEquals(0f, computePcmRms(FloatArray(0)), 1e-6f)
        assertEquals(0.5f, computePcmRms(floatArrayOf(0.5f, -0.5f, 0.5f, -0.5f)), 1e-6f)

        val expected = sqrt((0.25f * 0.25f + 0.75f * 0.75f) / 2f)
        assertEquals(expected, computePcmRms(floatArrayOf(0.25f, -0.75f)), 1e-6f)
        assertEquals(1f, computePcmRms(floatArrayOf(2.0f, -2.0f)), 1e-6f)
    }

    private fun pcm16Buffer(samples: ShortArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        samples.forEach { buffer.putShort(it) }
        buffer.flip()
        return buffer
    }

    private fun pcmFloatBuffer(samples: FloatArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        samples.forEach { buffer.putFloat(it) }
        buffer.flip()
        return buffer
    }
}
