@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.mobile.screens.player.ScrollingWaveform
import com.armanmaurya.internetradio.ui.mobile.screens.player.StationExpandedArtworkPager
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.HeaderPairButton
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.about.AboutTab
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.history.HistoryTab
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics.LyricsTab
import com.armanmaurya.internetradio.ui.shared.components.CAST_CONTAINER_KEY
import com.armanmaurya.internetradio.ui.shared.components.CAST_ICON_KEY
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerUiState
import java.util.Locale

@Composable
internal fun SharedTransitionScope.StationGridWidgetContent(
    widget: PlacedWidget<StationWidgetType>,
    station: RadioStation,
    uiState: PlayerUiState,
    playlist: List<RadioStation>,
    artworkPagerState: PagerState,
    showStationThumbnails: Boolean,
    showCoverArt: Boolean,
    isEditMode: Boolean,
    timerString: String,
    showTimer: Boolean,
    hasInfo: Boolean,
    displayCodec: String,
    displayBitrate: Int,
    hasCodec: Boolean,
    hasBitrate: Boolean,
    volumeLevel: Float,
    isVolumeBoostEnabled: Boolean,
    sleepTimerEndTime: Long?,
    remainingTime: Long,
    sleepTimerProgress: Float,
    showCastDialog: Boolean,
    showVolumeDialog: Boolean,
    showSleepTimerDialog: Boolean,
    searchDialogTrack: String?,
    getCurrentPosition: () -> Long,
    onCollapse: () -> Unit,
    onToggleTimerInfo: () -> Unit,
    onOpenCastDialog: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleCoverArt: () -> Unit,
    onEditStation: (RadioStation) -> Unit,
    onOpenSearch: (String) -> Unit,
    onOpenVolumeDialog: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleRecording: () -> Unit,
    onSyncOffsetChange: (Long) -> Unit,
    onSearchLyrics: ((String, String?) -> Unit)?,
    onSelectLyricsProvider: ((String?) -> Unit)?,
    onResetLyricsQuery: (() -> Unit)?,
    onToggleTrackStarred: (TrackHistoryEntity) -> Unit,
    onLoadMoreHistory: () -> Unit,
    otherRecordingName: String? = null,
    isOtherRecordingPlaying: Boolean = false,
    onSwitchToRecording: (() -> Unit)? = null
) {
    when (widget.type) {
        StationWidgetType.COLLAPSE -> {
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

        StationWidgetType.TIMER_INFO -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = hasInfo) { onToggleTimerInfo() }
                    .animateContentSize()
                    .padding(start = 12.dp, end = if (hasInfo) 8.dp else 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AnimatedContent(
                        targetState = showTimer,
                        label = "StationWidgetTimerTransition"
                    ) { isShowingTimer ->
                        if (isShowingTimer) {
                            Text(
                                text = timerString,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                        } else {
                            val infoText = if (hasBitrate && hasCodec) {
                                stringResource(R.string.player_station_codec_bitrate, displayCodec.uppercase(), displayBitrate.toString())
                            } else if (hasBitrate) {
                                stringResource(R.string.player_station_bitrate_only, displayBitrate.toString())
                            } else {
                                displayCodec.uppercase()
                            }
                            Text(
                                text = infoText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                        }
                    }
                    if (hasInfo) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        StationWidgetType.CAST -> {
            val isCasting = uiState.connectedCastDevice != null
            val shape = RoundedCornerShape(12.dp)
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !showCastDialog,
                    enter = fadeIn(tween(300)),
                    exit = fadeOut(tween(300))
                ) {
                    HeaderPairButton(
                        checked = isCasting,
                        shape = shape,
                        enabled = true,
                        onClick = onOpenCastDialog,
                        modifier = Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = CAST_CONTAINER_KEY),
                            animatedVisibilityScope = this@AnimatedVisibility,
                            enter = fadeIn(tween(300)),
                            exit = fadeOut(tween(300)),
                            boundsTransform = { _, _ -> tween(durationMillis = 350) },
                            clipInOverlayDuringTransition = OverlayClip(shape)
                        )
                    ) {
                        Icon(
                            imageVector = if (isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                            contentDescription = stringResource(R.string.player_cd_cast),
                            modifier = Modifier
                                .sharedElement(
                                    sharedContentState = rememberSharedContentState(key = CAST_ICON_KEY),
                                    animatedVisibilityScope = this@AnimatedVisibility,
                                    boundsTransform = { _, _ -> tween(durationMillis = 350) }
                                )
                                .size(24.dp)
                        )
                    }
                }
            }
        }

        StationWidgetType.FAVORITE -> {
            val isFavorite = uiState.isFavorite
            HeaderPairButton(
                checked = isFavorite,
                shape = RoundedCornerShape(12.dp),
                enabled = true,
                onClick = onToggleFavorite,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = stringResource(R.string.player_cd_toggle_favorite),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        StationWidgetType.ARTWORK -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
            ) {
                StationExpandedArtworkPager(
                    pagerState = artworkPagerState,
                    playlist = playlist,
                    currentStation = station,
                    trackCoverArtUri = uiState.trackCoverArtUri,
                    isFetchingArtwork = uiState.isFetchingArtwork,
                    showStationThumbnails = showStationThumbnails,
                    showCoverArt = showCoverArt,
                    onToggleCoverArt = onToggleCoverArt,
                    userScrollEnabled = !isEditMode
                )
            }
        }

        StationWidgetType.TITLE -> {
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
                    text = station.name,
                    style = if (widget.rowSpan >= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        }

        StationWidgetType.EDIT_STATION -> {
            val enabled = uiState.isFavorite
            FilledTonalIconButton(
                onClick = { onEditStation(station) },
                enabled = enabled,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (enabled) 1f else 0.45f),
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.edit_station_title),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        StationWidgetType.TRACK_PILL -> {
            val bufferingText = stringResource(R.string.player_buffering)
            val noTrackDataText = stringResource(R.string.player_no_track_data)
            val displayTrack = when {
                uiState.retryCountdown != null -> stringResource(R.string.player_retrying_in, uiState.retryCountdown)
                uiState.currentTrack != null -> uiState.currentTrack
                uiState.isLoading -> bufferingText
                else -> noTrackDataText
            }
            val canSearch = displayTrack.isNotBlank() && displayTrack != bufferingText && displayTrack != noTrackDataText

            TrackPill(
                displayTrack = displayTrack.ifBlank { noTrackDataText },
                trackCoverArtUri = if (canSearch) uiState.trackCoverArtUri else null,
                isFetchingArtwork = if (canSearch) uiState.isFetchingArtwork else false,
                canSearch = canSearch,
                isSearchExpanded = searchDialogTrack != null,
                onOpenSearch = onOpenSearch,
                modifier = Modifier.fillMaxSize(),
                horizontalPadding = 0.dp,
                fillHeight = true
            )
        }

        StationWidgetType.WAVEFORM -> {
            val showLiveRecBanner = uiState.isRecording
            val activeAmplitude = if (uiState.isPlaying) uiState.amplitude else 0f
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = if (showLiveRecBanner) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .padding(
                        start = 0.dp,
                        end = if (showLiveRecBanner) 14.dp else 0.dp,
                        top = 4.dp,
                        bottom = 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScrollingWaveform(
                    amplitude = activeAmplitude,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    barColor = if (showLiveRecBanner) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    emptyColor = if (showLiveRecBanner) MaterialTheme.colorScheme.error.copy(alpha = 0.3f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                )
                AnimatedVisibility(
                    visible = showLiveRecBanner,
                    enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(16.dp))
                        val formattedDuration = String.format(
                            Locale.getDefault(),
                            "%02d:%02d",
                            uiState.recordingDuration / 60,
                            uiState.recordingDuration % 60
                        )
                        Text(
                            text = formattedDuration,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        StationWidgetType.VOLUME -> {
            val maxRange = if (uiState.connectedCastDevice == null && isVolumeBoostEnabled) 2.0f else 1.0f
            AdaptiveVolumeWidget(
                colSpan = widget.colSpan,
                rowSpan = widget.rowSpan,
                volumeLevel = volumeLevel,
                maxRange = maxRange,
                isBoostEnabled = isVolumeBoostEnabled,
                showVolumeDialog = showVolumeDialog,
                onVolumeChange = onVolumeChange,
                onOpenVolumeDialog = onOpenVolumeDialog
            )
        }

        StationWidgetType.SLEEP_TIMER -> {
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

        StationWidgetType.PREVIOUS -> {
            val enabled = uiState.hasPrevious && uiState.currentPlaylist.size > 1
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

        StationWidgetType.PLAY_PAUSE -> {
            val iconSize = if (widget.rowSpan >= 2) 36.dp else 28.dp
            FilledIconToggleButton(
                checked = uiState.isPlaying,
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
                if (uiState.isLoading) {
                    LoadingIndicator(
                        modifier = Modifier.size(if (widget.rowSpan >= 2) 32.dp else 24.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (uiState.isPlaying) R.string.player_cd_pause else R.string.player_cd_play),
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }

        StationWidgetType.NEXT -> {
            val enabled = uiState.hasNext && uiState.currentPlaylist.size > 1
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

        StationWidgetType.RECORD -> {
            FilledTonalIconToggleButton(
                checked = uiState.isRecording,
                onCheckedChange = { onToggleRecording() },
                shapes = IconToggleButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp),
                    checkedShape = RoundedCornerShape(14.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    checkedContainerColor = MaterialTheme.colorScheme.error,
                    checkedContentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = stringResource(R.string.player_cd_record),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        StationWidgetType.LYRICS -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                LyricsTab(
                    listState = listState,
                    nestedScrollConnection = nestedScroll,
                    lyricsUiState = uiState.lyricsUiState,
                    trackStartTime = uiState.trackStartTime,
                    syncOffsetMs = uiState.lyricsSyncOffsetMs,
                    isPlaying = uiState.isPlaying,
                    getCurrentPosition = getCurrentPosition,
                    onSyncOffsetChange = onSyncOffsetChange,
                    currentTrack = uiState.cleanTrackName ?: uiState.currentTrack,
                    currentArtist = uiState.cleanArtistName,
                    customQueryTitle = uiState.customLyricsQueryTitle,
                    customQueryArtist = uiState.customLyricsQueryArtist,
                    selectedProviderId = uiState.selectedLyricsProviderId,
                    onSearchLyrics = onSearchLyrics,
                    onSelectProvider = onSelectLyricsProvider,
                    onResetQuery = onResetLyricsQuery
                )
            }
        }

        StationWidgetType.TRACK_HISTORY -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                HistoryTab(
                    trackHistory = uiState.trackHistory,
                    savedTracks = emptyList(),
                    listState = listState,
                    nestedScrollConnection = nestedScroll,
                    onToggleStar = onToggleTrackStarred,
                    onLoadMore = onLoadMoreHistory
                )
            }
        }

        StationWidgetType.SAVED_TRACKS -> {
            SavedTracksGridWidget(
                savedTracks = uiState.savedTracks,
                onToggleStar = onToggleTrackStarred,
                onOpenSearch = onOpenSearch
            )
        }

        StationWidgetType.INFO -> {
            val listState = rememberLazyListState()
            val nestedScroll = rememberNoOpNestedScrollConnection()
            PlayerGridCardFrame {
                AboutTab(
                    station = station,
                    listState = listState,
                    nestedScrollConnection = nestedScroll
                )
            }
        }

        StationWidgetType.VU_METER,
        StationWidgetType.WAVE_RIBBON,
        StationWidgetType.OSCILLOSCOPE,
        StationWidgetType.DOT_MATRIX,
        StationWidgetType.RADIAL_PULSE -> {
            val style = when (widget.type) {
                StationWidgetType.VU_METER -> VisualizerStyle.VU_METER
                StationWidgetType.WAVE_RIBBON -> VisualizerStyle.WAVE_RIBBON
                StationWidgetType.OSCILLOSCOPE -> VisualizerStyle.OSCILLOSCOPE
                StationWidgetType.DOT_MATRIX -> VisualizerStyle.DOT_MATRIX
                StationWidgetType.RADIAL_PULSE -> VisualizerStyle.RADIAL_PULSE
                else -> VisualizerStyle.VU_METER
            }
            AudioVisualizerWidget(
                style = style,
                amplitude = uiState.amplitude,
                isPlaying = uiState.isPlaying,
                isRecordingAlert = uiState.isRecording
            )
        }

        StationWidgetType.MODE_SWITCHER -> {
            AdaptiveModeSwitcherWidget(
                colSpan = widget.colSpan,
                activeMode = ActivePlaybackMode.STATION,
                stationName = station.name,
                recordingName = otherRecordingName,
                isStationPlaying = uiState.isPlaying,
                isRecordingPlaying = isOtherRecordingPlaying,
                onSelectMode = { target ->
                    if (target == ActivePlaybackMode.RECORDING) {
                        onSwitchToRecording?.invoke()
                    }
                }
            )
        }
    }
}
