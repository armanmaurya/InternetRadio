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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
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
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_MODE_BAR_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_PLAYER_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerOverlayHost
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingPlayerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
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
    extraPeekHeight: Dp = 0.dp,
    heightAboveScreen: Dp = 0.dp,
    screenHeightPx: () -> Int = { 0 }
): State<Float> {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val configuredHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val currentScreenHeightPx by rememberUpdatedState(screenHeightPx)
    val imeInsets = WindowInsets.ime
    val peekHeightPx = with(density) { (MINI_PLAYER_HEIGHT + extraPeekHeight + bottomInset).toPx() }
    val heightAboveScreenPx = with(density) { heightAboveScreen.toPx() }

    return remember(scaffoldState, configuredHeightPx, peekHeightPx, heightAboveScreenPx, imeInsets) {
        derivedStateOf {
            // The measured height is exact and already leaves out the keyboard; estimate it until then.
            val visibleHeight = currentScreenHeightPx().takeIf { it > 0 }?.toFloat()
                ?: (configuredHeightPx - imeInsets.getBottom(density))
            val fullHeight = visibleHeight + heightAboveScreenPx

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
    progress: () -> Float,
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
    val hasStation by playerViewModel.hasActiveStation.collectAsStateWithLifecycle()
    val hasRecording by recordingPlayerViewModel.hasActiveRecording.collectAsStateWithLifecycle()
    val activeMode by recordingPlayerViewModel.activeMode.collectAsStateWithLifecycle()
    val stationCustomGridLayouts by playerViewModel.customGridLayouts.collectAsStateWithLifecycle()
    val recordingCustomGridLayouts by recordingPlayerViewModel.customGridLayouts.collectAsStateWithLifecycle()

    val isLayoutLocked = LocalAppPreferences.current.isPlayerLayoutLocked

    val currentOnEditStation by rememberUpdatedState(onEditStation)
    val currentOnNavigateToRecording by rememberUpdatedState(onNavigateToRecording)
    val stationOverlayHost = rememberPlayerOverlayHost()
    val recordingOverlayHost = rememberPlayerOverlayHost()
    val isStationEditModeFlow = remember { MutableStateFlow(false) }

    val onCollapse: () -> Unit = remember(scope, scaffoldState) {
        { scope.launch { scaffoldState.bottomSheetState.partialExpand() } }
    }
    val onExpand: () -> Unit = remember(scope, scaffoldState) {
        { scope.launch { scaffoldState.bottomSheetState.expand() } }
    }

    val stationData = remember(playerViewModel, recordingPlayerViewModel, stationOverlayHost) {
        playerViewModel.createStationData(
            overlayHost = stationOverlayHost,
            isEditMode = isStationEditModeFlow,
            otherRecording = recordingPlayerViewModel.otherRecordingStatus,
            onCollapse = onCollapse,
            onEditStation = { station -> currentOnEditStation(station) },
            onSwitchToRecording = {
                recordingPlayerViewModel.setActiveMode(ActivePlaybackMode.RECORDING)
            }
        )
    }
    val recordingData = remember(playerViewModel, recordingPlayerViewModel, recordingOverlayHost) {
        recordingPlayerViewModel.createRecordingData(
            overlayHost = recordingOverlayHost,
            otherStation = playerViewModel.otherStationStatus,
            onCollapse = onCollapse,
            onNavigateToRecording = { rec -> currentOnNavigateToRecording(rec) },
            onSwitchToStation = {
                recordingPlayerViewModel.setActiveMode(ActivePlaybackMode.STATION)
            }
        )
    }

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

    val extraMiniHeight = if (hasStation && hasRecording) MINI_MODE_BAR_HEIGHT else 0.dp

    PlayerSheetDismissContainer(
        scaffoldState = scaffoldState,
        progress = progress,
        hasStation = hasStation,
        hasRecording = hasRecording,
        effectiveMode = effectiveMode,
        bottomInset = bottomInset,
        extraMiniHeight = extraMiniHeight,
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
                                data = stationData,
                                progress = progress,
                                collapsedHeight = MINI_PLAYER_HEIGHT + extraMiniHeight + bottomInset,
                                onExpand = onExpand,
                                onDialogOpenChange = { isStationDialogOpen = it },
                                onEditModeChange = {
                                    isStationEditModeFlow.value = it
                                    isStationEditMode = it
                                },
                                customGridLayouts = stationCustomGridLayouts,
                                onOrientationGridLayoutChange = playerViewModel::updateGridLayout,
                                onResetOrientationGridLayout = playerViewModel::resetGridLayout,
                                layoutManager = playerViewModel.gridLayoutManager,
                                isLayoutLocked = isLayoutLocked,
                                onLayoutLockedChange = playerViewModel::setPlayerLayoutLocked
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                    ActivePlaybackMode.RECORDING -> {
                        if (hasRecording) {
                            RecordingPlayerContent(
                                isWidescreen = isWidescreen,
                                data = recordingData,
                                progress = progress,
                                collapsedHeight = MINI_PLAYER_HEIGHT + extraMiniHeight + bottomInset,
                                onExpand = onExpand,
                                onDialogOpenChange = { isRecordingDialogOpen = it },
                                onEditModeChange = { isRecordingEditMode = it },
                                customGridLayouts = recordingCustomGridLayouts,
                                onOrientationGridLayoutChange = recordingPlayerViewModel::updateGridLayout,
                                onResetOrientationGridLayout = recordingPlayerViewModel::resetGridLayout,
                                layoutManager = recordingPlayerViewModel.gridLayoutManager,
                                isLayoutLocked = isLayoutLocked,
                                onLayoutLockedChange = playerViewModel::setPlayerLayoutLocked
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
    progress: () -> Float,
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
            progress() < 0.01f &&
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
            .heightIn(min = MINI_PLAYER_HEIGHT + extraMiniHeight + bottomInset)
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
                            .height(MINI_PLAYER_HEIGHT + extraMiniHeight)
                            .padding(start = 16.dp, end = 16.dp)
                            .graphicsLayer { alpha = 1f - (progress() * 5f).coerceIn(0f, 1f) },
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
