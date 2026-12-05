package com.armanmaurya.internetradio.ui.car

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.PlayingVisualizer
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerUiState

/**
 * Station name, song and logo, with the page arrows at either side. Tapping the logo pauses or
 * resumes; tapping the name opens the full player.
 */
@Composable
internal fun CarNowPlayingBar(
    uiState: PlayerUiState,
    canPage: Boolean,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        // Scale the text with the space the head unit gives us.
        val nameSize = with(density) { (maxHeight * 0.28f).toSp() }.value.coerceIn(22f, 52f).sp
        val trackSize = (nameSize.value * 0.42f).coerceIn(14f, 22f).sp

        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PageArrow(isNext = false, enabled = canPage, onClick = onPreviousPage, modifier = Modifier.fillMaxHeight())

            val station = uiState.currentStation
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(
                        enabled = station != null,
                        onClickLabel = stringResource(R.string.car_cd_open_player),
                        onClick = onOpenPlayer
                    )
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = station?.name ?: stringResource(R.string.car_nothing_playing),
                    color = colors.onSurface,
                    fontSize = nameSize,
                    fontWeight = FontWeight.Light,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
                val track = nowPlayingLine(uiState)
                if (track != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = track,
                        color = colors.onSurfaceVariant,
                        fontSize = trackSize,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }

            NowPlayingLogo(
                uiState = uiState,
                onClick = onTogglePlayPause,
                modifier = Modifier.fillMaxHeight().aspectRatio(1f)
            )

            Spacer(Modifier.width(12.dp))

            PageArrow(isNext = true, enabled = canPage, onClick = onNextPage, modifier = Modifier.fillMaxHeight())
        }
    }
}

/**
 * Stands in for the now playing bar while the presets are being arranged: what to do next, a
 * Done button, and the page arrows to carry a preset to another page.
 */
@Composable
internal fun CarArrangeBar(
    pickedStationName: String?,
    canPage: Boolean,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val titleSize = with(density) { (maxHeight * 0.22f).toSp() }.value.coerceIn(22f, 44f).sp
        val hintSize = (titleSize.value * 0.5f).coerceIn(15f, 22f).sp

        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PageArrow(isNext = false, enabled = canPage, onClick = onPreviousPage, modifier = Modifier.fillMaxHeight())

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.car_arrange_title),
                    color = colors.onSurface,
                    fontSize = titleSize,
                    fontWeight = FontWeight.Light,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (pickedStationName != null) {
                        stringResource(R.string.car_arrange_moving, pickedStationName)
                    } else {
                        stringResource(R.string.car_arrange_hint)
                    },
                    color = if (pickedStationName != null) colors.primary else colors.onSurfaceVariant,
                    fontSize = hintSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .height(72.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(colors.primary)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.car_arrange_done),
                    color = colors.onPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.width(12.dp))

            PageArrow(isNext = true, enabled = canPage, onClick = onNextPage, modifier = Modifier.fillMaxHeight())
        }
    }
}

/** A hairline that fades out towards both ends. */
@Composable
internal fun FadedDivider(modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    Box(
        modifier = modifier
            .height(1.dp)
            .background(Brush.horizontalGradient(listOf(Color.Transparent, line, line, Color.Transparent)))
    )
}

@Composable
private fun nowPlayingLine(uiState: PlayerUiState): String? {
    if (uiState.currentStation == null) return null
    if (uiState.isLoading) return stringResource(R.string.car_connecting)
    if (uiState.isError) return stringResource(R.string.car_stream_error)
    val title = uiState.cleanTrackName?.takeIf { it.isNotBlank() }
    val artist = uiState.cleanArtistName?.takeIf { it.isNotBlank() }
    return when {
        title != null && artist != null -> "$artist — $title"
        title != null -> title
        else -> uiState.currentTrack?.takeIf { it.isNotBlank() }
    }
}

@Composable
private fun PageArrow(
    isNext: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.25f),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isNext) Icons.AutoMirrored.Filled.KeyboardArrowRight
            else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = stringResource(
                if (isNext) R.string.car_cd_next_page else R.string.car_cd_previous_page
            ),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(60.dp)
        )
    }
}

@Composable
private fun NowPlayingLogo(
    uiState: PlayerUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val station = uiState.currentStation
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22)
    val actionLabel = stringResource(if (uiState.isPlaying) R.string.car_cd_pause else R.string.car_cd_play)
    Box(
        modifier = modifier
            .clip(shape)
            // Logos are made for light backgrounds: a white card keeps them all readable.
            .background(if (station == null) colors.onSurface.copy(alpha = 0.08f) else Color.White)
            .clickable(enabled = station != null, onClickLabel = actionLabel, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (station == null) {
            Icon(
                imageVector = Icons.Default.Radio,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(0.45f)
            )
            return@Box
        }
        var failed by remember(station.favicon) { mutableStateOf(station.favicon.isBlank()) }
        if (failed) {
            Icon(
                imageVector = Icons.Default.Radio,
                contentDescription = null,
                tint = Color.DarkGray,
                modifier = Modifier.fillMaxSize(0.5f)
            )
        } else {
            AsyncImage(
                model = station.favicon,
                contentDescription = station.name,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().padding(10.dp)
            )
        }
        if (uiState.isLoading || !uiState.isPlaying) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(color = colors.primary, modifier = Modifier.fillMaxSize(0.45f))
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.fillMaxSize(0.55f)
                    )
                }
            }
        }
    }
}

