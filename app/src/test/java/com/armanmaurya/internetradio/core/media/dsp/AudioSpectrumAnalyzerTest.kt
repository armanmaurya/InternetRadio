package com.armanmaurya.internetradio.core.media.dsp

import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioSpectrumAnalyzerTest {

    @Test
    fun `empty and silent frames produce zero bands`() {
        val analyzer = AudioSpectrumAnalyzer()
        val bands = FloatArray(12) { 0.7f }

        analyzer.computeBands(AudioSampleFrame.EMPTY, bands)
        assertTrue(bands.all { it == 0f })

        val silentFrame = AudioSampleFrame(
            samples = FloatArray(1024),
            sampleRate = 44_100,
            channelCount = 2,
            sequence = 1L
        )
        bands.fill(0.5f)
        analyzer.computeBands(silentFrame, bands)
        assertTrue(bands.all { it == 0f })
    }

    @Test
    fun `bass tone excites lower bands far more than high bands`() {
        val analyzer = AudioSpectrumAnalyzer()
        val sampleRate = 44_100
        val bands = FloatArray(12)

        val bassSamples = sineWave(freqHz = 160f, sampleRate = sampleRate, count = 1024)
        analyzer.computeBands(
            AudioSampleFrame(samples = bassSamples, sampleRate = sampleRate, channelCount = 2, sequence = 1L),
            bands
        )

        val lowPeak = bands.slice(0..3).max()
        val highPeak = bands.slice(8..11).max()
        assertTrue("Expected low band energy ($lowPeak) > 0.6", lowPeak > 0.6f)
        assertTrue("Expected low band ($lowPeak) >> high band ($highPeak)", lowPeak - highPeak > 0.45f)
    }

    @Test
    fun `treble tone excites upper bands far more than low bands`() {
        val analyzer = AudioSpectrumAnalyzer()
        val sampleRate = 44_100
        val bands = FloatArray(12)

        val trebleSamples = sineWave(freqHz = 6_000f, sampleRate = sampleRate, count = 1024)
        analyzer.computeBands(
            AudioSampleFrame(samples = trebleSamples, sampleRate = sampleRate, channelCount = 2, sequence = 2L),
            bands
        )

        val lowPeak = bands.slice(0..3).max()
        val highPeak = bands.slice(8..11).max()
        assertTrue("Expected high band energy ($highPeak) > 0.6", highPeak > 0.6f)
        assertTrue("Expected high band ($highPeak) >> low band ($lowPeak)", highPeak - lowPeak > 0.45f)
    }

    @Test
    fun `short sample window computes bounded finite bands`() {
        val analyzer = AudioSpectrumAnalyzer()
        val sampleRate = 48_000
        val bands = FloatArray(8)

        val shortTone = sineWave(freqHz = 1_000f, sampleRate = sampleRate, count = 256, amplitude = 0.5f)
        analyzer.computeBands(
            AudioSampleFrame(samples = shortTone, sampleRate = sampleRate, channelCount = 1, sequence = 3L),
            bands
        )

        bands.forEach { value ->
            assertFalseNaNAndBounded(value)
        }
        assertEquals(8, bands.size)
        assertTrue("Expected mid band peak to respond", bands.max() > 0.4f)
    }

    @Test
    fun `non-finite samples produce finite bounded bands`() {
        val analyzer = AudioSpectrumAnalyzer()
        val bands = FloatArray(10) { 0.9f }
        val samples = sineWave(freqHz = 440f, sampleRate = 44_100, count = 1024)
        samples[0] = Float.NaN
        samples[10] = Float.POSITIVE_INFINITY
        samples[20] = Float.NEGATIVE_INFINITY

        analyzer.computeBands(
            AudioSampleFrame(samples = samples, sampleRate = 44_100, channelCount = 2, sequence = 4L),
            bands
        )

        bands.forEach { assertFalseNaNAndBounded(it) }
    }

    private fun sineWave(freqHz: Float, sampleRate: Int, count: Int, amplitude: Float = 0.8f): FloatArray {
        return FloatArray(count) { i ->
            (amplitude * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
        }
    }

    private fun assertFalseNaNAndBounded(value: Float) {
        assertTrue("Expected finite value in [0f, 1f], was $value", value.isFinite() && value in 0f..1f)
    }
}
