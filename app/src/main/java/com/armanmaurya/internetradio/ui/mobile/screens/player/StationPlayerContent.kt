@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player

import android.widget.Toast
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.model.CastDevice
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniPlayerContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SleepTimerDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.VolumeDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridContainer
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridEngine
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationGridWidgetContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerLayoutUiController
import com.armanmaurya.internetradio.ui.shared.components.CastDeviceDialog
import com.armanmaurya.internetradio.ui.shared.components.shimmerEffect
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerUiState
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun StationPlayerContent(
    isWidescreen: Boolean,
    uiState: PlayerUiState,
    progress: Float,
    onTogglePlayPause: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetSleepTimer: (Long) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onCollapse: () -> Unit,
    onExpand: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onEditStation: (RadioStation) -> Unit,
    onToggleRecording: () -> Unit,
    onSyncOffsetChange: (Long) -> Unit,
    onSearchLyrics: ((String, String?) -> Unit)? = null,
    onSelectLyricsProvider: ((String?) -> Unit)? = null,
    onResetLyricsQuery: (() -> Unit)? = null,
    discoveredCastDevices: List<CastDevice> = emptyList(),
    onVolumeChange: (Float) -> Unit = {},
    onConnectCastDevice: (CastDevice) -> Unit = {},
    onDisconnectCastDevice: () -> Unit = {},
    onDeleteRecording: (RecordingFile) -> Unit,
    getCurrentPosition: () -> Long,
    onToggleTrackStarred: (TrackHistoryEntity) -> Unit = {},
    onLoadMoreHistory: () -> Unit = {},
    onToggleCurrentTrackStarred: () -> Unit = {},
    onGetLyricsForHistoryTrack: suspend (TrackHistoryEntity) -> com.armanmaurya.internetradio.domain.model.Lyrics? = { null },
    onDialogOpenChange: (Boolean) -> Unit = {},
    onEditModeChange: (Boolean) -> Unit = {},
    gridLayout: PlayerGridLayout<StationWidgetType>? = null,
    onGridLayoutChange: ((PlayerGridLayout<StationWidgetType>) -> Unit)? = null,
    onResetGridLayout: (() -> Unit)? = null,
    customGridLayouts: Map<PlayerOrientation, PlayerGridLayout<StationWidgetType>>? = null,
    onOrientationGridLayoutChange: ((PlayerOrientation, PlayerGridLayout<StationWidgetType>, GridSpec) -> Unit)? = null,
    onResetOrientationGridLayout: ((PlayerOrientation) -> Unit)? = null,
    layoutManager: PlayerLayoutManager<StationWidgetType>? = null,
    otherRecordingName: String? = null,
    isOtherRecordingPlaying: Boolean = false,
    onSwitchToRecording: (() -> Unit)? = null,
    bottomOverlayPadding: Dp = 0.dp,
    miniModeSwitcherSlot: (@Composable (cutoutLeftPadding: Dp, cutoutRightPadding: Dp, interactionEnabled: Boolean) -> Unit)? = null,
    expandedModeSwitcherSlot: (@Composable (enabled: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val station = uiState.currentStation ?: return

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val layoutDirection = LocalLayoutDirection.current
    val appPreferences = LocalAppPreferences.current

    val cutoutLeftPadding = WindowInsets.displayCutout.asPaddingValues().calculateLeftPadding(layoutDirection)
    val cutoutRightPadding = WindowInsets.displayCutout.asPaddingValues().calculateRightPadding(layoutDirection)

    val castConnectedMessage = stringResource(R.string.player_cast_connected)
    val trackCopiedMessage = stringResource(R.string.player_copied_track_to_clipboard)

    // Station-only local UI state (completely independent from recording player)
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var searchDialogTrack by rememberSaveable { mutableStateOf<String?>(null) }
    var showCastDialog by rememberSaveable { mutableStateOf(false) }
    var showVolumeDialog by rememberSaveable { mutableStateOf(false) }
    var showCoverArt by rememberSaveable { mutableStateOf(false) }
    var isEditMode by rememberSaveable { mutableStateOf(false) }

    val fallbackLayouts = remember {
        mutableStateMapOf<PlayerOrientation, PlayerGridLayout<StationWidgetType>>()
    }

    LaunchedEffect(progress) {
        if (progress < 0.2f && isEditMode) {
            isEditMode = false
        }
    }
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    LaunchedEffect(isEditMode) { currentOnEditModeChange(isEditMode) }
    DisposableEffect(Unit) { onDispose { currentOnEditModeChange(false) } }

    val connectedCastDevice = uiState.connectedCastDevice
    LaunchedEffect(connectedCastDevice) {
        if (connectedCastDevice != null) {
            Toast.makeText(context, castConnectedMessage, Toast.LENGTH_SHORT).show()
        }
    }

    val sleepTimerEndTime = uiState.sleepTimerEndTime
    val sleepTimerTotalDuration = uiState.sleepTimerTotalDuration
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

    val sessionActiveDurationMs = uiState.sessionActiveDurationMs
    val sessionResumeTimeMs = uiState.sessionResumeTimeMs
    var timerSeconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sessionActiveDurationMs, sessionResumeTimeMs, uiState.isPlaying, uiState.isLoading) {
        if (uiState.isPlaying && !uiState.isLoading && sessionResumeTimeMs != null) {
            while (true) {
                val currentElapsedMs = sessionActiveDurationMs + (System.currentTimeMillis() - sessionResumeTimeMs)
                timerSeconds = (currentElapsedMs / 1000).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            timerSeconds = (sessionActiveDurationMs / 1000).coerceAtLeast(0L)
        }
    }
    val hours = timerSeconds / 3600
    val minutes = (timerSeconds % 3600) / 60
    val seconds = timerSeconds % 60
    val timerString = if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    val isFavorite = uiState.isFavorite
    val displayCodec = (if (!isFavorite || station.codec.isBlank() || station.codec.equals("UNKNOWN", ignoreCase = true)) uiState.streamCodec else null) ?: station.codec
    val displayBitrate = (if (!isFavorite || station.bitrate <= 0) uiState.streamBitrate else null) ?: station.bitrate
    val hasBitrate = displayBitrate > 0
    val hasCodec = displayCodec.isNotBlank() && displayCodec.uppercase() != "UNKNOWN"
    val hasInfo = hasBitrate || hasCodec
    var userToggledTimer by rememberSaveable(station.stationUuid) { mutableStateOf(false) }
    val showTimer = if (hasInfo) userToggledTimer else true

    val isAnyDialogOpen = showCastDialog || showVolumeDialog || showSleepTimerDialog || searchDialogTrack != null
    val currentOnDialogOpenChange by rememberUpdatedState(onDialogOpenChange)
    LaunchedEffect(isAnyDialogOpen) { currentOnDialogOpenChange(isAnyDialogOpen) }
    DisposableEffect(Unit) { onDispose { currentOnDialogOpenChange(false) } }

    val volumeLevel = if (connectedCastDevice != null) uiState.castVolume else uiState.volume

    val playlist = if (uiState.currentPlaylist.isEmpty()) listOf(station) else uiState.currentPlaylist
    val playlistSize = playlist.size
    val isInfinite = playlistSize > 1
    val pageCount = if (isInfinite) Int.MAX_VALUE else playlistSize
    val startIndex = uiState.currentPlaylistIndex.coerceAtLeast(0)
    val initialPage = if (isInfinite) {
        val middle = Int.MAX_VALUE / 2
        middle - (middle % playlistSize) + startIndex
    } else {
        startIndex
    }
    val artworkPagerState = key(isInfinite) {
        rememberPagerState(
            initialPage = initialPage,
            pageCount = { pageCount }
        )
    }

    LaunchedEffect(uiState.currentPlaylistIndex, playlistSize) {
        val targetIndex = uiState.currentPlaylistIndex
        if (targetIndex >= 0 && playlistSize > 0) {
            val currentIndex = if (isInfinite) {
                ((artworkPagerState.currentPage % playlistSize) + playlistSize) % playlistSize
            } else {
                artworkPagerState.currentPage
            }
            if (targetIndex != currentIndex) {
                if (isInfinite) {
                    var diff = targetIndex - currentIndex
                    val half = playlistSize / 2
                    if (diff > half) diff -= playlistSize
                    else if (diff < -half) diff += playlistSize
                    artworkPagerState.animateScrollToPage(artworkPagerState.currentPage + diff)
                } else {
                    artworkPagerState.animateScrollToPage(targetIndex)
                }
            }
        }
    }

    // Only a swipe by the user picks a station from the artwork pager. Without this, the pager
    // settling on its own (restored after a rotation, or while it lags behind a station picked
    // elsewhere) would play whichever station it happened to land on.
    val isArtworkDragged by artworkPagerState.interactionSource.collectIsDraggedAsState()
    var artworkSwipedByUser by remember { mutableStateOf(false) }
    LaunchedEffect(isArtworkDragged) {
        if (isArtworkDragged) artworkSwipedByUser = true
    }

    LaunchedEffect(artworkPagerState.currentPage, artworkPagerState.isScrollInProgress) {
        if (!artworkPagerState.isScrollInProgress && artworkSwipedByUser) {
            artworkSwipedByUser = false
            if (playlistSize <= 1) return@LaunchedEffect
            val currentIndex = if (isInfinite) {
                ((artworkPagerState.currentPage % playlistSize) + playlistSize) % playlistSize
            } else {
                artworkPagerState.currentPage
            }
            if (currentIndex != uiState.currentPlaylistIndex) {
                onPlayIndex(currentIndex)
            }
        }
    }

    val miniSubtitle = when {
        uiState.retryCountdown != null -> stringResource(R.string.player_retrying_in, uiState.retryCountdown)
        uiState.isLoading -> stringResource(R.string.player_buffering)
        else -> uiState.currentTrack ?: stringResource(R.string.player_no_track_data)
    }
    val hasPrevious = uiState.hasPrevious && uiState.currentPlaylist.size > 1
    val hasNext = uiState.hasNext && uiState.currentPlaylist.size > 1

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
                    title = station.name,
                    subtitle = miniSubtitle,
                    copyableTrack = uiState.currentTrack,
                    hasPrevious = hasPrevious,
                    hasNext = hasNext,
                    isPlaying = uiState.isPlaying,
                    isLoading = uiState.isLoading,
                    thumbnail = {
                        StationArtworkContent(
                            station = station,
                            trackCoverArtUri = uiState.trackCoverArtUri,
                            isFetchingArtwork = uiState.isFetchingArtwork,
                            isCurrentPlayingStation = true,
                            showStationThumbnails = appPreferences.showStationThumbnails,
                            showCoverArt = showCoverArt,
                            isRecording = uiState.isRecording,
                            onToggleCoverArt = {},
                            overlaySize = 16.dp,
                            overlayPadding = 2.dp,
                            overlayCornerRadius = 6.dp,
                            clickable = false
                        )
                    },
                    progressProvider = null,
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
                                PlayerGridEngine.adaptToSpec(gridLayout, gridSpec, PlayerGridDefaults.stationCatalog)
                            savedLayout != null ->
                                PlayerGridEngine.adaptToSpec(savedLayout, gridSpec, PlayerGridDefaults.stationCatalog)
                            else ->
                                PlayerGridDefaults.defaultStationLayout(gridSpec)
                        }
                    }
                    val handleLayoutChange: (PlayerGridLayout<StationWidgetType>) -> Unit = { updated ->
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
                        catalog = PlayerGridDefaults.stationCatalog,
                        isEditMode = isEditMode,
                        onEnterEditMode = { isEditMode = true },
                        onExitEditMode = { isEditMode = false },
                        onLayoutChange = handleLayoutChange,
                        onResetLayout = handleResetLayout,
                        pagerUserScrollEnabled = progress > 0.5f,
                        layoutController = layoutController,
                        modifier = Modifier.fillMaxSize()
                    ) { widget ->
                        StationGridWidgetContent(
                            widget = widget,
                            station = station,
                            uiState = uiState,
                            playlist = playlist,
                            artworkPagerState = artworkPagerState,
                            showStationThumbnails = appPreferences.showStationThumbnails,
                            showCoverArt = showCoverArt,
                            isEditMode = isEditMode,
                            timerString = timerString,
                            showTimer = showTimer,
                            hasInfo = hasInfo,
                            displayCodec = displayCodec,
                            displayBitrate = displayBitrate,
                            hasCodec = hasCodec,
                            hasBitrate = hasBitrate,
                            volumeLevel = volumeLevel,
                            isVolumeBoostEnabled = appPreferences.enableVolumeBoost,
                            sleepTimerEndTime = sleepTimerEndTime,
                            remainingTime = remainingTime,
                            sleepTimerProgress = sleepTimerProgress,
                            showCastDialog = showCastDialog,
                            showVolumeDialog = showVolumeDialog,
                            showSleepTimerDialog = showSleepTimerDialog,
                            searchDialogTrack = searchDialogTrack,
                            getCurrentPosition = getCurrentPosition,
                            onCollapse = onCollapse,
                            onToggleTimerInfo = { userToggledTimer = !userToggledTimer },
                            onOpenCastDialog = { showCastDialog = true },
                            onToggleFavorite = onToggleFavorite,
                            onToggleCoverArt = { showCoverArt = !showCoverArt },
                            onEditStation = { target ->
                                onCollapse()
                                onEditStation(target)
                            },
                            onOpenSearch = { track -> searchDialogTrack = track },
                            onOpenVolumeDialog = { showVolumeDialog = true },
                            onVolumeChange = onVolumeChange,
                            onOpenSleepTimer = { showSleepTimerDialog = true },
                            onPrevious = onPrevious,
                            onTogglePlayPause = onTogglePlayPause,
                            onNext = onNext,
                            onToggleRecording = onToggleRecording,
                            onSyncOffsetChange = onSyncOffsetChange,
                            onSearchLyrics = onSearchLyrics,
                            onSelectLyricsProvider = onSelectLyricsProvider,
                            onResetLyricsQuery = onResetLyricsQuery,
                            onToggleTrackStarred = onToggleTrackStarred,
                            onLoadMoreHistory = onLoadMoreHistory,
                            otherRecordingName = otherRecordingName,
                            isOtherRecordingPlaying = isOtherRecordingPlaying,
                            onSwitchToRecording = onSwitchToRecording
                        )
                    }
                }
            }

            /*
             * Commented out bottom tabs preserved for future re-integration as widgets or sheet drawer:
             * PlayerBottomTabsBar(...) + HorizontalPager (HistoryTab, RecordingsTab, LyricsTab, AboutTab)
             */

            // Station Dialogs (inside Station's own SharedTransitionLayout)
            TrackDialog(
                searchDialogTrack = searchDialogTrack,
                rawTrackName = uiState.rawTrackName,
                trackCoverArtUri = uiState.trackCoverArtUri,
                isFetchingArtwork = uiState.isFetchingArtwork,
                isStarred = uiState.isCurrentTrackStarred,
                onToggleStar = onToggleCurrentTrackStarred,
                onDismissRequest = { searchDialogTrack = null }
            )

            CastDeviceDialog(
                showDialog = showCastDialog,
                devices = discoveredCastDevices,
                connectedDevice = connectedCastDevice,
                onConnect = {
                    onConnectCastDevice(it)
                    showCastDialog = false
                },
                onDisconnect = {
                    onDisconnectCastDevice()
                    showCastDialog = false
                },
                onDismiss = { showCastDialog = false }
            )

            VolumeDialog(
                showDialog = showVolumeDialog,
                onDismissRequest = { showVolumeDialog = false },
                volume = volumeLevel,
                onVolumeChange = onVolumeChange,
                isCastActive = connectedCastDevice != null,
                isVolumeBoostEnabled = appPreferences.enableVolumeBoost
            )

            SleepTimerDialog(
                showDialog = showSleepTimerDialog,
                activeTimerEndTime = sleepTimerEndTime,
                timerProgress = sleepTimerProgress,
                onDismissRequest = { showSleepTimerDialog = false },
                onSetTimer = onSetSleepTimer,
                onCancelTimer = onCancelSleepTimer
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StationExpandedArtworkPager(
    pagerState: PagerState,
    playlist: List<RadioStation>,
    currentStation: RadioStation,
    trackCoverArtUri: String?,
    isFetchingArtwork: Boolean,
    showStationThumbnails: Boolean,
    showCoverArt: Boolean,
    onToggleCoverArt: () -> Unit,
    userScrollEnabled: Boolean
) {
    val playlistSize = playlist.size
    val isInfinite = playlistSize > 1
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = userScrollEnabled
        ) { page ->
            val pageIndex = if (isInfinite && playlistSize > 0) {
                ((page % playlistSize) + playlistSize) % playlistSize
            } else {
                page
            }
            val pageStation = playlist.getOrNull(pageIndex) ?: currentStation
            val isCurrentPlayingStation = pageStation.stationUuid == currentStation.stationUuid

            StationArtworkContent(
                station = pageStation,
                trackCoverArtUri = trackCoverArtUri,
                isFetchingArtwork = isFetchingArtwork,
                isCurrentPlayingStation = isCurrentPlayingStation,
                showStationThumbnails = showStationThumbnails,
                showCoverArt = showCoverArt,
                isRecording = false,
                onToggleCoverArt = onToggleCoverArt,
                overlaySize = 48.dp,
                overlayPadding = 8.dp,
                overlayCornerRadius = 6.dp,
                clickable = true
            )
        }
    }
}

