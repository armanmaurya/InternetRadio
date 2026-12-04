@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingPlayerViewModel
import kotlinx.coroutines.launch

fun Modifier.collapseHeight(progress: Float) = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * (1f - progress)).toInt().coerceAtLeast(0)
        layout(placeable.width, height) {
            if (height > 0) {
                placeable.placeRelative(0, (height - placeable.height) / 2) // center vertically while collapsing
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
fun calculatePlayerSheetProgress(
    currentValue: SheetValue,
    targetValue: SheetValue,
    currentOffset: Float?,
    screenHeightPx: Float,
    peekHeightPx: Float
): Float {
    if (currentOffset == null) {
        return if (targetValue == SheetValue.Expanded) 1f else 0f
    }
    if (currentOffset <= 0f) return 1f
    val totalRange = screenHeightPx - peekHeightPx
    if (totalRange <= 0f) return if (targetValue == SheetValue.Expanded) 1f else 0f
    return (1f - (currentOffset / totalRange)).coerceIn(0f, 1f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberPlayerSheetProgress(
    scaffoldState: BottomSheetScaffoldState,
    bottomInset: Dp,
    extraPeekHeight: Dp = 0.dp
): State<Float> {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val imeInsets = WindowInsets.ime
    val peekHeightPx = with(density) { (72.dp + extraPeekHeight + bottomInset).toPx() }

    return remember(scaffoldState, screenHeightPx, peekHeightPx, imeInsets) {
        derivedStateOf {
            val imeHeightPx = imeInsets.getBottom(density).toFloat()
            val fullHeight = screenHeightPx - imeHeightPx

            val currentOffset = try {
                scaffoldState.bottomSheetState.requireOffset()
            } catch (e: Exception) {
                null
            }

            calculatePlayerSheetProgress(
                currentValue = scaffoldState.bottomSheetState.currentValue,
                targetValue = scaffoldState.bottomSheetState.targetValue,
                currentOffset = currentOffset,
                screenHeightPx = fullHeight,
                peekHeightPx = peekHeightPx
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBottomSheet(
    scaffoldState: BottomSheetScaffoldState,
    progress: Float,
    isWidescreen: Boolean,
    bottomInset: Dp,
    onEditStation: (RadioStation) -> Unit,
    modifier: Modifier = Modifier,
    keepScreenOn: Boolean = false,
    onDialogOpenChange: (Boolean) -> Unit = {},
    onEditModeChange: (Boolean) -> Unit = {},
    onNavigateToRecording: (RecordingFile) -> Unit = {},
    playerViewModel: PlayerViewModel = hiltViewModel(),
    recordingPlayerViewModel: RecordingPlayerViewModel = hiltViewModel()
) {
    val scope = rememberCoroutineScope()
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val recordingUiState by recordingPlayerViewModel.uiState.collectAsStateWithLifecycle()
    val activeMode by recordingPlayerViewModel.activeMode.collectAsStateWithLifecycle()
    val discoveredCastDevices by playerViewModel.discoveredCastDevices.collectAsStateWithLifecycle()
    val stationCustomGridLayouts by playerViewModel.customGridLayouts.collectAsStateWithLifecycle()
    val recordingCustomGridLayouts by recordingPlayerViewModel.customGridLayouts.collectAsStateWithLifecycle()

    val hasStation = uiState.currentStation != null
    val hasRecording = recordingUiState.currentRecording != null
    val effectiveMode = when {
        activeMode == ActivePlaybackMode.RECORDING && hasRecording -> ActivePlaybackMode.RECORDING
        hasStation -> ActivePlaybackMode.STATION
        hasRecording -> ActivePlaybackMode.RECORDING
        else -> ActivePlaybackMode.STATION
    }

    // BackHandler to collapse sheet when expanded
    BackHandler(enabled = scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded) {
        scope.launch {
            scaffoldState.bottomSheetState.partialExpand()
        }
    }

    // Keep screen awake when player is expanded if setting is enabled
    val isPlayerExpanded = scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded
    val shouldKeepScreenOn = keepScreenOn && isPlayerExpanded
    val context = LocalContext.current
    DisposableEffect(shouldKeepScreenOn) {
        val window = (context as? Activity)?.window
        if (shouldKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var isStationDialogOpen by remember { mutableStateOf(false) }
    var isRecordingDialogOpen by remember { mutableStateOf(false) }
    val activeDialogOpen = if (effectiveMode == ActivePlaybackMode.RECORDING) {
        isRecordingDialogOpen
    } else {
        isStationDialogOpen
    }
    val currentOnDialogOpenChange by rememberUpdatedState(onDialogOpenChange)
    LaunchedEffect(activeDialogOpen) {
        currentOnDialogOpenChange(activeDialogOpen)
    }
    DisposableEffect(Unit) { onDispose { currentOnDialogOpenChange(false) } }

    var isStationEditMode by remember { mutableStateOf(false) }
    var isRecordingEditMode by remember { mutableStateOf(false) }
    val activeEditMode = if (effectiveMode == ActivePlaybackMode.RECORDING) {
        isRecordingEditMode
    } else {
        isStationEditMode
    }
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    LaunchedEffect(activeEditMode) {
        currentOnEditModeChange(activeEditMode)
    }
    DisposableEffect(Unit) { onDispose { currentOnEditModeChange(false) } }

    val modeStateHolder = rememberSaveableStateHolder()

    PlayerSheetDismissContainer(
        scaffoldState = scaffoldState,
        progress = progress,
        hasStation = hasStation,
        hasRecording = hasRecording,
        effectiveMode = effectiveMode,
        bottomInset = bottomInset,
        extraMiniHeight = 0.dp,
        onStopStation = playerViewModel::stop,
        onStopRecording = recordingPlayerViewModel::stop,
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = effectiveMode,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "PlayerModeToggleTransition",
            modifier = Modifier.fillMaxSize()
        ) { mode ->
            modeStateHolder.SaveableStateProvider(mode) {
                when (mode) {
                    ActivePlaybackMode.STATION -> {
                        if (hasStation) {
                            StationPlayerContent(
                                isWidescreen = isWidescreen,
                                uiState = uiState,
                                progress = progress,
                                onTogglePlayPause = playerViewModel::togglePlayPause,
                                onToggleFavorite = playerViewModel::toggleFavorite,
                                onSetSleepTimer = playerViewModel::setSleepTimer,
                                onCancelSleepTimer = playerViewModel::cancelSleepTimer,
                                onCollapse = {
                                    scope.launch { scaffoldState.bottomSheetState.partialExpand() }
                                },
                                onExpand = {
                                    scope.launch { scaffoldState.bottomSheetState.expand() }
                                },
                                onNext = playerViewModel::next,
                                onPrevious = playerViewModel::previous,
                                onPlayIndex = playerViewModel::playIndex,
                                onEditStation = { station ->
                                    scope.launch { scaffoldState.bottomSheetState.partialExpand() }
                                    onEditStation(station)
                                },
                                onToggleRecording = playerViewModel::toggleRecording,
                                onSyncOffsetChange = playerViewModel::setLyricsSyncOffset,
                                onSearchLyrics = playerViewModel::searchLyrics,
                                onSelectLyricsProvider = playerViewModel::selectLyricsProvider,
                                onResetLyricsQuery = playerViewModel::resetLyricsQuery,
                                discoveredCastDevices = discoveredCastDevices,
                                onVolumeChange = playerViewModel::setVolume,
                                onConnectCastDevice = playerViewModel::connectToCastDevice,
                                onDisconnectCastDevice = playerViewModel::disconnectCastDevice,
                                onDeleteRecording = playerViewModel::deleteRecording,
                                getCurrentPosition = { playerViewModel.currentPosition },
                                onToggleTrackStarred = playerViewModel::toggleTrackStarred,
                                onLoadMoreHistory = playerViewModel::loadMoreHistory,
                                onToggleCurrentTrackStarred = {
                                    val trackTitle = uiState.cleanTrackName ?: uiState.currentTrack
                                    if (!trackTitle.isNullOrBlank()) {
                                        playerViewModel.toggleTrackStarred(trackTitle, !uiState.isCurrentTrackStarred)
                                    }
                                },
                                onGetLyricsForHistoryTrack = playerViewModel::getLyricsForHistoryTrack,
                                onDialogOpenChange = { isStationDialogOpen = it },
                                onEditModeChange = { isStationEditMode = it },
                                customGridLayouts = stationCustomGridLayouts,
                                onOrientationGridLayoutChange = playerViewModel::updateGridLayout,
                                onResetOrientationGridLayout = playerViewModel::resetGridLayout,
                                layoutManager = playerViewModel.gridLayoutManager,
                                otherRecordingName = recordingUiState.currentRecording?.fileName,
                                isOtherRecordingPlaying = recordingUiState.isPlaying,
                                onSwitchToRecording = {
                                    recordingPlayerViewModel.setActiveMode(ActivePlaybackMode.RECORDING)
                                }
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                    ActivePlaybackMode.RECORDING -> {
                        if (hasRecording) {
                            RecordingPlayerContent(
                                isWidescreen = isWidescreen,
                                recordingUiState = recordingUiState,
                                progress = progress,
                                onCollapse = {
                                    scope.launch { scaffoldState.bottomSheetState.partialExpand() }
                                },
                                onExpand = {
                                    scope.launch { scaffoldState.bottomSheetState.expand() }
                                },
                                onTogglePlayPause = recordingPlayerViewModel::togglePlayPause,
                                onSeek = recordingPlayerViewModel::seekTo,
                                onPrevious = recordingPlayerViewModel::previous,
                                onNext = recordingPlayerViewModel::next,
                                onPlayRecordingItem = recordingPlayerViewModel::playRecording,
                                onSpeedChange = recordingPlayerViewModel::setPlaybackSpeed,
                                onToggleLoop = recordingPlayerViewModel::toggleLoop,
                                onSetSleepTimer = recordingPlayerViewModel::setSleepTimer,
                                onCancelSleepTimer = recordingPlayerViewModel::cancelSleepTimer,
                                onVolumeChange = recordingPlayerViewModel::setVolume,
                                onSyncOffsetChange = recordingPlayerViewModel::setLyricsSyncOffset,
                                onSearchLyrics = recordingPlayerViewModel::searchLyrics,
                                onSelectLyricsProvider = recordingPlayerViewModel::selectLyricsProvider,
                                onResetLyricsQuery = recordingPlayerViewModel::resetLyricsQuery,
                                getPositionRealtime = recordingPlayerViewModel::getCurrentPositionRealtime,
                                onSaveNote = recordingPlayerViewModel::updateNote,
                                onDeleteRecordingItem = recordingPlayerViewModel::deleteRecording,
                                onNavigateToRecording = onNavigateToRecording,
                                onDialogOpenChange = { isRecordingDialogOpen = it },
                                onEditModeChange = { isRecordingEditMode = it },
                                customGridLayouts = recordingCustomGridLayouts,
                                onOrientationGridLayoutChange = recordingPlayerViewModel::updateGridLayout,
                                onResetOrientationGridLayout = recordingPlayerViewModel::resetGridLayout,
                                layoutManager = recordingPlayerViewModel.gridLayoutManager,
                                otherStationName = uiState.currentStation?.name,
                                isOtherStationPlaying = uiState.isPlaying,
                                onSwitchToStation = {
                                    recordingPlayerViewModel.setActiveMode(ActivePlaybackMode.STATION)
                                }
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

/**
 * Coordinates player bottom-sheet show/hide transitions and horizontal swipe-to-dismiss so that
 * dismissing the sheet stops both active playback sources and resets swipe state before reuse.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSheetDismissContainer(
    scaffoldState: BottomSheetScaffoldState,
    progress: Float,
    hasStation: Boolean,
    hasRecording: Boolean,
    effectiveMode: ActivePlaybackMode,
    bottomInset: Dp,
    extraMiniHeight: Dp,
    onStopStation: () -> Unit,
    onStopRecording: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val hasMedia = hasStation || hasRecording

    val currentOnSwipeDismiss by rememberUpdatedState {
        if (hasStation) onStopStation()
        if (hasRecording) onStopRecording()
        if (scaffoldState.bottomSheetState.currentValue != SheetValue.Hidden &&
            scaffoldState.bottomSheetState.targetValue != SheetValue.Hidden
        ) {
            scope.launch { scaffoldState.bottomSheetState.hide() }
        }
    }
    val stableOnSwipeDismiss: (SwipeToDismissBoxValue) -> Unit = remember {
        { currentOnSwipeDismiss() }
    }

    // Stop all active sources whenever the sheet transitions into Hidden.
    var wasSheetVisible by remember {
        mutableStateOf(scaffoldState.bottomSheetState.currentValue != SheetValue.Hidden)
    }
    LaunchedEffect(scaffoldState.bottomSheetState.currentValue) {
        val current = scaffoldState.bottomSheetState.currentValue
        if (current == SheetValue.Hidden && wasSheetVisible) {
            if (hasStation) onStopStation()
            if (hasRecording) onStopRecording()
        }
        wasSheetVisible = current != SheetValue.Hidden
    }

    // Show the sheet when playback starts (including cancelling an in-flight hide) and hide when stopped.
    LaunchedEffect(hasMedia) {
        val sheetState = scaffoldState.bottomSheetState
        if (hasMedia && (sheetState.currentValue == SheetValue.Hidden || sheetState.targetValue == SheetValue.Hidden)) {
            if (sheetState.targetValue != SheetValue.Expanded) {
                sheetState.partialExpand()
            }
        } else if (!hasMedia && sheetState.currentValue != SheetValue.Hidden && sheetState.targetValue != SheetValue.Hidden) {
            sheetState.hide()
        }
    }

    // Hide software keyboard when sheet settles in Expanded state.
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(
        scaffoldState.bottomSheetState.currentValue,
        scaffoldState.bottomSheetState.isAnimationRunning
    ) {
        when (scaffoldState.bottomSheetState.currentValue) {
            SheetValue.Expanded -> {
                focusManager.clearFocus()
                keyboardController?.hide()
                if (scaffoldState.bottomSheetState.isAnimationRunning &&
                    scaffoldState.bottomSheetState.targetValue == SheetValue.Expanded
                ) {
                    scaffoldState.bottomSheetState.expand()
                }
            }
            SheetValue.PartiallyExpanded -> {
                if (scaffoldState.bottomSheetState.isAnimationRunning &&
                    scaffoldState.bottomSheetState.targetValue == SheetValue.PartiallyExpanded
                ) {
                    scaffoldState.bottomSheetState.partialExpand()
                }
            }
            SheetValue.Hidden -> Unit
        }
    }

    val enableSwipeToDismiss by remember(
        progress,
        scaffoldState.bottomSheetState.currentValue,
        scaffoldState.bottomSheetState.targetValue
    ) {
        derivedStateOf {
            progress < 0.01f &&
                scaffoldState.bottomSheetState.currentValue == SheetValue.PartiallyExpanded &&
                scaffoldState.bottomSheetState.targetValue == SheetValue.PartiallyExpanded
        }
    }
    val dismissState = rememberSwipeToDismissBoxState()

    LaunchedEffect(hasMedia, effectiveMode, scaffoldState.bottomSheetState.currentValue) {
        if ((hasMedia || scaffoldState.bottomSheetState.currentValue == SheetValue.Hidden) &&
            dismissState.settledValue != SwipeToDismissBoxValue.Settled
        ) {
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .heightIn(min = 72.dp + extraMiniHeight + bottomInset)
    ) {
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = enableSwipeToDismiss,
            enableDismissFromEndToStart = enableSwipeToDismiss,
            gesturesEnabled = enableSwipeToDismiss,
            onDismiss = stableOnSwipeDismiss,
            backgroundContent = {
                if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp + extraMiniHeight)
                            .padding(start = 16.dp, end = 16.dp)
                            .alpha(1f - (progress * 5f).coerceIn(0f, 1f)),
                        contentAlignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                            Alignment.CenterStart
                        } else if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                            Alignment.CenterEnd
                        } else {
                            Alignment.Center
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.player_cd_stop),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        ) {
            content()
        }
    }
}
