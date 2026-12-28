@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.collectWhileAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.HeaderPairButton
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingArtworkContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingNoteEditDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingSpeedDialog
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.RecordingTracksTabPage
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SPEED_CONTAINER_KEY
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.SPEED_VALUE_KEY
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.WaterWaveProgressPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.formatPlaybackSpeed
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.rememberSmoothRecordingFraction
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.AdaptiveNoteWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BindWidgetOverlay
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.titleTextStyle
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.SeekBarStyle
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.SeekBarTime
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.SkipInterval
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridCardFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberNoOpNestedScrollConnection
import com.armanmaurya.internetradio.ui.mobile.screens.player.playerMarquee
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.about.RecordingAboutTab
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences

internal fun effectiveRecordingDuration(recording: RecordingFile?, durationMs: Long): Long = when {
    durationMs > 0L -> durationMs
    recording != null && recording.durationMs > 0L -> recording.durationMs
    else -> 1L
}

object RecordingSpeedWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.SPEED,
    titleRes = R.string.player_widget_speed,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val speed by data.playbackSpeed.collectAsStateWithLifecycle()
        var showSpeedDialog by rememberSaveable { mutableStateOf(false) }

        BackHandler(enabled = showSpeedDialog) { showSpeedDialog = false }

        data.overlayHost.BindWidgetOverlay(
            key = "recording_speed_dialog",
            isOpen = showSpeedDialog
        ) {
            RecordingSpeedDialog(
                showDialog = showSpeedDialog,
                currentSpeed = speed,
                onDismissRequest = { showSpeedDialog = false },
                onSelectSpeed = data.onSpeedChange
            )
        }

        val shape = RoundedCornerShape(12.dp)
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !showSpeedDialog,
                enter = fadeIn(tween(300)),
                exit = fadeOut(tween(300))
            ) {
                HeaderPairButton(
                    checked = speed != 1.0f,
                    shape = shape,
                    enabled = true,
                    onClick = { showSpeedDialog = true },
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
                        text = formatPlaybackSpeed(speed),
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

    @Composable
    override fun Preview() {
        PreviewTextTile(text = "1.0x")
    }
}

object RecordingGoToWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.GO_TO_RECORDING,
    titleRes = R.string.player_widget_go_to_recording,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val target = recording ?: return
        HeaderPairButton(
            checked = false,
            shape = RoundedCornerShape(12.dp),
            enabled = true,
            onClick = {
                data.onCollapse()
                data.onNavigateToRecording(target)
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

    @Composable
    override fun Preview() {
        PreviewIconTile(
            icon = Icons.Default.NearMe,
            shape = RoundedCornerShape(12.dp),
            iconSize = 20.dp
        )
    }
}

object RecordingArtworkWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.ARTWORK,
    titleRes = R.string.player_widget_artwork,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2, maxColSpan = Int.MAX_VALUE, maxRowSpan = 10,
    defaultColSpan = 4, defaultRowSpan = 5,
    settings = listOf(CommonWidgetSettings.artworkCorner, CommonWidgetSettings.artworkShowsTrackCover)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val folderArtworkUri by data.folderArtworkUri.collectAsStateWithLifecycle()
        val activeTrack by data.activeTrack.collectAsStateWithLifecycle()
        val showStationThumbnails = LocalAppPreferences.current.showStationThumbnails
        val trackCoverByDefault = widget.setting(CommonWidgetSettings.artworkShowsTrackCover)
        var showCoverArt by rememberSaveable(trackCoverByDefault) { mutableStateOf(trackCoverByDefault) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(widget.setting(CommonWidgetSettings.artworkCorner).shape)
        ) {
            RecordingArtworkContent(
                folderArtworkUri = folderArtworkUri,
                trackCoverArtUrl = activeTrack?.coverArtUrl,
                showStationThumbnails = showStationThumbnails,
                showCoverArt = showCoverArt,
                onToggleCoverArt = { showCoverArt = !showCoverArt }
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewArtworkCard()
    }
}

object RecordingTitleWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.TITLE,
    titleRes = R.string.player_widget_title,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 2,
    defaultColSpan = 5, defaultRowSpan = 1,
    settings = listOf(CommonWidgetSettings.titleTextSize, CommonWidgetSettings.textAlign, CommonWidgetSettings.marquee)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val fileName = recording?.fileName.orEmpty()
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
                text = fileName,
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

object RecordingNoteWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.NOTE,
    titleRes = R.string.player_widget_note,
    category = WidgetCategory.MEDIA,
    minColSpan = 1, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 6,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val target = recording ?: return
        var showNoteDialog by rememberSaveable { mutableStateOf(false) }

        DisposableEffect(data.overlayHost, showNoteDialog) {
            data.overlayHost.updateOverlay(key = "recording_note_dialog", isOpen = showNoteDialog) {}
            onDispose { data.overlayHost.removeOverlay("recording_note_dialog") }
        }

        if (showNoteDialog) {
            RecordingNoteEditDialog(
                recording = target,
                onDismiss = { showNoteDialog = false },
                onSave = { newNote -> data.onSaveNote(target, newNote) }
            )
        }

        AdaptiveNoteWidget(
            colSpan = widget.colSpan,
            rowSpan = widget.rowSpan,
            note = target.note,
            onOpenNoteDialog = { showNoteDialog = true }
        )
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(
            icon = Icons.AutoMirrored.Filled.Notes,
            iconSize = 22.dp
        )
    }
}