/** Pages of presets, [grid] each, numbered across the whole library. */
@Composable
internal fun CarStationGrid(
    stations: List<RadioStation>,
    pagerState: PagerState,
    grid: CarGrid,
    currentStationUuid: String?,
    isPlaybackActive: Boolean,
    onStationClick: (RadioStation) -> Unit,
    onStationLongClick: (RadioStation) -> Unit,
    modifier: Modifier = Modifier,
    isArranging: Boolean = false,
    pickedStationUuid: String? = null
) {
    val columns = grid.columns
    val rows = grid.rows
    val pageSize = grid.pageSize
    val spacing = CarGridFit.TILE_SPACING_DP.dp

    Column(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            pageSpacing = 16.dp,
            beyondViewportPageCount = 1
        ) { page ->
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing)
                    ) {
                        for (column in 0 until columns) {
                            val index = page * pageSize + row * columns + column
                            val station = stations.getOrNull(index)
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (station != null) {
                                    CarStationTile(
                                        number = index + 1,
                                        station = station,
                                        isCurrent = station.stationUuid == currentStationUuid,
                                        isPlaybackActive = isPlaybackActive,
                                        isArranging = isArranging,
                                        isPicked = station.stationUuid == pickedStationUuid,
                                        onClick = { onStationClick(station) },
                                        onLongClick = { onStationLongClick(station) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PageIndicator(
            pageCount = pagerState.pageCount,
            currentPage = pagerState.currentPage,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp)
        )
    }
}

@Composable
private fun CarStationTile(
    number: Int,
    station: RadioStation,
    isCurrent: Boolean,
    isPlaybackActive: Boolean,
    isArranging: Boolean,
    isPicked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    // While arranging the presets settle back and the picked-up one stays full size, so it stands
    // out without spilling past the edge of the screen.
    val scale by animateFloatAsState(
        when {
            isPicked -> 1f
            pressed -> if (isArranging) 0.92f else 0.96f
            isArranging -> 0.94f
            else -> 1f
        },
        label = "tile_scale"
    )
    val highlight = isCurrent && !isArranging || isPicked

    // Soft glass: a gentle top-to-bottom fill and an edge that fades out towards the bottom.
    val fillTop by animateColorAsState(
        if (highlight) colors.primary.copy(alpha = 0.30f) else colors.onSurface.copy(alpha = 0.09f),
        label = "tile_fill_top"
    )
    val fillBottom by animateColorAsState(
        if (highlight) colors.primary.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0.03f),
        label = "tile_fill_bottom"
    )
    val edge by animateColorAsState(
        when {
            highlight -> colors.primary.copy(alpha = 0.85f)
            isArranging -> colors.onSurface.copy(alpha = 0.35f)
            else -> colors.onSurface.copy(alpha = 0.14f)
        },
        label = "tile_edge"
    )
    // While arranging every tile gets a full outline, so it reads as a place to drop onto.
    val edgeBrush = if (isPicked || isArranging) Brush.verticalGradient(listOf(edge, edge))
    else Brush.verticalGradient(listOf(edge, edge.copy(alpha = 0f)))

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(fillTop, fillBottom)))
            .border(BorderStroke(if (isPicked) 2.dp else 1.dp, edgeBrush), shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onLongClickLabel = stringResource(R.string.car_cd_arrange),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick
            )
    ) {
        // Tall tiles (one or two rows) have room for the name under the logo.
        val showName = maxHeight >= 100.dp
        var logoFailed by remember(station.favicon) { mutableStateOf(station.favicon.isBlank()) }

        if (logoFailed) {
            Text(
                text = station.name,
                color = if (isCurrent) colors.primary else colors.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (showName) 14.dp else 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AsyncImage(
                    model = station.favicon,
                    contentDescription = station.name,
                    contentScale = ContentScale.Fit,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = if (showName) 8.dp else 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                if (showName) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = station.name,
                        color = if (isCurrent) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Text(
            text = number.toString(),
            color = if (isCurrent) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 6.dp)
        )

        if (isCurrent) {
            PlayingVisualizer(
                isPlaybackActive = isPlaybackActive,
                barColor = colors.primary,
                barWidth = 3.dp,
                maxBarHeight = 12.dp,
                minBarHeight = 3.dp,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 10.dp)
            )
        }
    }
}

@Composable
private fun PageIndicator(pageCount: Int, currentPage: Int, modifier: Modifier = Modifier) {
    if (pageCount <= 1) {
        Spacer(modifier.height(4.dp))
        return
    }
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(pageCount) { page ->
            val selected = page == currentPage
            Box(
                modifier = Modifier
                    .width(if (selected) 24.dp else 8.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (selected) colors.primary else colors.onSurface.copy(alpha = 0.2f))
            )
        }
    }
}
