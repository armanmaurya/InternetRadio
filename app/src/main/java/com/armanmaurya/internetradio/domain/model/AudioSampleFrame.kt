package com.armanmaurya.internetradio.domain.model

/**
 * Snapshot of raw mono-mixed PCM audio samples emitted by the playback audio pipeline.
 *
 * Samples are normalized to `[-1f, 1f]` so downstream visualizer widgets can independently
 * compute waveforms, RMS loudness, peak levels, or frequency spectra without changing
 * the playback service.
 */
data class AudioSampleFrame(
    val samples: FloatArray,
    val sampleRate: Int,
    val channelCount: Int,
    val sequence: Long
) {
    val isEmpty: Boolean
        get() = samples.isEmpty() || sampleRate <= 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioSampleFrame) return false
        return sampleRate == other.sampleRate &&
            channelCount == other.channelCount &&
            sequence == other.sequence &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + channelCount
        result = 31 * result + sequence.hashCode()
        return result
    }

    companion object {
        val EMPTY_SAMPLES = FloatArray(0)
        val EMPTY = AudioSampleFrame(
            samples = EMPTY_SAMPLES,
            sampleRate = 0,
            channelCount = 0,
            sequence = 0L
        )
    }
}