private val SkipInterval.rewindIcon: ImageVector
    get() = when (this) {
        SkipInterval.SECONDS_5 -> Icons.Default.Replay5
        SkipInterval.SECONDS_10 -> Icons.Default.Replay10
        SkipInterval.SECONDS_30 -> Icons.Default.Replay30
    }

private val SkipInterval.forwardIcon: ImageVector
    get() = when (this) {
        SkipInterval.SECONDS_5 -> Icons.Default.Forward5
        SkipInterval.SECONDS_10 -> Icons.Default.Forward10
        SkipInterval.SECONDS_30 -> Icons.Default.Forward30
    }

object RecordingRewindWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.REWIND,
    titleRes = R.string.player_widget_rewind,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1,
    settings = listOf(CommonWidgetSettings.skipInterval)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val currentPositionMs by data.currentPositionMs.collectAsStateWithLifecycle()
        val interval = widget.setting(CommonWidgetSettings.skipInterval)
        FilledTonalIconButton(
            onClick = {
                val basePos = data.getPositionRealtime?.invoke() ?: currentPositionMs
                data.onSeek((basePos - interval.millis).coerceAtLeast(0L))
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
                imageVector = interval.rewindIcon,
                contentDescription = stringResource(R.string.recording_cd_rewind_seconds, interval.seconds),
                modifier = Modifier.size(24.dp)
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(icon = Icons.Default.Replay5)
    }
}

object RecordingSeekBarWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.SEEK_BAR,
    titleRes = R.string.player_widget_seek_bar,
    category = WidgetCategory.CONTROLS,
    minColSpan = 2, minRowSpan = 1, maxColSpan = Int.MAX_VALUE, maxRowSpan = 2,
    defaultColSpan = 4, defaultRowSpan = 1,
    settings = listOf(CommonWidgetSettings.seekBarStyle, CommonWidgetSettings.seekBarTime)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val target = recording ?: return
        val currentPositionMs by data.currentPositionMs.collectWhileAwake(initialValue = data.currentPositionMs.value)
        val durationMs by data.durationMs.collectAsStateWithLifecycle()
        val isPlayingNow by data.isPlaying.collectAsStateWithLifecycle()
        val isPlaying = isPlayingNow && LocalPlayerAwake.current.value
        val playbackSpeed by data.playbackSpeed.collectAsStateWithLifecycle()
        val effectiveDuration = effectiveRecordingDuration(target, durationMs)

        var isScrubbing by remember(target.uri) { mutableStateOf(false) }
        var scrubFraction by remember(target.uri) { mutableFloatStateOf(0f) }
        val smoothFractionState = rememberSmoothRecordingFraction(
            recordingUri = target.uri,
            currentPositionMs = currentPositionMs,
            durationMs = effectiveDuration,
            isPlaying = isPlaying,
            playbackSpeed = playbackSpeed,
            getCurrentPositionRealtime = data.getPositionRealtime
        )
        val displayPosMs = if (isScrubbing) {
            (scrubFraction.coerceIn(0f, 1f) * effectiveDuration).toLong()
        } else {
            currentPositionMs
        }
        val elapsedText = DateUtils.formatElapsedTime((displayPosMs / 1000L).coerceAtLeast(0L))
        val totalText = when {
            effectiveDuration <= 1L -> "00:00"
            widget.setting(CommonWidgetSettings.seekBarTime) == SeekBarTime.REMAINING -> {
                val remainingSec = ((effectiveDuration - displayPosMs) / 1000L).coerceAtLeast(0L)
                "-" + DateUtils.formatElapsedTime(remainingSec)
            }
            else -> DateUtils.formatElapsedTime(effectiveDuration / 1000L)
        }

        WaterWaveProgressPill(
            recordingUri = target.uri,
            fractionProvider = {
                if (isScrubbing) scrubFraction.coerceIn(0f, 1f) else smoothFractionState.value
            },
            isPlaying = isPlaying,
            isScrubbing = isScrubbing,
            elapsedText = elapsedText,
            totalText = totalText,
            onScrubStart = { frac ->
                isScrubbing = true
                scrubFraction = frac
            },
            onScrubDrag = { frac -> scrubFraction = frac },
            onScrubEnd = {
                data.onSeek((scrubFraction * effectiveDuration).toLong())
                isScrubbing = false
            },
            onScrubCancel = { isScrubbing = false },
            onTapSeek = { frac -> data.onSeek((frac * effectiveDuration).toLong()) },
            modifier = Modifier.fillMaxSize(),
            animateWave = widget.setting(CommonWidgetSettings.seekBarStyle) == SeekBarStyle.WAVE
        )
    }

    @Composable
    override fun Preview() {
        PreviewSeekBarPill()
    }
}

object RecordingForwardWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.FORWARD,
    titleRes = R.string.player_widget_forward,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1,
    settings = listOf(CommonWidgetSettings.skipInterval)
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val currentPositionMs by data.currentPositionMs.collectAsStateWithLifecycle()
        val durationMs by data.durationMs.collectAsStateWithLifecycle()
        val effectiveDuration = effectiveRecordingDuration(recording, durationMs)
        val interval = widget.setting(CommonWidgetSettings.skipInterval)

        FilledTonalIconButton(
            onClick = {
                val basePos = data.getPositionRealtime?.invoke() ?: currentPositionMs
                data.onSeek((basePos + interval.millis).coerceAtMost(effectiveDuration))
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
                imageVector = interval.forwardIcon,
                contentDescription = stringResource(R.string.recording_cd_forward_seconds, interval.seconds),
                modifier = Modifier.size(24.dp)
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(icon = Icons.Default.Forward5)
    }
}

object RecordingLoopWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.LOOP,
    titleRes = R.string.player_widget_loop,
    category = WidgetCategory.CONTROLS,
    minColSpan = 1, minRowSpan = 1, maxColSpan = 2, maxRowSpan = 2,
    defaultColSpan = 1, defaultRowSpan = 1
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val isLooping by data.isLooping.collectAsStateWithLifecycle()
        FilledTonalIconToggleButton(
            checked = isLooping,
            onCheckedChange = { data.onToggleLoop() },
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
                imageVector = if (isLooping) Icons.Default.RepeatOne else Icons.Default.Repeat,
                contentDescription = stringResource(
                    if (isLooping) R.string.recording_cd_loop_enabled
                    else R.string.recording_cd_loop_disabled
                ),
                modifier = Modifier.size(24.dp)
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewIconTile(icon = Icons.Default.Repeat)
    }
}

object RecordingTracksWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.TRACK_HISTORY,
    titleRes = R.string.player_widget_track_history,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = 5
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val target = recording ?: return
        val currentPositionMs by data.currentPositionMs.collectAsStateWithLifecycle()
        val listState = rememberLazyListState()
        val nestedScroll = rememberNoOpNestedScrollConnection()

        PlayerGridCardFrame {
            RecordingTracksTabPage(
                recording = target,
                currentPositionMs = currentPositionMs,
                listState = listState,
                nestedScrollConnection = nestedScroll,
                onSeek = data.onSeek
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.HISTORY)
    }
}

object RecordingInfoWidget : PlayerWidget<RecordingWidgetType, RecordingPlayerData>(
    type = RecordingWidgetType.INFO,
    titleRes = R.string.player_widget_info,
    category = WidgetCategory.PANELS,
    minColSpan = 3, minRowSpan = 3, maxColSpan = Int.MAX_VALUE, maxRowSpan = Int.MAX_VALUE,
    defaultColSpan = 6, defaultRowSpan = 6
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<RecordingWidgetType>,
        data: RecordingPlayerData
    ) {
        val recording by data.currentRecording.collectAsStateWithLifecycle()
        val target = recording ?: return
        val durationMs by data.durationMs.collectAsStateWithLifecycle()
        val effectiveDuration = effectiveRecordingDuration(target, durationMs)
        val listState = rememberLazyListState()
        val nestedScroll = rememberNoOpNestedScrollConnection()

        PlayerGridCardFrame {
            RecordingAboutTab(
                recording = target,
                effectiveDurationMs = effectiveDuration,
                listState = listState,
                nestedScrollConnection = nestedScroll,
                onSaveNote = { updatedNote -> data.onSaveNote(target, updatedNote) },
                onGoToRecording = {
                    data.onCollapse()
                    data.onNavigateToRecording(target)
                }
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.INFO)
    }
}
