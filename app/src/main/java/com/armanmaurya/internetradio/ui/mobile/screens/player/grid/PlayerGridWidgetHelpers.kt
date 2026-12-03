@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.AnimatedModeIcon
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniModeSwitcherBar
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.PlayerModeSegmentedPill
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.history.TrackHistoryItem
import kotlin.math.roundToInt

@Composable
internal fun rememberNoOpNestedScrollConnection(): NestedScrollConnection = remember {
    object : NestedScrollConnection {}
}

@Composable
internal fun PlayerGridCardFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp)),
        content = content
    )
}

/**
 * Shared adaptive volume widget for Station & Recording grids:
 * - Wide (`colSpan >= 3 && colSpan >= rowSpan`): inline horizontal Slider
 * - Tall (`rowSpan >= 3 && rowSpan > colSpan`): vertical touch fader bar
 * - Compact: icon button opening [VolumeDialog] with shared-bounds transition
 */
@Composable
internal fun SharedTransitionScope.AdaptiveVolumeWidget(
    colSpan: Int,
    rowSpan: Int,
    volumeLevel: Float,
    maxRange: Float,
    isBoostEnabled: Boolean,
    showVolumeDialog: Boolean,
    onVolumeChange: (Float) -> Unit,
    onOpenVolumeDialog: () -> Unit
) {
    val isBoosted = isBoostEnabled && volumeLevel > 1.0f
    val volumeIcon = when {
        volumeLevel == 0f -> Icons.AutoMirrored.Filled.VolumeOff
        volumeLevel < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }
    val containerColor = if (isBoosted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentTint = if (isBoosted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    fun normalizeAndSnap(rawFractionFromBottomOrLeft: Float): Float {
        val raw = rawFractionFromBottomOrLeft.coerceIn(0f, 1f) * maxRange
        return if (maxRange > 1f && raw in 0.97f..1.03f) 1.0f else raw
    }

    when {
        colSpan >= 3 && colSpan >= rowSpan -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = containerColor, shape = RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = volumeIcon,
                    contentDescription = stringResource(R.string.player_cd_volume),
                    tint = contentTint,
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(onClick = onOpenVolumeDialog)
                )
                Slider(
                    value = volumeLevel.coerceIn(0f, maxRange),
                    onValueChange = { rawValue ->
                        val snapped = if (maxRange > 1f && rawValue in 0.97f..1.03f) 1.0f else rawValue
                        onVolumeChange(snapped)
                    },
                    valueRange = 0f..maxRange,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        rowSpan >= 3 && rowSpan > colSpan -> {
            val fraction = (volumeLevel.coerceIn(0f, maxRange) / maxRange.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val fillColor = MaterialTheme.colorScheme.primary
            val trackBg = containerColor
            val onFillTint = MaterialTheme.colorScheme.onPrimary
            val unityTickColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.35f)
            val latestOnVolumeChange by rememberUpdatedState(onVolumeChange)
            val latestMaxRange by rememberUpdatedState(maxRange)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(trackBg)
                    .pointerInput(latestMaxRange) {
                        detectTapGestures { offset ->
                            if (size.height > 0) {
                                val frac = 1f - (offset.y / size.height.toFloat())
                                latestOnVolumeChange(normalizeAndSnap(frac))
                            }
                        }
                    }
                    .pointerInput(latestMaxRange) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            if (size.height > 0) {
                                val frac = 1f - (change.position.y / size.height.toFloat())
                                latestOnVolumeChange(normalizeAndSnap(frac))
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillH = size.height * fraction
                    if (fillH > 0f) {
                        drawRoundRect(
                            color = fillColor,
                            topLeft = Offset(0f, size.height - fillH),
                            size = Size(size.width, fillH),
                            cornerRadius = CornerRadius(0f, 0f)
                        )
                    }
                    if (latestMaxRange > 1f) {
                        val unityY = size.height * (1f - (1f / latestMaxRange))
                        drawLine(
                            color = unityTickColor,
                            start = Offset(size.width * 0.2f, unityY),
                            end = Offset(size.width * 0.8f, unityY),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${(volumeLevel.coerceIn(0f, maxRange) * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (fraction > 0.85f) onFillTint else contentTint,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = volumeIcon,
                        contentDescription = stringResource(R.string.player_cd_volume),
                        tint = if (fraction > 0.14f) onFillTint else contentTint,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable(onClick = onOpenVolumeDialog)
                    )
                }
            }
        }

        else -> {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !showVolumeDialog,
                    enter = fadeIn(tween(300)),
                    exit = fadeOut(tween(300))
                ) {
                    Box(
                        modifier = Modifier
                            .sharedBounds(
                                sharedContentState = rememberSharedContentState(key = "volume_container"),
                                animatedVisibilityScope = this@AnimatedVisibility,
                                enter = fadeIn(tween(300)),
                                exit = fadeOut(tween(300)),
                                boundsTransform = { _, _ -> tween(durationMillis = 350) },
                                clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(16.dp))
                            )
                            .fillMaxSize()
                            .background(color = containerColor, shape = RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenVolumeDialog),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = volumeIcon,
                            contentDescription = stringResource(R.string.player_cd_volume),
                            tint = contentTint,
                            modifier = Modifier
                                .sharedElement(
                                    sharedContentState = rememberSharedContentState(key = "volume_icon"),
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

/**
 * Adaptive Recording Note widget:
 * - Tall/card (`rowSpan >= 2`): Note card with header and multi-line note preview
 * - Wide single-row (`colSpan >= 3 && rowSpan == 1`): Inline pill showing single-line note preview
 * - Compact: Tonal icon button opening [RecordingNoteEditDialog]
 */
@Composable
internal fun AdaptiveNoteWidget(
    colSpan: Int,
    rowSpan: Int,
    note: String?,
    onOpenNoteDialog: () -> Unit
) {
    val cleanNote = note?.trim().orEmpty()
    val hasNote = cleanNote.isNotEmpty()
    val containerColor = if (hasNote) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (hasNote) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    when {
        rowSpan >= 2 -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = containerColor, shape = RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenNoteDialog)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Notes,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.recording_label_note),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(
                            if (hasNote) R.string.recording_edit_note else R.string.recording_add_note
                        ),
                        tint = contentColor.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = if (hasNote) cleanNote else stringResource(R.string.recording_note_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = if (hasNote) FontStyle.Normal else FontStyle.Italic,
                        color = if (hasNote) contentColor else contentColor.copy(alpha = 0.7f)
                    )
                }
            }
        }

        colSpan >= 3 -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = containerColor, shape = RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenNoteDialog)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Notes,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (hasNote) cleanNote else stringResource(R.string.recording_note_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = if (hasNote) FontStyle.Normal else FontStyle.Italic,
                    color = if (hasNote) contentColor else contentColor.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (hasNote) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
                )
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(
                        if (hasNote) R.string.recording_edit_note else R.string.recording_add_note
                    ),
                    tint = contentColor.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        else -> {
            FilledTonalIconButton(
                onClick = onOpenNoteDialog,
                modifier = Modifier.fillMaxSize(),
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = containerColor,
                    contentColor = contentColor
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Notes,
                    contentDescription = stringResource(
                        if (hasNote) R.string.recording_edit_note
                        else R.string.recording_add_note
                    ),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
internal fun SavedTracksGridWidget(
    savedTracks: List<TrackHistoryEntity>,
    onToggleStar: (TrackHistoryEntity) -> Unit,
    onOpenSearch: (String) -> Unit
) {
    PlayerGridCardFrame {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${stringResource(R.string.player_saved_songs)} (${savedTracks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (savedTracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.player_grid_no_saved_tracks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    items(savedTracks, key = { "saved_${it.id}" }) { track ->
                        TrackHistoryItem(
                            track = track,
                            onToggleStar = { onToggleStar(track) },
                            onClick = { onOpenSearch(track.trackTitle) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared adaptive Radio / Recording mode switcher widget:
 * - Wide (`colSpan >= 4`): full-width source summary bar (or single-source indicator when only one source is loaded)
 * - Medium (`colSpan in 2..3`): sliding segmented pill toggling Radio and Recording
 * - Compact (`colSpan == 1`): single swap icon button
 */
@Composable
internal fun AdaptiveModeSwitcherWidget(
    colSpan: Int,
    activeMode: ActivePlaybackMode,
    stationName: String?,
    recordingName: String?,
    isStationPlaying: Boolean,
    isRecordingPlaying: Boolean,
    onSelectMode: (ActivePlaybackMode) -> Unit
) {
    val canSwitch = !stationName.isNullOrBlank() && !recordingName.isNullOrBlank()
    val otherMode = if (activeMode == ActivePlaybackMode.STATION) {
        ActivePlaybackMode.RECORDING
    } else {
        ActivePlaybackMode.STATION
    }

    when {
        colSpan >= 4 -> {
            if (canSwitch) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clip(RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    MiniModeSwitcherBar(
                        activeMode = activeMode,
                        stationName = stationName,
                        recordingName = recordingName,
                        isStationPlaying = isStationPlaying,
                        isRecordingPlaying = isRecordingPlaying,
                        enabled = true,
                        onSelectMode = onSelectMode
                    )
                }
            } else {
                val activeName = if (activeMode == ActivePlaybackMode.RECORDING) {
                    recordingName ?: stationName.orEmpty()
                } else {
                    stationName ?: recordingName.orEmpty()
                }
                val activeLabelRes = if (activeMode == ActivePlaybackMode.RECORDING) {
                    R.string.player_mode_recording
                } else {
                    R.string.player_mode_radio
                }
                val activeIsPlaying = if (activeMode == ActivePlaybackMode.RECORDING) {
                    isRecordingPlaying
                } else {
                    isStationPlaying
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedModeIcon(
                        mode = activeMode,
                        isPlaying = activeIsPlaying,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                        contentDescription = stringResource(activeLabelRes),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = activeName.ifBlank { stringResource(activeLabelRes) },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        colSpan >= 2 -> {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .alpha(if (canSwitch) 1f else 0.45f),
                contentAlignment = Alignment.Center
            ) {
                val thumbW = ((maxWidth - 6.dp) / 2f).coerceIn(28.dp, 56.dp)
                val thumbH = (maxHeight - 6.dp).coerceIn(26.dp, 48.dp)
                PlayerModeSegmentedPill(
                    activeMode = activeMode,
                    isStationPlaying = isStationPlaying,
                    isRecordingPlaying = isRecordingPlaying,
                    enabled = canSwitch,
                    onSelectMode = onSelectMode,
                    thumbWidth = thumbW,
                    thumbHeight = thumbH
                )
            }
        }

        else -> {
            val cdRes = if (activeMode == ActivePlaybackMode.RECORDING) {
                R.string.player_cd_switch_to_radio
            } else {
                R.string.player_cd_switch_to_recording
            }
            FilledTonalIconButton(
                onClick = { onSelectMode(otherMode) },
                enabled = canSwitch,
                shapes = IconButtonShapes(
                    shape = RoundedCornerShape(16.dp),
                    pressedShape = RoundedCornerShape(10.dp)
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (canSwitch) 1f else 0.45f)
            ) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = stringResource(cdRes),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
