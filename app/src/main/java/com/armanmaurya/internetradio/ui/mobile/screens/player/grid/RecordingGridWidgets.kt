@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.screens.player.ScrollingWaveform
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.HeaderPairButton
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingArtworkContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingTracksTabPage
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SPEED_CONTAINER_KEY
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SPEED_VALUE_KEY
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.WaterWaveProgressPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.formatPlaybackSpeed
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.rememberSmoothRecordingFraction
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.about.RecordingAboutTab
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics.LyricsTab
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingPlayerUiState

@Composable
internal fun SharedTransitionScope.RecordingGridWidgetContent(
    widget: PlacedWidget<RecordingWidgetType>,
    recording: RecordingFile,
    recordingUiState: RecordingPlayerUiState,
    effectiveDuration: Long,
    showStationThumbnails: Boolean,
    showCoverArt: Boolean,
    sleepTimerEndTime: Long?,
    remainingTime: Long,
    sleepTimerProgress: Float,
    showSpeedDialog: Boolean,
    showVolumeDialog: Boolean,
    showSleepTimerDialog: Boolean,
    searchDialogTrack: String?,
    getPositionRealtime: (() -> Long)?,
    onCollapse: () -> Unit,
    onOpenSpeedDialog: () -> Unit,
    onNavigateToRecording: (RecordingFile) -> Unit,
    onToggleCoverArt: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onSaveNote: (RecordingFile, String?) -> Unit,
    onOpenSearch: (String) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenVolumeDialog: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleLoop: () -> Unit,
    onSyncOffsetChange: (Long) -> Unit,
    onSearchLyrics: (String, String?) -> Unit,
    onSelectLyricsProvider: (String?) -> Unit,
    onResetLyricsQuery: () -> Unit,
    otherStationName: String? = null,
    isOtherStationPlaying: Boolean = false,
    onSwitchToStation: (() -> Unit)? = null
) {
    val activeTrack = recordingUiState.activeTrack
    val activeTrackText = activeTrack?.let {
        if (!it.artist.isNullOrBlank()) "${it.title} - ${it.artist}" else it.title
    }

    when (widget.type) {
        RecordingWidgetType.COLLAPSE -> {
            FilledTonalIconButton(
                onClick = onCollapse,
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(12.dp),
                    pressedShape = RoundedCornerShape(6.dp)
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_cd_collapse),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        RecordingWidgetType.SPEED -> {
            val shape = RoundedCornerShape(12.dp)
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !showSpeedDialog,
                    enter = fadeIn(tween(300)),
                    exit = fadeOut(tween(300))
                ) {
                    HeaderPairButton(
                        checked = recordingUiState.playbackSpeed != 1.0f,
                        shape = shape,
                        enabled = true,
                        onClick = onOpenSpeedDialog,
                        modifier = Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = SPEED_CONTAINER_KEY),
                            animatedVisibilityScope = this@AnimatedVisibility,
                            enter = fadeIn(tween(300)),
                            exit = fadeOut(tween(300)),
                            boundsTransform = { _, _ -> tween(durationMillis = 350) },
                            clipInOverlayDuringTransition = OverlayClip(shape)
                        )
                    ) {
                        Text(
                            text = formatPlaybackSpeed(recordingUiState.playbackSpeed),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.sharedElement(
                                sharedContentState = rememberSharedContentState(key = SPEED_VALUE_KEY),
                                animatedVisibilityScope = this@AnimatedVisibility,
                                boundsTransform = { _, _ -> tween(durationMillis = 350) }
                            )
                        )
                    }
                }
            }
        }

        RecordingWidgetType.GO_TO_RECORDING -> {
            HeaderPairButton(
                checked = false,
                shape = RoundedCornerShape(12.dp),
                enabled = true,
                onClick = {
                    onCollapse()
                    onNavigateToRecording(recording)
                },
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.NearMe,
                    contentDescription = stringResource(R.string.recording_cd_go_to_recording),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        RecordingWidgetType.ARTWORK -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
            ) {
                RecordingArtworkContent(
                    folderArtworkUri = recordingUiState.folderArtworkUri,
                    trackCoverArtUrl = activeTrack?.coverArtUrl,
                    showStationThumbnails = showStationThumbnails,
                    showCoverArt = showCoverArt,
                    onToggleCoverArt = onToggleCoverArt
                )
            }
        }

        RecordingWidgetType.TITLE -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = recording.fileName,
                    style = if (widget.rowSpan >= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        }

        RecordingWidgetType.NOTE -> {
            AdaptiveNoteWidget(
                colSpan = widget.colSpan,
                rowSpan = widget.rowSpan,
                note = recording.note,
                onOpenNoteDialog = onOpenNoteDialog
            )
        }

        RecordingWidgetType.TRACK_PILL -> {
            val noTrackDataText = stringResource(R.string.player_no_track_data)
            val displayTrack = activeTrackText ?: recording.stationName.ifBlank { noTrackDataText }

            TrackPill(
                displayTrack = displayTrack.ifBlank { noTrackDataText },
                trackCoverArtUri = activeTrack?.coverArtUrl,
                isFetchingArtwork = false,
                canSearch = activeTrackText != null,
                isSearchExpanded = searchDialogTrack != null,
                onOpenSearch = onOpenSearch,
                modifier = Modifier.fillMaxSize(),
                horizontalPadding = 0.dp,
                fillHeight = true
            )
        }

        RecordingWidgetType.REWIND_5S -> {
            FilledTonalIconButton(
                onClick = {
                    val basePos = getPositionRealtime?.invoke() ?: recordingUiState.currentPositionMs
                    onSeek((basePos - 5_000L).coerceAtLeast(0L))
                },
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Replay5,
                    contentDescription = stringResource(R.string.recording_cd_rewind_5s),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        RecordingWidgetType.SEEK_BAR -> {
            var isScrubbing by remember(recording.uri) { mutableStateOf(false) }
            var scrubFraction by remember(recording.uri) { mutableFloatStateOf(0f) }
            val smoothFractionState = rememberSmoothRecordingFraction(
                recordingUri = recording.uri,
                currentPositionMs = recordingUiState.currentPositionMs,
                durationMs = effectiveDuration,
                isPlaying = recordingUiState.isPlaying,
                playbackSpeed = recordingUiState.playbackSpeed,
                getCurrentPositionRealtime = getPositionRealtime
            )
            val displayPosMs = if (isScrubbing) {
                (scrubFraction.coerceIn(0f, 1f) * effectiveDuration).toLong()
            } else {
                recordingUiState.currentPositionMs
            }
            val elapsedText = DateUtils.formatElapsedTime((displayPosMs / 1000L).coerceAtLeast(0L))
            val totalText = if (effectiveDuration > 1L) DateUtils.formatElapsedTime(effectiveDuration / 1000L) else "00:00"

            WaterWaveProgressPill(
                recordingUri = recording.uri,
                fractionProvider = {
                    if (isScrubbing) scrubFraction.coerceIn(0f, 1f) else smoothFractionState.value
                },
                isPlaying = recordingUiState.isPlaying,
                isScrubbing = isScrubbing,
                elapsedText = elapsedText,
                totalText = totalText,
                onScrubStart = { frac ->
                    isScrubbing = true
                    scrubFraction = frac
                },
                onScrubDrag = { frac -> scrubFraction = frac },
                onScrubEnd = {
                    onSeek((scrubFraction * effectiveDuration).toLong())
                    isScrubbing = false
                },
                onScrubCancel = { isScrubbing = false },
                onTapSeek = { frac -> onSeek((frac * effectiveDuration).toLong()) },
                modifier = Modifier.fillMaxSize()
            )
        }

        RecordingWidgetType.FORWARD_5S -> {
            FilledTonalIconButton(
                onClick = {
                    val basePos = getPositionRealtime?.invoke() ?: recordingUiState.currentPositionMs
                    onSeek((basePos + 5_000L).coerceAtMost(effectiveDuration))
                },
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Forward5,
                    contentDescription = stringResource(R.string.recording_cd_forward_5s),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        RecordingWidgetType.WAVEFORM -> {
            val activeAmplitude = if (recordingUiState.isPlaying) recordingUiState.amplitude else 0f
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScrollingWaveform(
                    amplitude = activeAmplitude,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    barColor = MaterialTheme.colorScheme.primary,
                    emptyColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                )
            }
        }

        RecordingWidgetType.VOLUME -> {
            AdaptiveVolumeWidget(
                colSpan = widget.colSpan,
                rowSpan = widget.rowSpan,
                volumeLevel = recordingUiState.volume,
                maxRange = 1.0f,
                isBoostEnabled = false,
                showVolumeDialog = showVolumeDialog,
                onVolumeChange = onVolumeChange,
                onOpenVolumeDialog = onOpenVolumeDialog
            )
        }

        RecordingWidgetType.SLEEP_TIMER -> {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !showSleepTimerDialog,
                    enter = fadeIn(tween(300)),
                    exit = fadeOut(tween(300))
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenSleepTimer,
                        shapes = IconButtonShapes(
                            shape = RoundedCornerShape(16.dp),
                            pressedShape = RoundedCornerShape(10.dp)
                        ),
                        modifier = Modifier
                            .sharedBounds(
                                sharedContentState = rememberSharedContentState(key = "sleep_timer_container"),
                                animatedVisibilityScope = this@AnimatedVisibility,
                                enter = fadeIn(tween(300)),
                                exit = fadeOut(tween(300)),
                                boundsTransform = { _, _ -> tween(durationMillis = 350) },
                                clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(16.dp))
                            )
                            .fillMaxSize()
                    ) {
                        if (sleepTimerEndTime != null && remainingTime > 0L) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { sleepTimerProgress },
                                    modifier = Modifier.size(24.dp),
                                    color = LocalContentColor.current,
                                    trackColor = LocalContentColor.current.copy(alpha = 0.2f),
                                    strokeWidth = 2.dp
                                )
                                val mins = ((remainingTime.coerceAtLeast(0L) + 59999L) / 60000L).toInt().coerceAtLeast(0)
                                Text(
                                    text = mins.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = LocalContentColor.current
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = stringResource(R.string.player_sleep_timer_title),
                                modifier = Modifier
                                    .sharedElement(
                                        sharedContentState = rememberSharedContentState(key = "sleep_timer_icon"),
                                        animatedVisibilityScope = this@AnimatedVisibility,
                                        boundsTransform = { _, _ -> tween(durationMillis = 350) }
                                    )
                                    .size(24.dp)
                            )
                        }
                    }
                }
            }
        }

        RecordingWidgetType.PREVIOUS -> {
            val enabled = recordingUiState.hasPrevious && recordingUiState.playlist.size > 1
            FilledIconButton(
                onClick = onPrevious,
                enabled = enabled,
                shapes = IconButtonShapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp)
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.player_cd_previous),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        RecordingWidgetType.PLAY_PAUSE -> {
            val iconSize = if (widget.rowSpan >= 2) 36.dp else 28.dp
            FilledIconToggleButton(
                checked = recordingUiState.isPlaying,
                onCheckedChange = { onTogglePlayPause() },
                shapes = IconToggleButtonShapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(8.dp),
                    checkedShape = RoundedCornerShape(16.dp)
                ),
                colors = IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (recordingUiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(if (recordingUiState.isPlaying) R.string.player_cd_pause else R.string.player_cd_play),
                    modifier = Modifier.size(iconSize)
                )
            }
        }

        RecordingWidgetType.NEXT -> {
            val enabled = recordingUiState.hasNext && recordingUiState.playlist.size > 1
            FilledIconButton(
                onClick = onNext,
                enabled = enabled,
                shapes = IconButtonShapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp)
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.player_cd_next),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        RecordingWidgetType.LOOP -> {
            FilledTonalIconToggleButton(
                checked = recordingUiState.isLooping,
                onCheckedChange = { onToggleLoop() },
                shapes = IconToggleButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp),
                    checkedShape = RoundedCornerShape(14.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (recordingUiState.isLooping) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = stringResource(
                        if (recordingUiState.isLooping) R.string.recording_cd_loop_enabled
                        else R.string.recording_cd_loop_disabled
                    ),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        RecordingWidgetType.LYRICS -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                LyricsTab(
                    listState = listState,
                    nestedScrollConnection = nestedScroll,
                    lyricsUiState = recordingUiState.lyricsUiState,
                    trackStartTime = activeTrack?.offsetMs ?: 0L,
                    syncOffsetMs = recordingUiState.lyricsSyncOffsetMs,
                    isPlaying = recordingUiState.isPlaying,
                    getCurrentPosition = { getPositionRealtime?.invoke() ?: recordingUiState.currentPositionMs },
                    onSyncOffsetChange = onSyncOffsetChange,
                    playbackSpeed = recordingUiState.playbackSpeed,
                    currentTrack = activeTrack?.title ?: recording.stationName.ifBlank { recording.fileName },
                    currentArtist = activeTrack?.artist,
                    customQueryTitle = recordingUiState.customLyricsQueryTitle,
                    customQueryArtist = recordingUiState.customLyricsQueryArtist,
                    selectedProviderId = recordingUiState.selectedLyricsProviderId,
                    onSearchLyrics = onSearchLyrics,
                    onSelectProvider = onSelectLyricsProvider,
                    onResetQuery = onResetLyricsQuery
                )
            }
        }

        RecordingWidgetType.TRACK_HISTORY -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                RecordingTracksTabPage(
                    recording = recording,
                    currentPositionMs = recordingUiState.currentPositionMs,
                    listState = listState,
                    nestedScrollConnection = nestedScroll,
                    onSeek = onSeek
                )
            }
        }

        RecordingWidgetType.INFO -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                RecordingAboutTab(
                    recording = recording,
                    effectiveDurationMs = effectiveDuration,
                    listState = listState,
                    nestedScrollConnection = nestedScroll,
                    onSaveNote = { updatedNote -> onSaveNote(recording, updatedNote) },
                    onGoToRecording = {
                        onCollapse()
                        onNavigateToRecording(recording)
                    }
                )
            }
        }

        RecordingWidgetType.VU_METER,
        RecordingWidgetType.WAVE_RIBBON,
        RecordingWidgetType.OSCILLOSCOPE,
        RecordingWidgetType.DOT_MATRIX,
        RecordingWidgetType.RADIAL_PULSE -> {
            val style = when (widget.type) {
                RecordingWidgetType.VU_METER -> VisualizerStyle.VU_METER
                RecordingWidgetType.WAVE_RIBBON -> VisualizerStyle.WAVE_RIBBON
                RecordingWidgetType.OSCILLOSCOPE -> VisualizerStyle.OSCILLOSCOPE
                RecordingWidgetType.DOT_MATRIX -> VisualizerStyle.DOT_MATRIX
                RecordingWidgetType.RADIAL_PULSE -> VisualizerStyle.RADIAL_PULSE
                else -> VisualizerStyle.VU_METER
            }
            AudioVisualizerWidget(
                style = style,
                amplitude = recordingUiState.amplitude,
                isPlaying = recordingUiState.isPlaying
            )
        }

        RecordingWidgetType.MODE_SWITCHER -> {
            AdaptiveModeSwitcherWidget(
                colSpan = widget.colSpan,
                activeMode = ActivePlaybackMode.RECORDING,
                stationName = otherStationName,
                recordingName = recording.fileName,
                isStationPlaying = isOtherStationPlaying,
                isRecordingPlaying = recordingUiState.isPlaying,
                onSelectMode = { target ->
                    if (target == ActivePlaybackMode.STATION) {
                        onSwitchToStation?.invoke()
                    }
                }
            )
        }
    }
}
