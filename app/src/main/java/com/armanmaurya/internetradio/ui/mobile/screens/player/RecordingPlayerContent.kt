@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniPlayerContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingArtworkContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingNoteEditDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingSpeedDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SleepTimerDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.VolumeDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.rememberSmoothRecordingFraction
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridContainer
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridEngine
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingGridWidgetContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerLayoutUiController
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingPlayerUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun RecordingPlayerContent(
    isWidescreen: Boolean,
    recordingUiState: RecordingPlayerUiState,
    progress: Float,
    onCollapse: () -> Unit,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onPlayRecordingItem: (RecordingFile, List<RecordingFile>) -> Unit = { _, _ -> },
    onSpeedChange: (Float) -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onSetSleepTimer: (Long) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onSyncOffsetChange: (Long) -> Unit = {},
    onSearchLyrics: (String, String?) -> Unit = { _, _ -> },
    onSelectLyricsProvider: (String?) -> Unit = {},
    onResetLyricsQuery: () -> Unit = {},
    getPositionRealtime: (() -> Long)? = null,
    onSaveNote: (RecordingFile, String?) -> Unit = { _, _ -> },
    onDeleteRecordingItem: (RecordingFile) -> Unit = {},
    onNavigateToRecording: (RecordingFile) -> Unit = {},
    onDialogOpenChange: (Boolean) -> Unit = {},
    onEditModeChange: (Boolean) -> Unit = {},
    gridLayout: PlayerGridLayout<RecordingWidgetType>? = null,
    onGridLayoutChange: ((PlayerGridLayout<RecordingWidgetType>) -> Unit)? = null,
    onResetGridLayout: (() -> Unit)? = null,
    customGridLayouts: Map<PlayerOrientation, PlayerGridLayout<RecordingWidgetType>>? = null,
    onOrientationGridLayoutChange: ((PlayerOrientation, PlayerGridLayout<RecordingWidgetType>, GridSpec) -> Unit)? = null,
    onResetOrientationGridLayout: ((PlayerOrientation) -> Unit)? = null,
    layoutManager: PlayerLayoutManager<RecordingWidgetType>? = null,
    otherStationName: String? = null,
    isOtherStationPlaying: Boolean = false,
    onSwitchToStation: (() -> Unit)? = null,
    bottomOverlayPadding: Dp = 0.dp,
    miniModeSwitcherSlot: (@Composable (cutoutLeftPadding: Dp, cutoutRightPadding: Dp, interactionEnabled: Boolean) -> Unit)? = null,
    expandedModeSwitcherSlot: (@Composable (enabled: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val recording = recordingUiState.currentRecording ?: return

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val layoutDirection = LocalLayoutDirection.current
    val appPreferences = LocalAppPreferences.current

    val cutoutLeftPadding = WindowInsets.displayCutout.asPaddingValues().calculateLeftPadding(layoutDirection)
    val cutoutRightPadding = WindowInsets.displayCutout.asPaddingValues().calculateRightPadding(layoutDirection)

    val trackCopiedMessage = stringResource(R.string.player_copied_track_to_clipboard)

    // Recording-only local UI state (completely independent from station player)
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var searchDialogTrack by rememberSaveable { mutableStateOf<String?>(null) }
    var showVolumeDialog by rememberSaveable { mutableStateOf(false) }
    var showSpeedDialog by rememberSaveable { mutableStateOf(false) }
    var showNoteDialog by rememberSaveable { mutableStateOf(false) }
    var showCoverArt by rememberSaveable { mutableStateOf(false) }
    var isEditMode by rememberSaveable { mutableStateOf(false) }

    val fallbackLayouts = remember {
        mutableStateMapOf<PlayerOrientation, PlayerGridLayout<RecordingWidgetType>>()
    }

    LaunchedEffect(progress) {
        if (progress < 0.2f && isEditMode) {
            isEditMode = false
        }
    }
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    LaunchedEffect(isEditMode) { currentOnEditModeChange(isEditMode) }
    DisposableEffect(Unit) { onDispose { currentOnEditModeChange(false) } }

    BackHandler(enabled = showSpeedDialog) { showSpeedDialog = false }

    val isAnyDialogOpen = showVolumeDialog || showSleepTimerDialog || searchDialogTrack != null || showSpeedDialog || showNoteDialog
    val currentOnDialogOpenChange by rememberUpdatedState(onDialogOpenChange)
    LaunchedEffect(isAnyDialogOpen) { currentOnDialogOpenChange(isAnyDialogOpen) }
    DisposableEffect(Unit) { onDispose { currentOnDialogOpenChange(false) } }

    val sleepTimerEndTime = recordingUiState.sleepTimerEndTimeMs
    val sleepTimerTotalDuration = recordingUiState.sleepTimerTotalDurationMs
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleepTimerEndTime) {
        if (sleepTimerEndTime != null) {
            while (true) {
                currentTime = System.currentTimeMillis()
                if (currentTime >= sleepTimerEndTime) {
                    onCancelSleepTimer()
                    break
                }
                delay(1000)
            }
        }
    }
    val remainingTime = sleepTimerEndTime?.let { (it - currentTime).coerceAtLeast(0L) } ?: 0L
    val sleepTimerProgress = if (sleepTimerTotalDuration > 0) {
        (remainingTime.toFloat() / sleepTimerTotalDuration).coerceIn(0f, 1f)
    } else 0f

    val effectiveDuration = when {
        recordingUiState.durationMs > 0L -> recordingUiState.durationMs
        recording.durationMs > 0L -> recording.durationMs
        else -> 1L
    }
    val activeTrack = recordingUiState.activeTrack
    val activeTrackText = activeTrack?.let {
        if (!it.artist.isNullOrBlank()) "${it.title} - ${it.artist}" else it.title
    }
    val elapsedText = DateUtils.formatElapsedTime((recordingUiState.currentPositionMs / 1000L).coerceAtLeast(0L))
    val totalText = if (effectiveDuration > 1L) DateUtils.formatElapsedTime(effectiveDuration / 1000L) else "00:00"

    val isMiniProgressVisible = progress < 0.9f
    val smoothMiniProgressState = rememberSmoothRecordingFraction(
        recordingUri = if (isMiniProgressVisible) recording.uri else null,
        currentPositionMs = recordingUiState.currentPositionMs,
        durationMs = effectiveDuration,
        isPlaying = recordingUiState.isPlaying,
        playbackSpeed = recordingUiState.playbackSpeed,
        getCurrentPositionRealtime = getPositionRealtime
    )
    val miniProgressProvider: () -> Float = remember(smoothMiniProgressState) {
        { smoothMiniProgressState.value }
    }

    val miniSubtitle = buildString {
        val label = activeTrackText ?: recording.stationName
        if (label.isNotBlank()) {
            append(label)
            append(" • ")
        }
        append(elapsedText)
        if (effectiveDuration > 1L) {
            append(" / ")
            append(totalText)
        }
    }

    val hasPrevious = recordingUiState.hasPrevious && recordingUiState.playlist.size > 1
    val hasNext = recordingUiState.hasNext && recordingUiState.playlist.size > 1

    SharedTransitionLayout {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(enabled = progress < 0.1f, onClick = onExpand)
        ) {
            // Collapsed Mini-Player (static 48.dp thumbnail, fades out on expand)
            if (progress < 0.9f) {
                MiniPlayerContent(
                    title = recording.fileName,
                    subtitle = miniSubtitle,
                    copyableTrack = activeTrackText,
                    hasPrevious = hasPrevious,
                    hasNext = hasNext,
                    isPlaying = recordingUiState.isPlaying,
                    isLoading = false,
                    thumbnail = {
                        RecordingArtworkContent(
                            folderArtworkUri = recordingUiState.folderArtworkUri,
                            trackCoverArtUrl = activeTrack?.coverArtUrl,
                            showStationThumbnails = appPreferences.showStationThumbnails,
                            showCoverArt = showCoverArt,
                            onToggleCoverArt = {},
                            overlaySize = 16.dp,
                            overlayPadding = 2.dp,
                            overlayCornerRadius = 6.dp,
                            clickable = false
                        )
                    },
                    progressProvider = miniProgressProvider,
                    cutoutLeftPadding = cutoutLeftPadding,
                    cutoutRightPadding = cutoutRightPadding,
                    interactionEnabled = progress < 0.1f,
                    onTitleClick = onExpand,
                    onCopyTrack = { track ->
                        clipboardManager.setText(AnnotatedString(track))
                        Toast.makeText(context, trackCopiedMessage, Toast.LENGTH_SHORT).show()
                    },
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    modeSwitcherContent = miniModeSwitcherSlot?.let { slot ->
                        { slot(cutoutLeftPadding, cutoutRightPadding, progress < 0.1f) }
                    },
                    modifier = Modifier.alpha(1f - (progress * 5f).coerceIn(0f, 1f))
                )
            }

            // Expanded Customizable Grid Player (full area, no fixed header, every component ungrouped)
            if (progress > 0.1f) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(bottom = if (isEditMode) 0.dp else bottomOverlayPadding)
                        .alpha((progress - 0.2f).coerceIn(0f, 0.8f) * 1.25f)
                ) {
                    val orientation = PlayerGridDefaults.orientationFor(maxWidth, maxHeight)
                    val gridSpec = PlayerGridDefaults.gridSpecFor(maxWidth, maxHeight)
                    val savedLayout = customGridLayouts?.get(orientation) ?: fallbackLayouts[orientation]
                    val activeLayout = remember(gridLayout, savedLayout, gridSpec) {
                        when {
                            gridLayout != null ->
                                PlayerGridEngine.adaptToSpec(gridLayout, gridSpec, PlayerGridDefaults.recordingCatalog)
                            savedLayout != null ->
                                PlayerGridEngine.adaptToSpec(savedLayout, gridSpec, PlayerGridDefaults.recordingCatalog)
                            else ->
                                PlayerGridDefaults.defaultRecordingLayout(gridSpec)
                        }
                    }
                    val handleLayoutChange: (PlayerGridLayout<RecordingWidgetType>) -> Unit = { updated ->
                        when {
                            onOrientationGridLayoutChange != null ->
                                onOrientationGridLayoutChange(orientation, updated, gridSpec)
                            onGridLayoutChange != null -> onGridLayoutChange(updated)
                            else -> fallbackLayouts[orientation] = updated.copy(authoredSpec = gridSpec)
                        }
                    }
                    val handleResetLayout: () -> Unit = {
                        when {
                            onResetOrientationGridLayout != null -> onResetOrientationGridLayout(orientation)
                            onResetGridLayout != null -> onResetGridLayout()
                            else -> fallbackLayouts.remove(orientation)
                        }
                    }

                    val layoutController = rememberPlayerLayoutUiController(
                        layoutManager = layoutManager,
                        orientation = orientation,
                        gridSpec = gridSpec,
                        activeLayout = activeLayout
                    )

                    PlayerGridContainer(
                        layout = activeLayout,
                        spec = gridSpec,
                        catalog = PlayerGridDefaults.recordingCatalog,
                        isEditMode = isEditMode,
                        onEnterEditMode = { isEditMode = true },
                        onExitEditMode = { isEditMode = false },
                        onLayoutChange = handleLayoutChange,
                        onResetLayout = handleResetLayout,
                        pagerUserScrollEnabled = progress > 0.5f,
                        layoutController = layoutController,
                        modifier = Modifier.fillMaxSize()
                    ) { widget ->
                        RecordingGridWidgetContent(
                            widget = widget,
                            recording = recording,
                            recordingUiState = recordingUiState,
                            effectiveDuration = effectiveDuration,
                            showStationThumbnails = appPreferences.showStationThumbnails,
                            showCoverArt = showCoverArt,
                            sleepTimerEndTime = sleepTimerEndTime,
                            remainingTime = remainingTime,
                            sleepTimerProgress = sleepTimerProgress,
                            showSpeedDialog = showSpeedDialog,
                            showVolumeDialog = showVolumeDialog,
                            showSleepTimerDialog = showSleepTimerDialog,
                            searchDialogTrack = searchDialogTrack,
                            getPositionRealtime = getPositionRealtime,
                            onCollapse = onCollapse,
                            onOpenSpeedDialog = { showSpeedDialog = true },
                            onNavigateToRecording = onNavigateToRecording,
                            onToggleCoverArt = { showCoverArt = !showCoverArt },
                            onOpenNoteDialog = { showNoteDialog = true },
                            onSaveNote = onSaveNote,
                            onOpenSearch = { track -> searchDialogTrack = track },
                            onSeek = onSeek,
                            onOpenVolumeDialog = { showVolumeDialog = true },
                            onVolumeChange = onVolumeChange,
                            onOpenSleepTimer = { showSleepTimerDialog = true },
                            onPrevious = onPrevious,
                            onTogglePlayPause = onTogglePlayPause,
                            onNext = onNext,
                            onToggleLoop = onToggleLoop,
                            onSyncOffsetChange = onSyncOffsetChange,
                            onSearchLyrics = onSearchLyrics,
                            onSelectLyricsProvider = onSelectLyricsProvider,
                            onResetLyricsQuery = onResetLyricsQuery,
                            otherStationName = otherStationName,
                            isOtherStationPlaying = isOtherStationPlaying,
                            onSwitchToStation = onSwitchToStation
                        )
                    }
                }
            }

            /*
             * Commented out bottom tabs preserved for future re-integration as widgets or sheet drawer:
             * PlayerBottomTabsBar(...) + HorizontalPager (RecordingTracksTabPage, RecordingFolderTabPage, LyricsTab, RecordingAboutTab)
             */

            // Recording Dialogs (inside Recording's own SharedTransitionLayout)
            TrackDialog(
                searchDialogTrack = searchDialogTrack,
                rawTrackName = activeTrack?.rawTitle,
                trackCoverArtUri = activeTrack?.coverArtUrl,
                isFetchingArtwork = false,
                isStarred = false,
                onToggleStar = null,
                onDismissRequest = { searchDialogTrack = null }
            )

            VolumeDialog(
                showDialog = showVolumeDialog,
                onDismissRequest = { showVolumeDialog = false },
                volume = recordingUiState.volume,
                onVolumeChange = onVolumeChange,
                isCastActive = false,
                isVolumeBoostEnabled = false
            )

            SleepTimerDialog(
                showDialog = showSleepTimerDialog,
                activeTimerEndTime = sleepTimerEndTime,
                timerProgress = sleepTimerProgress,
                onDismissRequest = { showSleepTimerDialog = false },
                onSetTimer = onSetSleepTimer,
                onCancelTimer = onCancelSleepTimer
            )

            RecordingSpeedDialog(
                showDialog = showSpeedDialog,
                currentSpeed = recordingUiState.playbackSpeed,
                onDismissRequest = { showSpeedDialog = false },
                onSelectSpeed = onSpeedChange
            )

            if (showNoteDialog) {
                RecordingNoteEditDialog(
                    recording = recording,
                    onDismiss = { showNoteDialog = false },
                    onSave = { newNote -> onSaveNote(recording, newNote) }
                )
            }
        }
    }
}
