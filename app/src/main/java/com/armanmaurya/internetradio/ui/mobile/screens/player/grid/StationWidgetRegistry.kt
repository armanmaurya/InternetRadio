@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.SleepTimerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.SpeakersWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StackedClockWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationArtworkWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationCastWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationEditWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationFavoriteWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationInfoWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationQueueWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationRecordWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationRecordingsWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationSavedTracksWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationTimerInfoWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationTitleWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.StationTrackHistoryWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.TrackPillDataSnapshot
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.TrackPillWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.VinylWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.VolumeWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.WaveformWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.livePositionFlow
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.stationEffectiveIsLoadingFlow
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.stationEffectiveIsPlayingFlow
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

object StationWidgetRegistry {

    val widgets: List<PlayerWidget<StationWidgetType, StationPlayerData>> = listOf(
        CollapseWidget(StationWidgetType.COLLAPSE) { it.onCollapse() },
        StationTimerInfoWidget,
        StationCastWidget,
        StationFavoriteWidget,
        StationArtworkWidget,
        VinylWidget(
            type = StationWidgetType.VINYL,
            isPlayingFlow = ::stationEffectiveIsPlayingFlow,
            artwork = { data, preferTrackCover ->
                val session by data.session.collectAsStateWithLifecycle()
                session.trackCoverArtUri?.takeIf { preferTrackCover && it.isNotBlank() }
                    ?: session.currentStation?.favicon?.takeIf { it.isNotBlank() }
            },
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        StationTitleWidget,
        StationEditWidget,
        TrackPillWidget(
            type = StationWidgetType.TRACK_PILL,
            overlayKey = "station_track_dialog",
            overlayHost = { it.overlayHost }
        ) { data ->
            val session by data.session.collectAsStateWithLifecycle()
            val isLoading by remember(data) { stationEffectiveIsLoadingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
            val isFetchingArtwork by data.isFetchingArtwork.collectAsStateWithLifecycle()
            val retryCountdown by data.retryCountdown.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            val stationUuid = session.currentStation?.stationUuid
            val repo = data.trackHistoryRepository
            val starredFlow = remember(stationUuid, repo) {
                if (stationUuid == null || repo == null) flowOf(emptyList())
                else repo.getStarredTracks(stationUuid)
            }
            val starredTracks by starredFlow.collectAsStateWithLifecycle(initialValue = emptyList())

            val bufferingText = stringResource(R.string.player_buffering)
            val noTrackDataText = stringResource(R.string.player_no_track_data)
            val preferredTrack = session.displayTrackName
            val displayTrack = when {
                retryCountdown != null -> stringResource(R.string.player_retrying_in, retryCountdown!!)
                preferredTrack != null -> preferredTrack
                isLoading -> bufferingText
                else -> noTrackDataText
            }.ifBlank { noTrackDataText }
            val canSearch = displayTrack.isNotBlank() && displayTrack != bufferingText && displayTrack != noTrackDataText
            val isStarred = starredTracks.any { saved ->
                !preferredTrack.isNullOrBlank() && (
                    saved.trackTitle.trim().equals(preferredTrack.trim(), ignoreCase = true) ||
                        (saved.rawTrackTitle.isNotBlank() && session.rawTrackName != null &&
                            saved.rawTrackTitle.trim().equals(session.rawTrackName!!.trim(), ignoreCase = true))
                    )
            }

            TrackPillDataSnapshot(
                displayTrack = displayTrack,
                trackTitle = if (canSearch) session.cleanTrackName else null,
                artistName = if (canSearch) session.cleanArtistName else null,
                rawTrackName = session.rawTrackName,
                coverArtUri = if (canSearch) session.trackCoverArtUri else null,
                isFetchingArtwork = if (canSearch) isFetchingArtwork else false,
                canSearch = canSearch,
                isStarred = isStarred,
                onToggleStar = if (stationUuid != null && !preferredTrack.isNullOrBlank() && repo != null) {
                    {
                        scope.launch {
                            repo.toggleTrackStarred(stationUuid, preferredTrack, !isStarred)
                        }
                    }
                } else null
            )
        },
        WaveformWidget(
            type = StationWidgetType.WAVEFORM,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = ::stationEffectiveIsPlayingFlow
        ),
        BarVisualizerWidget(
            type = StationWidgetType.BAR_VISUALIZER,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = ::stationEffectiveIsPlayingFlow
        ),
        VolumeWidget(
            type = StationWidgetType.VOLUME,
            overlayKey = "station_volume_dialog",
            volumeFlow = { data ->
                combine(
                    data.session.map { it.volume }.distinctUntilChanged(),
                    data.connectedCastDevice,
                    data.castVolume
                ) { localVol, castDevice, castVol ->
                    if (castDevice != null) castVol else localVol
                }
            },
            isCastActiveFlow = { data -> data.connectedCastDevice.map { it != null }.distinctUntilChanged() },
            isBoostEnabledProvider = { LocalAppPreferences.current.enableVolumeBoost },
            overlayHost = { it.overlayHost },
            onVolumeChange = { data, vol -> data.onVolumeChange(vol) }
        ),
        SleepTimerWidget(
            type = StationWidgetType.SLEEP_TIMER,
            overlayKey = "station_sleep_timer_dialog",
            endTimeFlow = { data -> data.session.map { it.sleepTimerEndTime }.distinctUntilChanged() },
            totalDurationFlow = { data -> data.session.map { it.sleepTimerTotalDuration }.distinctUntilChanged() },
            overlayHost = { it.overlayHost },
            onSetTimer = { data, duration -> data.onSetSleepTimer(duration) },
            onCancelTimer = { data -> data.onCancelSleepTimer() }
        ),
        PreviousWidget(
            type = StationWidgetType.PREVIOUS,
            hasPreviousFlow = { data ->
                data.session.map { it.currentPlaylist.size > 1 }.distinctUntilChanged()
            },
            onPrevious = { it.onPrevious() }
        ),
        PlayPauseWidget(
            type = StationWidgetType.PLAY_PAUSE,
            isPlayingFlow = ::stationEffectiveIsPlayingFlow,
            isLoadingFlow = ::stationEffectiveIsLoadingFlow,
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        NextWidget(
            type = StationWidgetType.NEXT,
            hasNextFlow = { data ->
                data.session.map { it.currentPlaylist.size > 1 }.distinctUntilChanged()
            },
            onNext = { it.onNext() }
        ),
        StationRecordWidget,
        LyricsWidget(
            type = StationWidgetType.LYRICS,
            defaultRowSpan = 6
        ) { data ->
            val session by data.session.collectAsStateWithLifecycle()
            val isPlaying by remember(data) { stationEffectiveIsPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
            val isFetchingArtwork by data.isFetchingArtwork.collectAsStateWithLifecycle()
            LyricsInputData(
                trackTitle = session.cleanTrackName ?: session.currentTrack,
                artistName = session.cleanArtistName,
                rawTrackTitle = session.currentTrack,
                trackStartTimeMs = session.trackStartTime,
                syncOffsetMs = session.lyricsSyncOffsetMs,
                isPlaying = isPlaying,
                isFetchingArtwork = isFetchingArtwork,
                stationUuid = session.currentStation?.stationUuid,
                getCurrentPosition = data.getCurrentPosition,
                lyricsRepository = data.lyricsRepository,
                trackHistoryRepository = data.trackHistoryRepository,
                onSyncOffsetChange = data.onSyncOffsetChange
            )
        },
        StationTrackHistoryWidget,
        StationSavedTracksWidget,
        StationQueueWidget,
        StationRecordingsWidget,
        StationInfoWidget,
        DigitalClockWidget(StationWidgetType.DIGITAL_CLOCK),
        StackedClockWidget(StationWidgetType.STACKED_CLOCK),
        AnalogClockWidget(StationWidgetType.ANALOG_CLOCK),
        MinimalClockWidget(StationWidgetType.MINIMAL_CLOCK),
        SpeakersWidget(
            type = StationWidgetType.SPEAKERS,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = ::stationEffectiveIsPlayingFlow
        ),
        CassetteWidget(
            type = StationWidgetType.CASSETTE,
            isPlayingFlow = ::stationEffectiveIsPlayingFlow,
            positionFlow = { livePositionFlow(it.session) },
            labelFlow = { data ->
                data.session.map { it.displayTrackName?.ifBlank { null } ?: it.currentStation?.name.orEmpty() }
                    .distinctUntilChanged()
            },
            onTogglePlayPause = { it.onTogglePlayPause() }
        ),
        DancingPetWidget(
            type = StationWidgetType.DANCING_PET,
            audioFrameFlow = { it.audioFrame },
            isPlayingFlow = ::stationEffectiveIsPlayingFlow,
            isLoadingFlow = ::stationEffectiveIsLoadingFlow,
            isRecordingFlow = { it.isRecording }
        ),
        ModeSwitcherWidget(
            type = StationWidgetType.MODE_SWITCHER,
            activeMode = ActivePlaybackMode.STATION,
            currentNameFlow = { data -> data.session.map { it.currentStation?.name }.distinctUntilChanged() },
            isPlayingFlow = ::stationEffectiveIsPlayingFlow,
            otherSourceFlow = { it.otherRecording },
            onSwitchToOther = { it.onSwitchToRecording?.invoke() }
        )
    )

    val byType: Map<StationWidgetType, PlayerWidget<StationWidgetType, StationPlayerData>> =
        widgets.associateBy { it.type }

    val catalog: Map<StationWidgetType, WidgetMeta<StationWidgetType>> =
        widgets.associate { it.type to it.meta }

    val categories: Map<StationWidgetType, WidgetCategory> =
        widgets.associate { it.type to it.category }

    @Composable
    fun androidx.compose.animation.SharedTransitionScope.Render(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val definition = byType[widget.type] ?: return
        with(definition) {
            Content(widget = widget, data = data)
        }
    }

    @Composable
    fun RenderPreview(type: StationWidgetType) {
        byType[type]?.Preview()
    }
}
