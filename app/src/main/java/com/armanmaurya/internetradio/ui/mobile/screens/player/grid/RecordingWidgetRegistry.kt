@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.AnalogClockWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.BarVisualizerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.CassetteWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.CollapseWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.DancingPetWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.DigitalClockWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.LyricsInputData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.LyricsWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.MinimalClockWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.ModeSwitcherWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.NextWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.PlayPauseWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.PreviousWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingArtworkWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingForwardWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingGoToWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingInfoWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingLoopWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingNoteWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingRewindWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingSeekBarWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingSpeedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingTitleWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.RecordingTracksWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.SleepTimerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.SpeakersWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StackedClockWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.TrackPillDataSnapshot
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.TrackPillWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.VinylWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.VolumeWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.WaveformWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.recordingPosition
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

object RecordingWidgetRegistry {

    val widgets: List<PlayerWidget<RecordingWidgetType, RecordingPlayerData>> = listOf(
        CollapseWidget(RecordingWidgetType.COLLAPSE) { it.onCollapse() },
        RecordingSpeedWidget,
        RecordingGoToWidget,
        RecordingArtworkWidget,
        VinylWidget(
            type = RecordingWidgetType.VINYL,
            isPlayingFlow = { it.isPlaying },
            artwork = { data, preferTrackCover ->
                val activeTrack by data.activeTrack.collectAsStateWithLifecycle()
                val folderArtworkUri by data.folderArtworkUri.collectAsStateWithLifecycle()
                activeTrack?.coverArtUrl?.takeIf { preferTrackCover && it.isNotBlank() } ?: folderArtworkUri
            },
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        RecordingTitleWidget,
        RecordingNoteWidget,
        TrackPillWidget(
            type = RecordingWidgetType.TRACK_PILL,
            overlayKey = "recording_track_dialog",
            overlayHost = { it.overlayHost }
        ) { data ->
            val recording by data.currentRecording.collectAsStateWithLifecycle()
            val activeTrack by data.activeTrack.collectAsStateWithLifecycle()
            val activeTrackText = activeTrack?.let {
                if (!it.artist.isNullOrBlank()) "${it.title} - ${it.artist}" else it.title
            }
            val noTrackDataText = stringResource(R.string.player_no_track_data)
            val displayTrack = (activeTrackText ?: recording?.stationName.orEmpty()).ifBlank { noTrackDataText }

            TrackPillDataSnapshot(
                displayTrack = displayTrack,
                trackTitle = activeTrack?.title,
                artistName = activeTrack?.artist,
                rawTrackName = activeTrack?.rawTitle,
                coverArtUri = activeTrack?.coverArtUrl,
                isFetchingArtwork = false,
                canSearch = activeTrackText != null
            )
        },
        RecordingRewindWidget,
        RecordingSeekBarWidget,
        RecordingForwardWidget,
        WaveformWidget(
            type = RecordingWidgetType.WAVEFORM,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = { it.isPlaying }
        ),
        BarVisualizerWidget(
            type = RecordingWidgetType.BAR_VISUALIZER,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = { it.isPlaying }
        ),
        VolumeWidget(
            type = RecordingWidgetType.VOLUME,
            overlayKey = "recording_volume_dialog",
            volumeFlow = { it.volume },
            isCastActiveFlow = { flowOf(false) },
            isBoostEnabledProvider = { false },
            overlayHost = { it.overlayHost },
            onVolumeChange = { data, vol -> data.onVolumeChange(vol) }
        ),
        SleepTimerWidget(
            type = RecordingWidgetType.SLEEP_TIMER,
            overlayKey = "recording_sleep_timer_dialog",
            endTimeFlow = { it.sleepTimerEndTimeMs },
            totalDurationFlow = { it.sleepTimerTotalDurationMs },
            overlayHost = { it.overlayHost },
            onSetTimer = { data, duration -> data.onSetSleepTimer(duration) },
            onCancelTimer = { data -> data.onCancelSleepTimer() }
        ),
        PreviousWidget(
            type = RecordingWidgetType.PREVIOUS,
            hasPreviousFlow = { data ->
                combine(data.currentIndex, data.playlist) { idx, list ->
                    idx > 0 && list.size > 1
                }.distinctUntilChanged()
            },
            onPrevious = { it.onPrevious() }
        ),
        PlayPauseWidget(
            type = RecordingWidgetType.PLAY_PAUSE,
            isPlayingFlow = { it.isPlaying },
            isLoadingFlow = { flowOf(false) },
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        NextWidget(
            type = RecordingWidgetType.NEXT,
            hasNextFlow = { data ->
                combine(data.currentIndex, data.playlist) { idx, list ->
                    idx in 0 until list.lastIndex && list.size > 1
                }.distinctUntilChanged()
            },
            onNext = { it.onNext() }
        ),
        RecordingLoopWidget,
        LyricsWidget(
            type = RecordingWidgetType.LYRICS,
            defaultRowSpan = 6
        ) { data ->
            val recording by data.currentRecording.collectAsStateWithLifecycle()
            val activeTrack by data.activeTrack.collectAsStateWithLifecycle()
            val isPlaying by data.isPlaying.collectAsStateWithLifecycle()
            val syncOffsetMs by data.lyricsSyncOffsetMs.collectAsStateWithLifecycle()
            val playbackSpeed by data.playbackSpeed.collectAsStateWithLifecycle()
            val currentPosMs by data.currentPositionMs.collectAsStateWithLifecycle()

            val fallbackTitle = recording?.let { it.stationName.ifBlank { it.fileName } }
            LyricsInputData(
                trackTitle = activeTrack?.title ?: fallbackTitle,
                artistName = activeTrack?.artist,
                rawTrackTitle = activeTrack?.rawTitle,
                trackStartTimeMs = activeTrack?.offsetMs ?: 0L,
                syncOffsetMs = syncOffsetMs,
                isPlaying = isPlaying,
                isFetchingArtwork = false,
                playbackSpeed = playbackSpeed,
                getCurrentPosition = { data.getPositionRealtime?.invoke() ?: currentPosMs },
                lyricsRepository = data.lyricsRepository,
                onSyncOffsetChange = data.onSyncOffsetChange
            )
        },
        RecordingTracksWidget,
        RecordingInfoWidget,
        DigitalClockWidget(RecordingWidgetType.DIGITAL_CLOCK),
        StackedClockWidget(RecordingWidgetType.STACKED_CLOCK),
        AnalogClockWidget(RecordingWidgetType.ANALOG_CLOCK),
        MinimalClockWidget(RecordingWidgetType.MINIMAL_CLOCK),
        SpeakersWidget(
            type = RecordingWidgetType.SPEAKERS,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = { it.isPlaying }
        ),
        CassetteWidget(
            type = RecordingWidgetType.CASSETTE,
            isPlayingFlow = { it.isPlaying },
            positionFlow = { data -> combine(data.currentPositionMs, data.durationMs, ::recordingPosition) },
            labelFlow = { data ->
                combine(data.activeTrack, data.currentRecording) { track, recording ->
                    track?.title?.ifBlank { null } ?: recording?.fileName.orEmpty()
                }.distinctUntilChanged()
            },
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        DancingPetWidget(
            type = RecordingWidgetType.DANCING_PET,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = { it.isPlaying },
            isLoadingFlow = { flowOf(false) },
            isRecordingFlow = { flowOf(false) }
        ),
        ModeSwitcherWidget(
            type = RecordingWidgetType.MODE_SWITCHER,
            activeMode = ActivePlaybackMode.RECORDING,
            currentNameFlow = { data -> data.currentRecording.map { it?.fileName }.distinctUntilChanged() },
            isPlayingFlow = { it.isPlaying },
            otherSourceFlow = { it.otherStation },
            onSwitchToOther = { it.onSwitchToStation?.invoke() }
        )
    )

    val byType: Map<RecordingWidgetType, PlayerWidget<RecordingWidgetType, RecordingPlayerData>> =
        widgets.associateBy { it.type }

    val catalog: Map<RecordingWidgetType, WidgetMeta<RecordingWidgetType>> =
        widgets.associate { it.type to it.meta }

    val categories: Map<RecordingWidgetType, WidgetCategory> =
        widgets.associate { it.type to it.category }

    @Composable
    fun androidx.compose.animation.SharedTransitionScope.Render(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val definition = byType[widget.type] ?: return
        with(definition) {
            Content(widget = widget, data = data)
        }
    }

    @Composable
    fun RenderPreview(type: RecordingWidgetType) {
        byType[type]?.Preview()
    }
}