@Composable
internal fun StationArtworkContent(
    station: RadioStation,
    trackCoverArtUri: String?,
    isFetchingArtwork: Boolean,
    isCurrentPlayingStation: Boolean,
    showStationThumbnails: Boolean,
    showCoverArt: Boolean,
    isRecording: Boolean,
    onToggleCoverArt: () -> Unit,
    overlaySize: Dp,
    overlayPadding: Dp,
    overlayCornerRadius: Dp,
    clickable: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasCoverArt = !trackCoverArtUri.isNullOrBlank()
    val isShowingCover = isCurrentPlayingStation && showCoverArt && (hasCoverArt || isFetchingArtwork)
    val coverFraction by animateFloatAsState(
        targetValue = if (isShowingCover) 1f else 0f,
        label = "stationCoverFraction"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (isRecording && isCurrentPlayingStation) {
                    Modifier.border(
                        width = 2.dp,
                        color = Color(0xFFCC0000),
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (clickable) {
                    Modifier.clickable(onClick = onToggleCoverArt)
                } else {
                    Modifier
                }
            )
    ) {
        val targetBadgeSize = overlaySize.coerceAtMost(minOf(maxWidth, maxHeight))
        val animatedThumbWidth = lerp(maxWidth, targetBadgeSize, coverFraction)
        val animatedThumbHeight = lerp(maxHeight, targetBadgeSize, coverFraction)
        val animatedThumbPadding = lerp(0.dp, overlayPadding, coverFraction)
        val animatedCornerRadius = lerp(0.dp, overlayCornerRadius, coverFraction)

        if (showStationThumbnails && isCurrentPlayingStation && (hasCoverArt || isFetchingArtwork)) {
            if (hasCoverArt) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(trackCoverArtUri)
                        .size(Size.ORIGINAL)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(coverFraction)
                )
            } else if (isFetchingArtwork) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(coverFraction)
                        .shimmerEffect()
                )
            }
        }

        if (showStationThumbnails && station.favicon.isNotBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(station.favicon.ifBlank { null })
                    .size(Size.ORIGINAL)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(animatedThumbPadding)
                    .size(width = animatedThumbWidth, height = animatedThumbHeight)
                    .clip(RoundedCornerShape(animatedCornerRadius))
                    .then(
                        if (isShowingCover) {
                            Modifier
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    RoundedCornerShape(animatedCornerRadius)
                                )
                        } else {
                            Modifier
                        }
                    ),
                error = { StationFallbackArtwork(modifier = Modifier.fillMaxSize()) },
                loading = { StationFallbackArtwork(modifier = Modifier.fillMaxSize()) }
            )
        } else {
            StationFallbackArtwork(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(animatedThumbPadding)
                    .size(width = animatedThumbWidth, height = animatedThumbHeight)
                    .clip(RoundedCornerShape(animatedCornerRadius))
                    .then(
                        if (isShowingCover) {
                            Modifier
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    RoundedCornerShape(animatedCornerRadius)
                                )
                        } else {
                            Modifier
                        }
                    )
            )
        }
    }
}

@Composable
private fun StationFallbackArtwork(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_foreground),
            contentDescription = null,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = 1.6f; scaleY = 1.6f }
        )
    }
}
