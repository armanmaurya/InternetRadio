@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player

import android.text.format.DateUtils
import android.widget.Toast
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.AnimatedMiniModeSwitcherBar
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_PLAYER_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniPlayerContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingArtworkContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.rememberSmoothRecordingFraction
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridContainer
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridEngine
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetRegistry
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerLayoutUiController
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.effectiveRecordingDuration
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun RecordingPlayerContent(
    isWidescreen: Boolean,
    data: RecordingPlayerData,
    progress: () -> Float,
    onExpand: () -> Unit,
    onDialogOpenChange: (Boolean) -> Unit = {},
    onEditModeChange: (Boolean) -> Unit = {},
    gridLayout: PlayerGridLayout<RecordingWidgetType>? = null,
    onGridLayoutChange: ((PlayerGridLayout<RecordingWidgetType>) -> Unit)? = null,
    onResetGridLayout: (() -> Unit)? = null,
    customGridLayouts: Map<PlayerOrientation, PlayerGridLayout<RecordingWidgetType>>? = null,
    onOrientationGridLayoutChange: ((PlayerOrientation, PlayerGridLayout<RecordingWidgetType>, GridSpec) -> Unit)? = null,
    onResetOrientationGridLayout: ((PlayerOrientation) -> Unit)? = null,
    layoutManager: PlayerLayoutManager<RecordingWidgetType>? = null,
    isLayoutLocked: Boolean = false,
    onLayoutLockedChange: (Boolean) -> Unit = {},
    bottomOverlayPadding: Dp = 0.dp,
    collapsedHeight: Dp = MINI_PLAYER_HEIGHT,
    modifier: Modifier = Modifier
) {
    val hasRecording by remember(data) {
        data.currentRecording.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = data.currentRecording.value != null)
    if (!hasRecording) return

    val layoutDirection = LocalLayoutDirection.current
    val cutoutLeftPadding = WindowInsets.displayCutout.asPaddingValues().calculateLeftPadding(layoutDirection)
    val cutoutRightPadding = WindowInsets.displayCutout.asPaddingValues().calculateRightPadding(layoutDirection)

    var isEditMode by rememberSaveable { mutableStateOf(false) }
    val fallbackLayouts = remember {
        mutableStateMapOf<PlayerOrientation, PlayerGridLayout<RecordingWidgetType>>()
    }

    val currentProgress by rememberUpdatedState(progress)
    val isCollapsed by remember { derivedStateOf { currentProgress() < 0.1f } }
    val isMostlyCollapsed by remember { derivedStateOf { currentProgress() < 0.2f } }
    val isMostlyExpanded by remember { derivedStateOf { currentProgress() > 0.5f } }
    LaunchedEffect(isMostlyCollapsed) {
        if (isMostlyCollapsed && isEditMode) {
            isEditMode = false
        }
    }
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    LaunchedEffect(isEditMode) { currentOnEditModeChange(isEditMode) }
    DisposableEffect(Unit) { onDispose { currentOnEditModeChange(false) } }

    val isAnyDialogOpen = data.overlayHost.isAnyOpen
    val currentOnDialogOpenChange by rememberUpdatedState(onDialogOpenChange)
    LaunchedEffect(isAnyDialogOpen) { currentOnDialogOpenChange(isAnyDialogOpen) }
    DisposableEffect(Unit) { onDispose { currentOnDialogOpenChange(false) } }

    val expandedStateHolder = rememberSaveableStateHolder()

    SharedTransitionLayout {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(enabled = isCollapsed, onClick = onExpand)
        ) {
            PlayerSheetPages(
                progress = progress,
                collapsedHeight = collapsedHeight,
                collapsed = {
                    RecordingMiniPlayer(
                        data = data,
                        interactionEnabled = isCollapsed,
                        cutoutLeftPadding = cutoutLeftPadding,
                        cutoutRightPadding = cutoutRightPadding,
                        onExpand = onExpand
                    )
                },
                // Customizable grid player (full area, each widget owns its own local state)
                expanded = {
                    expandedStateHolder.SaveableStateProvider("expanded_grid") {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .windowInsetsPadding(WindowInsets.displayCutout)
                                .padding(bottom = if (isEditMode) 0.dp else bottomOverlayPadding)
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
                                categories = RecordingWidgetRegistry.categories,
                                isEditMode = isEditMode,
                                onEnterEditMode = { isEditMode = true },
                                onExitEditMode = { isEditMode = false },
                                onLayoutChange = handleLayoutChange,
                                onResetLayout = handleResetLayout,
                                pagerUserScrollEnabled = isMostlyExpanded,
                                layoutController = layoutController,
                                isLayoutLocked = isLayoutLocked,
                                onLayoutLockedChange = onLayoutLockedChange,
                                widgetPreview = { type -> RecordingWidgetRegistry.RenderPreview(type) },
                                modifier = Modifier.fillMaxSize()
                            ) { widget ->
                                with(RecordingWidgetRegistry) {
                                    Render(widget = widget, data = data)
                                }
                            }
                        }
                    }
                },
                // Widget-hosted shared-element fullscreen dialogs
                overlays = {
                    with(data.overlayHost) {
                        RenderOverlays()
                    }
                }
            )

            /*
             * Commented out bottom tabs preserved for future re-integration as widgets or sheet drawer:
             * PlayerBottomTabsBar(...) + HorizontalPager (RecordingTracksTabPage, RecordingFolderTabPage, LyricsTab, RecordingAboutTab)
             */
        }
    }
}

