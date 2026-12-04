@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.repository.LyricsFetchException
import com.armanmaurya.internetradio.domain.repository.LyricsRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.FloatingPillEqualizer
import com.armanmaurya.internetradio.ui.mobile.screens.player.ScrollingWaveform
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SleepTimerDialog
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.VolumeDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.AdaptiveModeSwitcherWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.AdaptiveVolumeWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BindWidgetOverlay
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.OtherSourceStatus
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridCardFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOverlayHost
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberNoOpNestedScrollConnection
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics.LyricsTab
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.CustomLyricsQuery
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.sqrt

class CollapseWidget<T : Enum<T>, D>(
    type: T,
    private val onCollapse: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_collapse,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        FilledTonalIconButton(
            onClick = { onCollapse(data) },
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
}

class PreviousWidget<T : Enum<T>, D>(
    type: T,
    private val hasPreviousFlow: (D) -> Flow<Boolean>,
    private val onPrevious: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_previous,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val enabled by remember(data) { hasPreviousFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        FilledIconButton(
            onClick = { onPrevious(data) },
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
}

class PlayPauseWidget<T : Enum<T>, D>(
    type: T,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val isLoadingFlow: (D) -> Flow<Boolean>,
    private val onTogglePlayPause: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_play_pause,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 4, maxRowSpan = 2,
    defaultColSpan = 2, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isLoading by remember(data) { isLoadingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val iconSize = if (widget.rowSpan >= 2) 36.dp else 28.dp

        FilledIconToggleButton(
            checked = isPlaying,
            onCheckedChange = { onTogglePlayPause(data) },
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
            if (isLoading) {
                LoadingIndicator(
                    modifier = Modifier.size(if (widget.rowSpan >= 2) 32.dp else 24.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(if (isPlaying) R.string.player_cd_pause else R.string.player_cd_play),
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

class NextWidget<T : Enum<T>, D>(
    type: T,
    private val hasNextFlow: (D) -> Flow<Boolean>,
    private val onNext: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_next,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val enabled by remember(data) { hasNextFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        FilledIconButton(
            onClick = { onNext(data) },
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
}

class SleepTimerWidget<T : Enum<T>, D>(
    type: T,
    private val overlayKey: String,
    private val endTimeFlow: (D) -> Flow<Long?>,
    private val totalDurationFlow: (D) -> Flow<Long>,
    private val overlayHost: (D) -> PlayerOverlayHost,
    private val onSetTimer: (D, Long) -> Unit,
    private val onCancelTimer: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_sleep_timer,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val rawEndTime by remember(data) { endTimeFlow(data) }.collectAsStateWithLifecycle(initialValue = null)
        val totalDuration by remember(data) { totalDurationFlow(data) }.collectAsStateWithLifecycle(initialValue = 0L)

        var showDialog by rememberSaveable { mutableStateOf(false) }
        var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

        val activeEndTime = rawEndTime?.takeIf { it > nowMs }
        LaunchedEffect(rawEndTime) {
            if (rawEndTime != null) {
                while (true) {
                    val current = System.currentTimeMillis()
                    nowMs = current
                    if (current >= rawEndTime!!) {
                        onCancelTimer(data)
                        break
                    }
                    delay(1000L)
                }
            }
        }

        val remainingTime = activeEndTime?.let { (it - nowMs).coerceAtLeast(0L) } ?: 0L
        val timerProgress = if (totalDuration > 0L) {
            (remainingTime.toFloat() / totalDuration).coerceIn(0f, 1f)
        } else 0f

        overlayHost(data).BindWidgetOverlay(
            key = overlayKey,
            isOpen = showDialog
        ) {
            SleepTimerDialog(
                showDialog = showDialog,
                activeTimerEndTime = activeEndTime,
                timerProgress = timerProgress,
                onDismissRequest = { showDialog = false },
                onSetTimer = { duration -> onSetTimer(data, duration) },
                onCancelTimer = { onCancelTimer(data) }
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !showDialog,
                enter = fadeIn(tween(300)),
                exit = fadeOut(tween(300))
            ) {
                FilledTonalIconButton(
                    onClick = { showDialog = true },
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
                    if (activeEndTime != null && remainingTime > 0L) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { timerProgress },
                                modifier = Modifier.size(24.dp),
                                color = LocalContentColor.current,
                                trackColor = LocalContentColor.current.copy(alpha = 0.2f),
                                strokeWidth = 2.dp
                            )
                            val mins = ((remainingTime + 59999L) / 60000L).toInt().coerceAtLeast(0)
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
}

class VolumeWidget<T : Enum<T>, D>(
    type: T,
    private val overlayKey: String,
    private val volumeFlow: (D) -> Flow<Float>,
    private val isCastActiveFlow: (D) -> Flow<Boolean>,
    private val isBoostEnabledProvider: @Composable (D) -> Boolean,
    private val overlayHost: (D) -> PlayerOverlayHost,
    private val onVolumeChange: (D, Float) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_volume,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 8,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val volumeLevel by remember(data) { volumeFlow(data) }.collectAsStateWithLifecycle(initialValue = 1f)
        val isCastActive by remember(data) { isCastActiveFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isBoostEnabled = isBoostEnabledProvider(data)
        val maxRange = if (!isCastActive && isBoostEnabled) 2.0f else 1.0f

        var showDialog by rememberSaveable { mutableStateOf(false) }

        overlayHost(data).BindWidgetOverlay(
            key = overlayKey,
            isOpen = showDialog
        ) {
            VolumeDialog(
                showDialog = showDialog,
                onDismissRequest = { showDialog = false },
                volume = volumeLevel,
                onVolumeChange = { onVolumeChange(data, it) },
                isCastActive = isCastActive,
                isVolumeBoostEnabled = isBoostEnabled
            )
        }

        AdaptiveVolumeWidget(
            colSpan = widget.colSpan,
            rowSpan = widget.rowSpan,
            volumeLevel = volumeLevel,
            maxRange = maxRange,
            isBoostEnabled = isBoostEnabled,
            showVolumeDialog = showDialog,
            onVolumeChange = { onVolumeChange(data, it) },
            onOpenVolumeDialog = { showDialog = true }
        )
    }
}

internal data class TrackPillDataSnapshot(
    val displayTrack: String,
    val rawTrackName: String?,
    val coverArtUri: String?,
    val isFetchingArtwork: Boolean,
    val canSearch: Boolean,
    val isStarred: Boolean = false,
    val onToggleStar: (() -> Unit)? = null
)

internal class TrackPillWidget<T : Enum<T>, D>(
    type: T,
    private val overlayKey: String,
    private val overlayHost: (D) -> PlayerOverlayHost,
    private val snapshotProvider: @Composable (D) -> TrackPillDataSnapshot
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_track,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 2,
    defaultColSpan = 6, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val snap = snapshotProvider(data)
        var searchDialogTrack by rememberSaveable { mutableStateOf<String?>(null) }

        overlayHost(data).BindWidgetOverlay(
            key = overlayKey,
            isOpen = searchDialogTrack != null
        ) {
            TrackDialog(
                searchDialogTrack = searchDialogTrack,
                rawTrackName = snap.rawTrackName,
                trackCoverArtUri = snap.coverArtUri,
                isFetchingArtwork = snap.isFetchingArtwork,
                isStarred = snap.isStarred,
                onToggleStar = snap.onToggleStar,
                onDismissRequest = { searchDialogTrack = null }
            )
        }

        TrackPill(
            displayTrack = snap.displayTrack,
            trackCoverArtUri = snap.coverArtUri,
            isFetchingArtwork = snap.isFetchingArtwork,
            canSearch = snap.canSearch,
            isSearchExpanded = searchDialogTrack != null,
            onOpenSearch = { track -> searchDialogTrack = track },
            modifier = Modifier.fillMaxSize(),
            horizontalPadding = 0.dp,
            fillHeight = true
        )
    }
}

internal data class LyricsInputData(
    val trackTitle: String?,
    val artistName: String?,
    val rawTrackTitle: String?,
    val trackStartTimeMs: Long?,
    val syncOffsetMs: Long,
    val isPlaying: Boolean,
    val isFetchingArtwork: Boolean,
    val playbackSpeed: Float = 1.0f,
    val stationUuid: String? = null,
    val getCurrentPosition: () -> Long,
    val lyricsRepository: LyricsRepository?,
    val trackHistoryRepository: TrackHistoryRepository? = null,
    val onSyncOffsetChange: (Long) -> Unit
)

private val CustomLyricsQuerySaver = listSaver<CustomLyricsQuery?, String>(
    save = { query ->
        if (query == null) emptyList() else listOf(query.trackTitle, query.artistName.orEmpty())
    },
    restore = { saved ->
        if (saved.isEmpty()) null else CustomLyricsQuery(saved[0], saved.getOrNull(1)?.ifEmpty { null })
    }
)

internal class LyricsWidget<T : Enum<T>, D>(
    type: T,
    defaultRowSpan: Int = 6,
    private val inputProvider: @Composable (D) -> LyricsInputData
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_lyrics,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = defaultRowSpan
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val input = inputProvider(data)
        val listState = rememberLazyListState()
        val nestedScroll = rememberNoOpNestedScrollConnection()
        val scope = rememberCoroutineScope()

        var customQuery by rememberSaveable(
            input.trackTitle,
            input.artistName,
            input.rawTrackTitle,
            stateSaver = CustomLyricsQuerySaver
        ) {
            mutableStateOf(null)
        }
        var selectedProviderId by rememberSaveable(input.trackTitle, input.artistName, input.rawTrackTitle) {
            mutableStateOf<String?>(null)
        }
        var lyricsUiState by remember { mutableStateOf<LyricsUiState>(LyricsUiState.NotAvailable) }

        val effectiveTrack = customQuery?.trackTitle ?: input.trackTitle ?: input.rawTrackTitle
        val effectiveArtist = if (customQuery != null) customQuery?.artistName else input.artistName

        LaunchedEffect(
            effectiveTrack,
            effectiveArtist,
            input.isFetchingArtwork,
            selectedProviderId,
            customQuery,
            input.lyricsRepository
        ) {
            val repo = input.lyricsRepository
            if (effectiveTrack.isNullOrBlank() || repo == null) {
                lyricsUiState = LyricsUiState.NotAvailable
                return@LaunchedEffect
            }
            if (input.isFetchingArtwork && customQuery == null) {
                lyricsUiState = LyricsUiState.Loading
                return@LaunchedEffect
            }
            lyricsUiState = LyricsUiState.Loading
            val searchResult = try {
                repo.getLyricsSearchResult(effectiveTrack, effectiveArtist)
            } catch (_: LyricsFetchException) {
                lyricsUiState = LyricsUiState.Error
                return@LaunchedEffect
            } catch (_: Exception) {
                lyricsUiState = LyricsUiState.Error
                return@LaunchedEffect
            }

            val candidates = searchResult.allCandidates
            val providerId = selectedProviderId
            val chosen = if (providerId != null) {
                candidates.firstOrNull { it.providerInfo.id.equals(providerId, ignoreCase = true) }
                    ?: try {
                        repo.getLyricsFromProvider(providerId, effectiveTrack, effectiveArtist)
                    } catch (_: Exception) {
                        null
                    }
            } else {
                searchResult.selectedLyrics
            }

            if (chosen != null) {
                val stationUuid = input.stationUuid
                val locator = chosen.locator
                if (stationUuid != null && locator != null) {
                    scope.launch {
                        input.trackHistoryRepository?.updateLyricsLocatorByTitle(
                            stationUuid = stationUuid,
                            trackTitle = effectiveTrack,
                            lyricsLocator = locator
                        )
                    }
                }
                val allCandidates = if (candidates.none { it.providerInfo.id.equals(chosen.providerInfo.id, ignoreCase = true) }) {
                    candidates + chosen
                } else {
                    candidates
                }
                lyricsUiState = LyricsUiState.Success(chosen, allCandidates)
            } else {
                lyricsUiState = LyricsUiState.NotAvailable
            }
        }

        PlayerGridCardFrame {
            LyricsTab(
                listState = listState,
                nestedScrollConnection = nestedScroll,
                lyricsUiState = lyricsUiState,
                trackStartTime = input.trackStartTimeMs,
                syncOffsetMs = input.syncOffsetMs,
                isPlaying = input.isPlaying,
                getCurrentPosition = input.getCurrentPosition,
                onSyncOffsetChange = input.onSyncOffsetChange,
                playbackSpeed = input.playbackSpeed,
                currentTrack = input.trackTitle ?: input.rawTrackTitle,
                currentArtist = input.artistName,
                customQueryTitle = customQuery?.trackTitle,
                customQueryArtist = customQuery?.artistName,
                selectedProviderId = selectedProviderId,
                onSearchLyrics = { title, artist ->
                    val trimmedTitle = title.trim()
                    val trimmedArtist = artist?.trim()?.takeIf { it.isNotBlank() }
                    if (trimmedTitle.isNotBlank()) {
                        customQuery = CustomLyricsQuery(trimmedTitle, trimmedArtist)
                    }
                },
                onSelectProvider = { id ->
                    selectedProviderId = if (id.isNullOrBlank() || id.equals("auto", ignoreCase = true)) {
                        null
                    } else {
                        id
                    }
                },
                onResetQuery = {
                    customQuery = null
                    selectedProviderId = null
                }
            )
        }
    }
}

internal fun computePcmRms(samples: FloatArray): Float {
    if (samples.isEmpty()) return 0f
    var sumSquares = 0.0
    for (sample in samples) {
        sumSquares += sample * sample
    }
    return sqrt(sumSquares / samples.size).toFloat().coerceIn(0f, 1f)
}

class WaveformWidget<T : Enum<T>, D>(
    type: T,
    private val audioFrameFlow: (D) -> Flow<AudioSampleFrame>,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val isRecordingFlow: ((D) -> Flow<Boolean>)? = null,
    private val recordingDurationFlow: ((D) -> Flow<Long>)? = null
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_waveform,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 3,
    defaultColSpan = 5, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val audioFrame by remember(data) { audioFrameFlow(data) }
            .collectAsStateWithLifecycle(initialValue = AudioSampleFrame.EMPTY)
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isRecording = isRecordingFlow?.let { provider ->
            remember(data) { provider(data) }.collectAsStateWithLifecycle(initialValue = false).value
        } ?: false
        val recordingDuration = recordingDurationFlow?.let { provider ->
            remember(data) { provider(data) }.collectAsStateWithLifecycle(initialValue = 0L).value
        } ?: 0L

        val activeAmplitude = remember(audioFrame, isPlaying) {
            if (!isPlaying || audioFrame.isEmpty) 0f else computePcmRms(audioFrame.samples)
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = if (isRecording) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clip(RoundedCornerShape(16.dp))
                .padding(
                    start = 0.dp,
                    end = if (isRecording) 14.dp else 0.dp,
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
                barColor = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                emptyColor = if (isRecording) MaterialTheme.colorScheme.error.copy(alpha = 0.3f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            )
            AnimatedVisibility(
                visible = isRecording,
                enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(16.dp))
                    val formattedDuration = String.format(
                        Locale.getDefault(),
                        "%02d:%02d",
                        recordingDuration / 60,
                        recordingDuration % 60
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
}

class BarVisualizerWidget<T : Enum<T>, D>(
    type: T,
    private val audioFrameFlow: (D) -> Flow<AudioSampleFrame>,
    private val isPlayingFlow: (D) -> Flow<Boolean>
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_bar_visualizer,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 3,
    defaultColSpan = 5, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val audioFrame by remember(data) { audioFrameFlow(data) }
            .collectAsStateWithLifecycle(initialValue = AudioSampleFrame.EMPTY)
        val isPlaying by remember(data) { isPlayingFlow(data) }
            .collectAsStateWithLifecycle(initialValue = false)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clip(RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            FloatingPillEqualizer(
                audioFrame = audioFrame,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

class ModeSwitcherWidget<T : Enum<T>, D>(
    type: T,
    private val activeMode: ActivePlaybackMode,
    private val currentNameFlow: (D) -> Flow<String?>,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val otherSourceFlow: (D) -> Flow<OtherSourceStatus?>,
    private val onSwitchToOther: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_mode_switcher,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 2,
    defaultColSpan = 2, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val currentName by remember(data) { currentNameFlow(data) }.collectAsStateWithLifecycle(initialValue = null)
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val otherSource by remember(data) { otherSourceFlow(data) }.collectAsStateWithLifecycle(initialValue = null)

        val stationName = if (activeMode == ActivePlaybackMode.STATION) currentName else otherSource?.name
        val recordingName = if (activeMode == ActivePlaybackMode.RECORDING) currentName else otherSource?.name
        val isStationPlaying = if (activeMode == ActivePlaybackMode.STATION) isPlaying else (otherSource?.isPlaying == true)
        val isRecordingPlaying = if (activeMode == ActivePlaybackMode.RECORDING) isPlaying else (otherSource?.isPlaying == true)

        AdaptiveModeSwitcherWidget(
            colSpan = widget.colSpan,
            activeMode = activeMode,
            stationName = stationName,
            recordingName = recordingName,
            isStationPlaying = isStationPlaying,
            isRecordingPlaying = isRecordingPlaying,
            onSelectMode = { target ->
                if (target != activeMode) {
                    onSwitchToOther(data)
                }
            }
        )
    }
}
