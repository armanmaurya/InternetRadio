package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.domain.model.CastDevice
import com.armanmaurya.internetradio.domain.model.CastPlaybackState
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingTrack
import com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class OtherSourceStatus(
    val name: String,
    val isPlaying: Boolean
)

/**
 * Pure data-oriented streams, domain repositories, and playback commands for Station widgets.
 * Contains zero widget-owned UI state (no LyricsUiState, History pagination, timers, or dialogs).
 */
class StationPlayerData(
    val session: StateFlow<PlaybackSession>,
    val isLoading: StateFlow<Boolean> = MutableStateFlow(false),
    val isFetchingArtwork: StateFlow<Boolean> = MutableStateFlow(false),
    val audioFrame: StateFlow<AudioSampleFrame> = MutableStateFlow(AudioSampleFrame.EMPTY),
    val retryCountdown: StateFlow<Int?> = MutableStateFlow(null),
    val isFavorite: StateFlow<Boolean> = MutableStateFlow(false),
    val isRecording: StateFlow<Boolean> = MutableStateFlow(false),
    val recordingDuration: StateFlow<Long> = MutableStateFlow(0L),
    val connectedCastDevice: StateFlow<CastDevice?> = MutableStateFlow(null),
    val discoveredCastDevices: StateFlow<List<CastDevice>> = MutableStateFlow(emptyList()),
    val castPlaybackState: StateFlow<CastPlaybackState> = MutableStateFlow(CastPlaybackState.IDLE),
    val castVolume: StateFlow<Float> = MutableStateFlow(1f),
    /** All recordings of the current station, or null while they load. */
    val stationRecordings: StateFlow<List<RecordingFile>?> = MutableStateFlow(null),
    val otherRecording: StateFlow<OtherSourceStatus?> = MutableStateFlow(null),
    val isEditMode: StateFlow<Boolean> = MutableStateFlow(false),
    val getCurrentPosition: () -> Long = { 0L },
    val lyricsRepository: LyricsRepository? = null,
    val trackHistoryRepository: TrackHistoryRepository? = null,
    val overlayHost: PlayerOverlayHost = PlayerOverlayHost(),
    val onCollapse: () -> Unit = {},
    val onTogglePlayPause: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onPlayIndex: (Int) -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
    val onEditStation: (RadioStation) -> Unit = {},
    val onToggleRecording: () -> Unit = {},
    val onSetSleepTimer: (Long) -> Unit = {},
    val onCancelSleepTimer: () -> Unit = {},
    val onVolumeChange: (Float) -> Unit = {},
    val onSyncOffsetChange: (Long) -> Unit = {},
    val onConnectCastDevice: (CastDevice) -> Unit = {},
    val onDisconnectCastDevice: () -> Unit = {},
    val onSwitchToRecording: (() -> Unit)? = null
)

/**
 * Pure data-oriented streams, domain repositories, and playback commands for Recording widgets.
 * Contains zero widget-owned UI state (no LyricsUiState, speed/note/sleep dialogs, etc.).
 */
class RecordingPlayerData(
    val currentRecording: StateFlow<RecordingFile?>,
    val playlist: StateFlow<List<RecordingFile>> = MutableStateFlow(emptyList()),
    val currentIndex: StateFlow<Int> = MutableStateFlow(-1),
    val folderArtworkUri: StateFlow<android.net.Uri?> = MutableStateFlow(null),
    val isPlaying: StateFlow<Boolean> = MutableStateFlow(false),
    val currentPositionMs: StateFlow<Long> = MutableStateFlow(0L),
    val durationMs: StateFlow<Long> = MutableStateFlow(0L),
    val playbackSpeed: StateFlow<Float> = MutableStateFlow(1.0f),
    val isLooping: StateFlow<Boolean> = MutableStateFlow(false),
    val audioFrame: StateFlow<AudioSampleFrame> = MutableStateFlow(AudioSampleFrame.EMPTY),
    val sleepTimerEndTimeMs: StateFlow<Long?> = MutableStateFlow(null),
    val sleepTimerTotalDurationMs: StateFlow<Long> = MutableStateFlow(0L),
    val volume: StateFlow<Float> = MutableStateFlow(1f),
    val activeTrack: StateFlow<RecordingTrack?> = MutableStateFlow(null),
    val lyricsSyncOffsetMs: StateFlow<Long> = MutableStateFlow(0L),
    val otherStation: StateFlow<OtherSourceStatus?> = MutableStateFlow(null),
    val getPositionRealtime: (() -> Long)? = null,
    val lyricsRepository: LyricsRepository? = null,
    val overlayHost: PlayerOverlayHost = PlayerOverlayHost(),
    val onCollapse: () -> Unit = {},
    val onTogglePlayPause: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onSpeedChange: (Float) -> Unit = {},
    val onToggleLoop: () -> Unit = {},
    val onSetSleepTimer: (Long) -> Unit = {},
    val onCancelSleepTimer: () -> Unit = {},
    val onVolumeChange: (Float) -> Unit = {},
    val onSyncOffsetChange: (Long) -> Unit = {},
    val onSaveNote: (RecordingFile, String?) -> Unit = { _, _ -> },
    val onNavigateToRecording: (RecordingFile) -> Unit = {},
    val onSwitchToStation: (() -> Unit)? = null
)
