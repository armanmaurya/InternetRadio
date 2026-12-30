package com.armanmaurya.internetradio.core.media.dsp

import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin radix-2 FFT and logarithmic musical band analyzer operating on [AudioSampleFrame].
 *
 * Preallocates FFT scratch buffers and lookup tables so UI visualizers can compute smooth,
 * real-time frequency bands without per-frame allocations.
 */
class AudioSpectrumAnalyzer(
    val fftSize: Int = DEFAULT_FFT_SIZE,
    private val minFreqHz: Float = DEFAULT_MIN_FREQ_HZ,
    private val maxFreqHz: Float = DEFAULT_MAX_FREQ_HZ,
    private val noiseFloorDb: Float = DEFAULT_NOISE_FLOOR_DB,
    private val ceilingDb: Float = DEFAULT_CEILING_DB
) {

    init {
        require(fftSize >= 64 && (fftSize and (fftSize - 1)) == 0) {
            "fftSize must be a power of two >= 64, was $fftSize"
        }
        require(minFreqHz > 0f && maxFreqHz > minFreqHz) {
            "Invalid frequency range [$minFreqHz, $maxFreqHz]"
        }
        require(ceilingDb > noiseFloorDb) {
            "ceilingDb ($ceilingDb) must exceed noiseFloorDb ($noiseFloorDb)"
        }
    }

    private val halfSize = fftSize / 2
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val magnitudes = FloatArray(halfSize)

    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (fftSize - 1))).toFloat()
    }

    private val cosTable = FloatArray(halfSize) { k ->
        cos(-2.0 * PI * k / fftSize).toFloat()
    }
    private val sinTable = FloatArray(halfSize) { k ->
        sin(-2.0 * PI * k / fftSize).toFloat()
    }

    private val bitReversedIndices = IntArray(fftSize).also { table ->
        val bits = Integer.numberOfTrailingZeros(fftSize)
        for (i in 0 until fftSize) {
            table[i] = Integer.reverse(i) ushr (32 - bits)
        }
    }

    /**
     * Computes normalized frequency band energies in `[0f, 1f]` into [outBands].
     */
    fun computeBands(frame: AudioSampleFrame, outBands: FloatArray) {
        if (outBands.isEmpty()) return
        if (frame.isEmpty) {
            outBands.fill(0f)
            return
        }

        val samples = frame.samples
        val activeCount = minOf(samples.size, fftSize)
        val sourceOffset = samples.size - activeCount

        real.fill(0f)
        imag.fill(0f)

        if (activeCount == fftSize) {
            for (i in 0 until fftSize) {
                val target = bitReversedIndices[i]
                val sample = samples[sourceOffset + i].let { if (it.isFinite()) it else 0f }
                real[target] = sample * hannWindow[i]
            }
        } else {
            val denom = (activeCount - 1).coerceAtLeast(1)
            for (i in 0 until activeCount) {
                val window = (0.5 - 0.5 * cos(2.0 * PI * i / denom)).toFloat()
                val target = bitReversedIndices[i]
                val sample = samples[sourceOffset + i].let { if (it.isFinite()) it else 0f }
                real[target] = sample * window
            }
        }

        runFft()

        // Hann coherent gain is 0.5, so scale by 4 / activeCount (2 / activeCount / 0.5)
        // to map a full-scale sine wave close to unit magnitude.
        val scale = 4f / activeCount.toFloat()
        magnitudes[0] = 0f // Ignore DC offset
        for (bin in 1 until halfSize) {
            val mag = hypot(real[bin], imag[bin]) * scale
            magnitudes[bin] = if (mag.isFinite()) mag else 0f
        }

        mapBinsToLogBands(sampleRate = frame.sampleRate, outBands = outBands)
    }

    private fun runFft() {
        var halfStep = 1
        while (halfStep < fftSize) {
            val step = halfStep shl 1
            val twiddleStep = fftSize / step
            for (groupStart in 0 until fftSize step step) {
                for (pair in 0 until halfStep) {
                    val evenIdx = groupStart + pair
                    val oddIdx = evenIdx + halfStep
                    val twiddleIdx = pair * twiddleStep
                    val wr = cosTable[twiddleIdx]
                    val wi = sinTable[twiddleIdx]

                    val oddReal = real[oddIdx]
                    val oddImag = imag[oddIdx]
                    val tempReal = wr * oddReal - wi * oddImag
                    val tempImag = wr * oddImag + wi * oddReal

                    real[oddIdx] = real[evenIdx] - tempReal
                    imag[oddIdx] = imag[evenIdx] - tempImag
                    real[evenIdx] += tempReal
                    imag[evenIdx] += tempImag
                }
            }
            halfStep = step
        }
    }

    private fun mapBinsToLogBands(sampleRate: Int, outBands: FloatArray) {
        val bandCount = outBands.size
        val nyquist = sampleRate * 0.5f
        val effectiveMin = minFreqHz.coerceAtMost(nyquist * 0.5f)
        val effectiveMax = minOf(maxFreqHz, nyquist * 0.9f).coerceAtLeast(effectiveMin * 1.1f)
        val logRatio = ln((effectiveMax / effectiveMin).toDouble())
        val dbSpan = ceilingDb - noiseFloorDb
        val binResolution = sampleRate.toFloat() / fftSize.toFloat()

        for (band in 0 until bandCount) {
            val fLow = effectiveMin * kotlin.math.exp(logRatio * band / bandCount).toFloat()
            val fHigh = effectiveMin * kotlin.math.exp(logRatio * (band + 1) / bandCount).toFloat()

            val lowBinF = (fLow / binResolution).coerceIn(1f, (halfSize - 1).toFloat())
            val highBinF = (fHigh / binResolution).coerceIn(lowBinF, (halfSize - 1).toFloat())

            val bandRms = if (highBinF - lowBinF < 1f) {
                val centerBinF = 0.5f * (lowBinF + highBinF)
                val b0 = centerBinF.toInt().coerceIn(1, halfSize - 2)
                val frac = (centerBinF - b0).coerceIn(0f, 1f)
                magnitudes[b0] * (1f - frac) + magnitudes[b0 + 1] * frac
            } else {
                val lowBin = lowBinF.toInt().coerceIn(1, halfSize - 1)
                val highBin = maxOf(lowBin + 1, highBinF.toInt()).coerceIn(lowBin + 1, halfSize)
                var energySum = 0.0
                for (bin in lowBin until highBin) {
                    val mag = magnitudes[bin]
                    energySum += mag * mag
                }
                sqrt(energySum / (highBin - lowBin)).toFloat()
            }

            // Gentle brightness tilt compensates for typical 1/f spectral roll-off in music
            val brightnessTilt = 1f + 0.6f * (band.toFloat() / (bandCount - 1).coerceAtLeast(1))
            val db = 20f * log10(bandRms * brightnessTilt + EPSILON)
            val rawNormalized = (db - noiseFloorDb) / dbSpan
            val normalized = if (rawNormalized.isFinite()) rawNormalized.coerceIn(0f, 1f) else 0f
            outBands[band] = normalized.pow(RESPONSE_GAMMA)
        }
    }

    companion object {
        const val DEFAULT_FFT_SIZE = 1024
        const val DEFAULT_MIN_FREQ_HZ = 65f
        const val DEFAULT_MAX_FREQ_HZ = 12_000f
        const val DEFAULT_NOISE_FLOOR_DB = -52f
        const val DEFAULT_CEILING_DB = -6f
        private const val RESPONSE_GAMMA = 0.85f
        private const val EPSILON = 1e-6f
    }
}
