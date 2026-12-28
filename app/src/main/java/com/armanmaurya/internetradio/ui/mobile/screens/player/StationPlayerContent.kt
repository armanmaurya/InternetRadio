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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.AnimatedMiniModeSwitcherBar
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_PLAYER_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniPlayerContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridContainer
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridEngine
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetRegistry
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerLayoutUiController
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.stationEffectiveIsLoadingFlow
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets.stationEffectiveIsPlayingFlow
import com.armanmaurya.internetradio.ui.shared.components.shimmerEffect
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun StationPlayerContent(
    isWidescreen: Boolean,
    data: StationPlayerData,
    progress: () -> Float,
    onExpand: () -> Unit,
    onDialogOpenChange: (Boolean) -> Unit = {},
    onEditModeChange: (Boolean) -> Unit = {},
    gridLayout: PlayerGridLayout<StationWidgetType>? = null,
    onGridLayoutChange: ((PlayerGridLayout<StationWidgetType>) -> Unit)? = null,
    onResetGridLayout: (() -> Unit)? = null,
    customGridLayouts: Map<PlayerOrientation, PlayerGridLayout<StationWidgetType>>? = null,
    onOrientationGridLayoutChange: ((PlayerOrientation, PlayerGridLayout<StationWidgetType>, GridSpec) -> Unit)? = null,
    onResetOrientationGridLayout: ((PlayerOrientation) -> Unit)? = null,
    layoutManager: PlayerLayoutManager<StationWidgetType>? = null,
    isLayoutLocked: Boolean = false,
    onLayoutLockedChange: (Boolean) -> Unit = {},
    bottomOverlayPadding: Dp = 0.dp,
    collapsedHeight: Dp = MINI_PLAYER_HEIGHT,
    modifier: Modifier = Modifier
) {
    val hasStation by remember(data) {
        data.session.map { it.currentStation != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = data.session.value.currentStation != null)
    if (!hasStation) return

    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val cutoutLeftPadding = WindowInsets.displayCutout.asPaddingValues().calculateLeftPadding(layoutDirection)
    val cutoutRightPadding = WindowInsets.displayCutout.asPaddingValues().calculateRightPadding(layoutDirection)
    val castConnectedMessage = stringResource(R.string.player_cast_connected)

    var isEditMode by rememberSaveable { mutableStateOf(false) }
    val fallbackLayouts = remember {
        mutableStateMapOf<PlayerOrientation, PlayerGridLayout<StationWidgetType>>()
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
    LaunchedEffect(isEditMode) {
        (data.isEditMode as? MutableStateFlow<Boolean>)?.value = isEditMode
        currentOnEditModeChange(isEditMode)
    }
    DisposableEffect(Unit) {
        onDispose {
            (data.isEditMode as? MutableStateFlow<Boolean>)?.value = false
            currentOnEditModeChange(false)
        }
    }

    val connectedCastDevice by data.connectedCastDevice.collectAsStateWithLifecycle()
    LaunchedEffect(connectedCastDevice) {
        if (connectedCastDevice != null) {
            Toast.makeText(context, castConnectedMessage, Toast.LENGTH_SHORT).show()
        }
    }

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
                    StationMiniPlayer(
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
                                categories = StationWidgetRegistry.categories,
                                isEditMode = isEditMode,
                                onEnterEditMode = { isEditMode = true },
                                onExitEditMode = { isEditMode = false },
                                onLayoutChange = handleLayoutChange,
                                onResetLayout = handleResetLayout,
                                pagerUserScrollEnabled = isMostlyExpanded,
                                layoutController = layoutController,
                                isLayoutLocked = isLayoutLocked,
                                onLayoutLockedChange = onLayoutLockedChange,
                                widgetPreview = { type -> StationWidgetRegistry.RenderPreview(type) },
                                modifier = Modifier.fillMaxSize()
                            ) { widget ->
                                with(StationWidgetRegistry) {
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
             * PlayerBottomTabsBar(...) + HorizontalPager (HistoryTab, RecordingsTab, LyricsTab, AboutTab)
             */
        }
    }
}

@Composable
private fun StationMiniPlayer(
    data: StationPlayerData,
    interactionEnabled: Boolean,
    cutoutLeftPadding: Dp,
    cutoutRightPadding: Dp,
    onExpand: () -> Unit
) {
    val session by data.session.collectAsStateWithLifecycle()
    val station = session.currentStation ?: return
    val isPlaying by remember(data) { stationEffectiveIsPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
    val isLoading by remember(data) { stationEffectiveIsLoadingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
    val isFetchingArtwork by data.isFetchingArtwork.collectAsStateWithLifecycle()
    val retryCountdown by data.retryCountdown.collectAsStateWithLifecycle()
    val isRecording by data.isRecording.collectAsStateWithLifecycle()
    val otherRecording by data.otherRecording.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appPreferences = LocalAppPreferences.current
    val trackCopiedMessage = stringResource(R.string.player_copied_track_to_clipboard)

    val miniSubtitle = when {
        retryCountdown != null -> stringResource(R.string.player_retrying_in, retryCountdown!!)
        isLoading -> stringResource(R.string.player_buffering)
        else -> session.currentTrack ?: stringResource(R.string.player_no_track_data)
    }
    val hasPlaylistNav = session.currentPlaylist.size > 1

    MiniPlayerContent(
        title = station.name,
        subtitle = miniSubtitle,
        copyableTrack = session.currentTrack,
        hasPrevious = hasPlaylistNav,
        hasNext = hasPlaylistNav,
        isPlaying = isPlaying,
        isLoading = isLoading,
        thumbnail = {
            StationArtworkContent(
                station = station,
                trackCoverArtUri = session.trackCoverArtUri,
                isFetchingArtwork = isFetchingArtwork,
                isCurrentPlayingStation = true,
                showStationThumbnails = appPreferences.showStationThumbnails,
                showCoverArt = false,
                isRecording = isRecording,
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
                visible = data.onSwitchToRecording != null,
                activeMode = ActivePlaybackMode.STATION,
                stationName = station.name,
                recordingName = otherRecording?.name,
                isStationPlaying = isPlaying,
                isRecordingPlaying = otherRecording?.isPlaying == true,
                enabled = interactionEnabled,
                cutoutLeftPadding = cutoutLeftPadding,
                cutoutRightPadding = cutoutRightPadding,
                onSelectMode = { mode ->
                    if (mode == ActivePlaybackMode.RECORDING) {
                        data.onSwitchToRecording?.invoke()
                    }
                }
            )
        }
    )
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