@Composable
private fun RecordingMiniPlayer(
    data: RecordingPlayerData,
    interactionEnabled: Boolean,
    cutoutLeftPadding: Dp,
    cutoutRightPadding: Dp,
    onExpand: () -> Unit
) {
    val recording = data.currentRecording.collectAsStateWithLifecycle().value ?: return
    val folderArtworkUri by data.folderArtworkUri.collectAsStateWithLifecycle()
    val activeTrack by data.activeTrack.collectAsStateWithLifecycle()
    val playlist by data.playlist.collectAsStateWithLifecycle()
    val currentIndex by data.currentIndex.collectAsStateWithLifecycle()
    val isPlaying by data.isPlaying.collectAsStateWithLifecycle()
    val currentPositionMs by data.currentPositionMs.collectAsStateWithLifecycle()
    val durationMs by data.durationMs.collectAsStateWithLifecycle()
    val playbackSpeed by data.playbackSpeed.collectAsStateWithLifecycle()
    val otherStation by data.otherStation.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appPreferences = LocalAppPreferences.current
    val trackCopiedMessage = stringResource(R.string.player_copied_track_to_clipboard)

    val effectiveDuration = effectiveRecordingDuration(recording, durationMs)
    val activeTrackText = activeTrack?.let {
        if (!it.artist.isNullOrBlank()) "${it.title} - ${it.artist}" else it.title
    }
    val elapsedText = DateUtils.formatElapsedTime((currentPositionMs / 1000L).coerceAtLeast(0L))
    val totalText = if (effectiveDuration > 1L) DateUtils.formatElapsedTime(effectiveDuration / 1000L) else "00:00"

    val smoothMiniProgressState = rememberSmoothRecordingFraction(
        recordingUri = recording.uri,
        currentPositionMs = currentPositionMs,
        durationMs = effectiveDuration,
        isPlaying = isPlaying,
        playbackSpeed = playbackSpeed,
        getCurrentPositionRealtime = data.getPositionRealtime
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

    val hasPrevious = currentIndex > 0 && playlist.size > 1
    val hasNext = currentIndex in 0 until playlist.lastIndex && playlist.size > 1

    MiniPlayerContent(
        title = recording.fileName,
        subtitle = miniSubtitle,
        copyableTrack = activeTrackText,
        hasPrevious = hasPrevious,
        hasNext = hasNext,
        isPlaying = isPlaying,
        isLoading = false,
        thumbnail = {
            RecordingArtworkContent(
                folderArtworkUri = folderArtworkUri,
                trackCoverArtUrl = activeTrack?.coverArtUrl,
                showStationThumbnails = appPreferences.showStationThumbnails,
                showCoverArt = false,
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
        interactionEnabled = interactionEnabled,
        onTitleClick = onExpand,
        onCopyTrack = { track ->
            clipboardManager.setText(AnnotatedString(track))
            Toast.makeText(context, trackCopiedMessage, Toast.LENGTH_SHORT).show()
        },
        onPrevious = data.onPrevious,
        onTogglePlayPause = data.onTogglePlayPause,
        onNext = data.onNext,
        modeSwitcherContent = {
            AnimatedMiniModeSwitcherBar(
                visible = data.onSwitchToStation != null,
                activeMode = ActivePlaybackMode.RECORDING,
                stationName = otherStation?.name,
                recordingName = recording.fileName,
                isStationPlaying = otherStation?.isPlaying == true,
                isRecordingPlaying = isPlaying,
                enabled = interactionEnabled,
                cutoutLeftPadding = cutoutLeftPadding,
                cutoutRightPadding = cutoutRightPadding,
                onSelectMode = { mode ->
                    if (mode == ActivePlaybackMode.STATION) {
                        data.onSwitchToStation?.invoke()
                    }
                }
            )
        }
    )
}
