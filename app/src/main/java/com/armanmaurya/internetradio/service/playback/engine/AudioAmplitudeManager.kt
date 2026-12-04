package com.armanmaurya.internetradio.service.playback.engine

import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates playback audio samples and legacy amplitude state from the audio processor pipeline
 * to UI observers.
 */
@Singleton
class AudioAmplitudeManager @Inject constructor() {

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _audioFrame = MutableStateFlow(AudioSampleFrame.EMPTY)
    val audioFrame: StateFlow<AudioSampleFrame> = _audioFrame.asStateFlow()

    fun hasFrameSubscribers(): Boolean = _audioFrame.subscriptionCount.value > 0

    fun updateAudioFrame(frame: AudioSampleFrame) {
        _audioFrame.value = frame
    }

    fun updateAmplitude(rms: Float) {
        _amplitude.value = rms
    }

    fun reset() {
        _amplitude.value = 0f
        _audioFrame.value = AudioSampleFrame.EMPTY
    }
}
