package com.armanmaurya.internetradio.domain.controller

import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import com.armanmaurya.internetradio.domain.model.RadioStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private val DefaultPlayerAudioFrameFlow: StateFlow<AudioSampleFrame> =
    MutableStateFlow(AudioSampleFrame.EMPTY)

interface PlayerController {
    val playbackSession: StateFlow<PlaybackSession>
    val isBuffering: StateFlow<Boolean>
    val isError: StateFlow<Boolean>
    val isFetchingArtwork: StateFlow<Boolean>
    val currentPlaylistSnapshot: List<RadioStation>
    val currentPosition: Long
    val amplitude: StateFlow<Float>
    val audioFrame: StateFlow<AudioSampleFrame>
        get() = DefaultPlayerAudioFrameFlow

    fun syncAndroidAutoContext(stations: List<RadioStation>, startIndex: Int, source: PlaybackSource)
    fun play(
        stations: List<RadioStation>,
        startIndex: Int,
        source: PlaybackSource = PlaybackSource.None,
        playWhenReady: Boolean = true
    )
    fun updateCurrentStation(updatedStation: RadioStation, oldUuid: String? = null)
    fun playIndex(index: Int)
    fun next()
    fun previous()
    fun pause()
    fun togglePlayPause()
    fun setVolume(volume: Float, persistForStation: Boolean = false)
    fun stop()
    fun setSleepTimer(durationMillis: Long)
    fun cancelSleepTimer()
    fun setLyricsSyncOffset(offsetMs: Long)
    fun updateAmplitude(rms: Float)
}
