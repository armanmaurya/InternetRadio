package com.armanmaurya.internetradio.service.playback.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import java.nio.ByteBuffer

/**
 * Pass-through Media3 [BaseAudioProcessor] that captures normalized mono-mixed PCM windows
 * into [AudioSampleFrame] snapshots for active visualizer observers.
 *
 * When [isSampleCaptureActive] returns `false`, incoming audio buffers are copied straight
 * through with zero PCM decoding, ring-buffer writes, or allocations.
 */
@UnstableApi
class AudioSampleProcessor(
    private val isSampleCaptureActive: () -> Boolean,
    private val onFrameCaptured: (AudioSampleFrame) -> Unit,
    private val windowSize: Int = DEFAULT_WINDOW_SIZE,
    private val minEmitIntervalNs: Long = DEFAULT_MIN_EMIT_INTERVAL_NS,
    private val nanoTimeProvider: () -> Long = System::nanoTime
) : BaseAudioProcessor() {

    init {
        require(windowSize > 0) { "windowSize must be positive, was $windowSize" }
        require(minEmitIntervalNs >= 0L) { "minEmitIntervalNs must be non-negative" }
    }

    private val ringBuffer = FloatArray(windowSize)
    private var ringWriteIndex = 0
    private var totalFramesWritten = 0
    private var sequence = 0L
    private var lastEmitNs = 0L
    private var hasEmitted = false
    private var wasCaptureActive = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val isSupportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!isSupportedEncoding || inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) {
            resetCaptureWindow()
            return AudioFormat.NOT_SET
        }
        resetCaptureWindow()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val captureActive = isSampleCaptureActive()
        if (captureActive) {
            if (!wasCaptureActive) {
                resetCaptureWindow()
            }
            captureSamples(inputBuffer)
        }
        wasCaptureActive = captureActive

        val outputBuffer = replaceOutputBuffer(remaining)
        outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        resetCaptureWindow()
    }

    override fun onReset() {
        resetCaptureWindow()
        wasCaptureActive = false
    }

    private fun resetCaptureWindow() {
        ringWriteIndex = 0
        totalFramesWritten = 0
        hasEmitted = false
    }

    private fun captureSamples(inputBuffer: ByteBuffer) {
        val channelCount = inputAudioFormat.channelCount
        val sampleRate = inputAudioFormat.sampleRate
        val encoding = inputAudioFormat.encoding
        if (channelCount <= 0 || sampleRate <= 0) return

        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> Short.SIZE_BYTES
            C.ENCODING_PCM_FLOAT -> Float.SIZE_BYTES
            else -> return
        }
        val bytesPerFrame = bytesPerSample * channelCount
        val startPos = inputBuffer.position()
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount <= 0) return

        for (frameIndex in 0 until frameCount) {
            val frameOffset = startPos + frameIndex * bytesPerFrame
            var sum = 0f
            for (channel in 0 until channelCount) {
                val sampleOffset = frameOffset + channel * bytesPerSample
                val normalized = when (encoding) {
                    C.ENCODING_PCM_16BIT -> inputBuffer.getShort(sampleOffset).toFloat() / PCM_16_DIVISOR
                    C.ENCODING_PCM_FLOAT -> inputBuffer.getFloat(sampleOffset).let { if (it.isFinite()) it else 0f }
                    else -> 0f
                }
                sum += normalized
            }
            val rawMono = sum / channelCount
            val monoSample = if (rawMono.isFinite()) rawMono.coerceIn(-1f, 1f) else 0f
            ringBuffer[ringWriteIndex] = monoSample
            ringWriteIndex = (ringWriteIndex + 1) % windowSize
            totalFramesWritten++
        }

        val nowNs = nanoTimeProvider()
        if (!hasEmitted || nowNs < lastEmitNs || nowNs - lastEmitNs >= minEmitIntervalNs) {
            hasEmitted = true
            lastEmitNs = nowNs
            sequence += 1L
            onFrameCaptured(
                AudioSampleFrame(
                    samples = snapshotChronologicalWindow(),
                    sampleRate = sampleRate,
                    channelCount = channelCount,
                    sequence = sequence
                )
            )
        }
    }

    private fun snapshotChronologicalWindow(): FloatArray {
        val count = minOf(totalFramesWritten, windowSize)
        val snapshot = FloatArray(count)
        if (totalFramesWritten < windowSize) {
            System.arraycopy(ringBuffer, 0, snapshot, 0, count)
        } else {
            val firstPartLen = windowSize - ringWriteIndex
            System.arraycopy(ringBuffer, ringWriteIndex, snapshot, 0, firstPartLen)
            if (ringWriteIndex > 0) {
                System.arraycopy(ringBuffer, 0, snapshot, firstPartLen, ringWriteIndex)
            }
        }
        return snapshot
    }

    companion object {
        const val DEFAULT_WINDOW_SIZE = 1024
        const val DEFAULT_MIN_EMIT_INTERVAL_NS = 30_000_000L
        private const val PCM_16_DIVISOR = 32768f
    }
}
