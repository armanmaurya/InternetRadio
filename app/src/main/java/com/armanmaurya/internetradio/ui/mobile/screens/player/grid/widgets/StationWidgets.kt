@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.StationExpandedArtworkPager
import com.armanmaurya.internetradio.ui.mobile.screens.player.awaitAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.HeaderPairButton
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.TrackDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BindWidgetOverlay
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.titleTextStyle
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridCardFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.SavedTracksGridWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberNoOpNestedScrollConnection
import com.armanmaurya.internetradio.ui.mobile.screens.player.playerMarquee
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.about.AboutTab
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.history.HistorySessionGrouping
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.history.HistoryTab
import com.armanmaurya.internetradio.ui.shared.components.CAST_CONTAINER_KEY
import com.armanmaurya.internetradio.ui.shared.components.CAST_ICON_KEY
import com.armanmaurya.internetradio.ui.shared.components.CastDeviceDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.recordings.RecordingsTab
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

private const val HISTORY_PAGE_SIZE = 100

internal fun stationEffectiveIsPlayingFlow(data: StationPlayerData): Flow<Boolean> =
    combine(
        data.session.map { it.isPlaying }.distinctUntilChanged(),
        data.connectedCastDevice,
        data.castPlaybackState
    ) { sessionPlaying, castDevice, castState ->
        if (castDevice != null) castState.isPlaying else sessionPlaying
    }.distinctUntilChanged()

internal fun stationEffectiveIsLoadingFlow(data: StationPlayerData): Flow<Boolean> =
    combine(
        data.isLoading,
        data.connectedCastDevice,
        data.castPlaybackState
    ) { buffering, castDevice, castState ->
        if (castDevice != null) castState.isBuffering else buffering
    }.distinctUntilChanged()

object StationTimerInfoWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.TIMER_INFO,
    titleRes = R.string.player_widget_timer_info,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = 4, maxRowSpan = 2,
    defaultColSpan = 2, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val session by data.session.collectAsStateWithLifecycle()
        val isFavorite by data.isFavorite.collectAsStateWithLifecycle()
        val isPlaying by remember(data) { stationEffectiveIsPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isLoading by remember(data) { stationEffectiveIsLoadingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)

        val station = session.currentStation ?: return
        var timerSeconds by remember { mutableLongStateOf(0L) }
        val activeDuration = session.sessionActiveDurationMs
        val resumeTime = session.sessionResumeTimeMs

        val awake = LocalPlayerAwake.current
        LaunchedEffect(activeDuration, resumeTime, isPlaying, isLoading) {
            if (isPlaying && !isLoading && resumeTime != null) {
                while (true) {
                    awake.awaitAwake()
                    val elapsed = activeDuration + (System.currentTimeMillis() - resumeTime)
                    timerSeconds = (elapsed / 1000L).coerceAtLeast(0L)
                    delay(1000L)
                }
            } else {
                timerSeconds = (activeDuration / 1000L).coerceAtLeast(0L)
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

        val displayCodec = (if (!isFavorite || station.codec.isBlank() || station.codec.equals("UNKNOWN", ignoreCase = true)) session.streamCodec else null)
            ?: station.codec
        val displayBitrate = (if (!isFavorite || station.bitrate <= 0) session.streamBitrate else null)
            ?: station.bitrate
        val hasBitrate = displayBitrate > 0
        val hasCodec = displayCodec.isNotBlank() && !displayCodec.equals("UNKNOWN", ignoreCase = true)
        val hasInfo = hasBitrate || hasCodec

        var userToggledTimer by rememberSaveable(station.stationUuid) { mutableStateOf(false) }
        val showTimer = if (hasInfo) userToggledTimer else true

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp)
                )
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = hasInfo) { userToggledTimer = !userToggledTimer }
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

    @Composable
    override fun Preview() {
        PreviewTextTile(
            text = "128 kbps",
            trailingArrow = true
        )
    }
}

object StationCastWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.CAST,
    titleRes = R.string.player_widget_cast,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val context = LocalContext.current
        val castConnectedMessage = stringResource(R.string.player_cast_connected)
        val connectedDevice by data.connectedCastDevice.collectAsStateWithLifecycle()
        val discoveredDevices by data.discoveredCastDevices.collectAsStateWithLifecycle()
        val isCasting = connectedDevice != null

        var showCastDialog by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(connectedDevice) {
            if (connectedDevice != null) {
                Toast.makeText(context, castConnectedMessage, Toast.LENGTH_SHORT).show()
            }
        }

        data.overlayHost.BindWidgetOverlay(
            key = "station_cast_dialog",
            isOpen = showCastDialog
        ) {
            CastDeviceDialog(
                showDialog = showCastDialog,
                devices = discoveredDevices,
                connectedDevice = connectedDevice,
                onConnect = { device ->
                    data.onConnectCastDevice(device)
                    showCastDialog = false
                },
                onDisconnect = {
                    data.onDisconnectCastDevice()
                    showCastDialog = false
                },
                onDismiss = { showCastDialog = false }
            )
        }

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
                    onClick = { showCastDialog = true },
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

    @Composable
    override fun Preview() {
        PreviewIconTile(
            icon = Icons.Default.Cast,
            shape = RoundedCornerShape(12.dp)
        )
    }
}

object StationFavoriteWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.FAVORITE,
    titleRes = R.string.player_widget_favorite,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val isFavorite by data.isFavorite.collectAsStateWithLifecycle()
        HeaderPairButton(
            checked = isFavorite,
            shape = RoundedCornerShape(12.dp),
            enabled = true,
            onClick = data.onToggleFavorite,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                contentDescription = stringResource(R.string.player_cd_toggle_favorite),
                modifier = Modifier.size(24.dp)
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(
            icon = Icons.Default.BookmarkBorder,
            shape = RoundedCornerShape(12.dp)
        )
    }
}

object StationArtworkWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.ARTWORK,
    titleRes = R.string.player_widget_artwork,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2, maxColSpan = Int.MAX_VALUE, maxRowSpan = 10,
    defaultColSpan = 4, defaultRowSpan = 5,
    settings = listOf(CommonWidgetSettings.artworkCorner, CommonWidgetSettings.artworkShowsTrackCover)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val session by data.session.collectAsStateWithLifecycle()
        val isFetchingArtwork by data.isFetchingArtwork.collectAsStateWithLifecycle()
        val isEditMode by data.isEditMode.collectAsStateWithLifecycle()
        val showStationThumbnails = LocalAppPreferences.current.showStationThumbnails

        val station = session.currentStation ?: return
        val playlist = if (session.currentPlaylist.isEmpty()) listOf(station) else session.currentPlaylist
        val playlistSize = playlist.size
        val isInfinite = playlistSize > 1
        val pageCount = if (isInfinite) Int.MAX_VALUE else playlistSize
        val startIndex = session.currentPlaylistIndex.coerceAtLeast(0)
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

        val awake = LocalPlayerAwake.current
        LaunchedEffect(session.currentPlaylistIndex, playlistSize) {
            val targetIndex = session.currentPlaylistIndex
            if (targetIndex >= 0 && playlistSize > 0) {
                val currentIndex = if (isInfinite) {
                    ((artworkPagerState.currentPage % playlistSize) + playlistSize) % playlistSize
                } else {
                    artworkPagerState.currentPage
                }
                if (targetIndex != currentIndex) {
                    val targetPage = if (isInfinite) {
                        var diff = targetIndex - currentIndex
                        val half = playlistSize / 2
                        if (diff > half) diff -= playlistSize
                        else if (diff < -half) diff += playlistSize
                        artworkPagerState.currentPage + diff
                    } else {
                        targetIndex
                    }
                    // Nobody sees it move while collapsed, so be on the right page before the sheet opens.
                    if (awake.value) {
                        artworkPagerState.animateScrollToPage(targetPage)
                    } else {
                        artworkPagerState.scrollToPage(targetPage)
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
                if (currentIndex != session.currentPlaylistIndex) {
                    data.onPlayIndex(currentIndex)
                }
            }
        }

        val trackCoverByDefault = widget.setting(CommonWidgetSettings.artworkShowsTrackCover)
        var showCoverArt by rememberSaveable(trackCoverByDefault) { mutableStateOf(trackCoverByDefault) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(widget.setting(CommonWidgetSettings.artworkCorner).shape)
        ) {
            StationExpandedArtworkPager(
                pagerState = artworkPagerState,
                playlist = playlist,
                currentStation = station,
                trackCoverArtUri = session.trackCoverArtUri,
                isFetchingArtwork = isFetchingArtwork,
                showStationThumbnails = showStationThumbnails,
                showCoverArt = showCoverArt,
                onToggleCoverArt = { showCoverArt = !showCoverArt },
                userScrollEnabled = !isEditMode
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewArtworkCard()
    }
}

object StationTitleWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.TITLE,
    titleRes = R.string.player_widget_title,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 2,
    defaultColSpan = 5, defaultRowSpan = 1,
    settings = listOf(CommonWidgetSettings.titleTextSize, CommonWidgetSettings.textAlign, CommonWidgetSettings.marquee)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val stationName by remember(data) {
            data.session.map { it.currentStation?.name.orEmpty() }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = "")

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
            val marquee = widget.setting(CommonWidgetSettings.marquee)
            Text(
                text = stationName,
                style = titleTextStyle(widget.setting(CommonWidgetSettings.titleTextSize), widget.rowSpan),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = widget.setting(CommonWidgetSettings.textAlign).textAlign,
                maxLines = 1,
                overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (marquee) Modifier.playerMarquee() else Modifier)
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewTitleBar(label = stringResource(R.string.player_widget_title))
    }
}

object StationEditWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.EDIT_STATION,
    titleRes = R.string.player_widget_edit_station,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val station by remember(data) {
            data.session.map { it.currentStation }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val isFavorite by data.isFavorite.collectAsStateWithLifecycle()
        val enabled = isFavorite && station != null

        FilledTonalIconButton(
            onClick = {
                station?.let { target ->
                    data.onCollapse()
                    data.onEditStation(target)
                }
            },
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

    @Composable
    override fun Preview() {
        PreviewIconTile(
            icon = Icons.Default.Edit,
            iconSize = 22.dp
        )
    }
}

private fun formatElapsedRecordingTimer(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val secs = safeSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}

@Composable
private fun RecordingTimerText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = style.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        modifier = modifier
    )
}

object StationRecordWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.RECORD,
    titleRes = R.string.player_widget_record,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 4, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val isRecording by data.isRecording.collectAsStateWithLifecycle()
        val recordingDuration by data.recordingDuration.collectAsStateWithLifecycle()
        val timerText = formatElapsedRecordingTimer(recordingDuration)
        val hasHours = recordingDuration >= 3600L
        val recordCd = stringResource(
            if (isRecording) R.string.action_stop_recording else R.string.player_cd_record
        )
        val recordLabel = stringResource(R.string.player_widget_record)
        val compactTimerStyle = if (hasHours) {
            MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
        } else {
            MaterialTheme.typography.labelMedium
        }

        FilledTonalIconToggleButton(
            checked = isRecording,
            onCheckedChange = { data.onToggleRecording() },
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
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = recordCd }
        ) {
            when {
                // 1x1: swap icon for centered timer while recording
                widget.colSpan == 1 && widget.rowSpan == 1 -> {
                    AnimatedContent(
                        targetState = isRecording,
                        label = "RecordButton1x1Transition"
                    ) { recording ->
                        if (recording) {
                            RecordingTimerText(
                                text = timerText,
                                style = compactTimerStyle,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                // Wide single-row (2x1, 3x1, 4x1)
                widget.colSpan >= 2 && widget.rowSpan == 1 -> {
                    val isExtraWide = widget.colSpan >= 3
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isExtraWide) 8.dp else 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(if (isExtraWide) 22.dp else if (isRecording) 18.dp else 24.dp)
                        )
                        AnimatedVisibility(visible = isRecording || isExtraWide) {
                            val labelStyle = if (isExtraWide) {
                                MaterialTheme.typography.labelLarge
                            } else {
                                MaterialTheme.typography.labelMedium
                            }
                            RecordingTimerText(
                                text = if (isRecording) timerText else recordLabel,
                                style = labelStyle
                            )
                        }
                    }
                }

                // Tall single-column (1x2)
                widget.colSpan == 1 && widget.rowSpan >= 2 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(if (isRecording) 22.dp else 28.dp)
                        )
                        AnimatedVisibility(visible = isRecording) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(modifier = Modifier.height(4.dp))
                                RecordingTimerText(
                                    text = timerText,
                                    style = compactTimerStyle
                                )
                            }
                        }
                    }
                }

                // Large (2x2+)
                else -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val largeStyle = if (isRecording) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.labelLarge
                        }
                        RecordingTimerText(
                            text = if (isRecording) timerText else recordLabel,
                            style = largeStyle
                        )
                    }
                }
            }
        }
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(icon = Icons.Default.Mic)
    }
}

object StationTrackHistoryWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.TRACK_HISTORY,
    titleRes = R.string.player_widget_track_history,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = 6
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val stationUuid by remember(data) {
            data.session.map { it.currentStation?.stationUuid }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val repo = data.trackHistoryRepository
        val scope = rememberCoroutineScope()
        val listState = rememberLazyListState()
        val nestedScroll = rememberNoOpNestedScrollConnection()

        var historyWindow by rememberSaveable(stationUuid) { mutableIntStateOf(HISTORY_PAGE_SIZE) }
        var lastFetchedCount by remember(stationUuid) { mutableIntStateOf(0) }
        var loadMoreFromVisibleCount by remember(stationUuid) { mutableStateOf<Int?>(null) }

        val rawHistoryFlow = remember(stationUuid, historyWindow, repo) {
            if (stationUuid == null || repo == null) flowOf(emptyList())
            else repo.getTrackHistory(stationUuid!!, historyWindow)
        }
        val rawHistory by rawHistoryFlow.collectAsStateWithLifecycle(initialValue = emptyList())

        val mayHaveMore = rawHistory.size >= historyWindow
        val visibleHistory = remember(rawHistory, mayHaveMore) {
            lastFetchedCount = rawHistory.size
            if (mayHaveMore) HistorySessionGrouping.dropTrailingSession(rawHistory) else rawHistory
        }

        LaunchedEffect(visibleHistory.size, mayHaveMore, historyWindow) {
            val from = loadMoreFromVisibleCount ?: return@LaunchedEffect
            if (visibleHistory.size > from || !mayHaveMore) {
                loadMoreFromVisibleCount = null
            } else if (lastFetchedCount >= historyWindow) {
                historyWindow += HISTORY_PAGE_SIZE
            }
        }

        PlayerGridCardFrame {
            HistoryTab(
                trackHistory = visibleHistory,
                savedTracks = emptyList(),
                listState = listState,
                nestedScrollConnection = nestedScroll,
                onToggleStar = { track ->
                    val uuid = stationUuid ?: return@HistoryTab
                    scope.launch {
                        repo?.toggleTrackStarred(uuid, track.trackTitle, !track.isStarred)
                    }
                },
                onLoadMore = {
                    if (loadMoreFromVisibleCount == null && mayHaveMore) {
                        loadMoreFromVisibleCount = visibleHistory.size
                        historyWindow += HISTORY_PAGE_SIZE
                    }
                }
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.HISTORY)
    }
}

object StationRecordingsWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.STATION_RECORDINGS,
    titleRes = R.string.player_widget_station_recordings,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3,
    defaultColSpan = 6, defaultRowSpan = 6
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val recordings by data.stationRecordings.collectAsStateWithLifecycle()
        val stationUuid by remember(data) {
            data.session.map { it.currentStation?.stationUuid }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val viewModel: RecordingsViewModel = hiltViewModel()

        PlayerGridCardFrame {
            RecordingsTab(
                stationRecordings = recordings,
                listState = key(stationUuid) { rememberLazyListState() },
                nestedScrollConnection = rememberNoOpNestedScrollConnection(),
                onDeleteRecording = viewModel::deleteRecording,
                viewModel = viewModel
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.RECORDINGS)
    }
}

object StationSavedTracksWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.SAVED_TRACKS,
    titleRes = R.string.player_widget_saved_tracks,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 2, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = 4
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val stationUuid by remember(data) {
            data.session.map { it.currentStation?.stationUuid }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val repo = data.trackHistoryRepository
        val scope = rememberCoroutineScope()

        val savedTracksFlow = remember(stationUuid, repo) {
            if (stationUuid == null || repo == null) flowOf(emptyList())
            else repo.getStarredTracks(stationUuid!!)
        }
        val savedTracks by savedTracksFlow.collectAsStateWithLifecycle(initialValue = emptyList())

        var selectedTrack by rememberSaveable { mutableStateOf<String?>(null) }

        data.overlayHost.BindWidgetOverlay(
            key = "station_saved_track_dialog",
            isOpen = selectedTrack != null
        ) {
            val matching = savedTracks.firstOrNull { it.trackTitle == selectedTrack }
            TrackDialog(
                searchDialogTrack = selectedTrack,
                rawTrackName = matching?.rawTrackTitle,
                trackCoverArtUri = matching?.coverArtUrl,
                isFetchingArtwork = false,
                isStarred = matching != null,
                onToggleStar = matching?.let { item ->
                    {
                        val uuid = stationUuid ?: return@let
                        scope.launch {
                            repo?.toggleTrackStarred(uuid, item.trackTitle, false)
                        }
                    }
                },
                onDismissRequest = { selectedTrack = null }
            )
        }

        SavedTracksGridWidget(
            savedTracks = savedTracks,
            onToggleStar = { track ->
                val uuid = stationUuid ?: return@SavedTracksGridWidget
                scope.launch {
                    repo?.toggleTrackStarred(uuid, track.trackTitle, !track.isStarred)
                }
            },
            onOpenSearch = { title -> selectedTrack = title }
        )
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.SAVED_TRACKS)
    }
}

object StationInfoWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.INFO,
    titleRes = R.string.player_widget_info,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = 6
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val station by remember(data) {
            data.session.map { it.currentStation }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val target = station ?: return
        val listState = rememberLazyListState()
        val nestedScroll = rememberNoOpNestedScrollConnection()
        PlayerGridCardFrame {
            AboutTab(
                station = target,
                listState = listState,
                nestedScrollConnection = nestedScroll
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.INFO)
    }
}
