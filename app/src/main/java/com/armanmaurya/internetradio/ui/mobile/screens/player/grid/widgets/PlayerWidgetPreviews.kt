package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.AnimatedModeIcon
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun PreviewIconTile(
    icon: ImageVector,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    iconSize: Dp = 24.dp
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(color = containerColor, shape = shape)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun PreviewPlayPauseTile() {
    PreviewIconTile(
        icon = Icons.Default.PlayArrow,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        iconSize = 28.dp
    )
}

@Composable
internal fun PreviewTextTile(
    text: String,
    shape: Shape = RoundedCornerShape(12.dp),
    trailingArrow: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = shape
            )
            .clip(shape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingArrow) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun PreviewTitleBar(label: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun PreviewTrackPill(sampleText: String) {
    val pillShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = pillShape
            )
            .clip(pillShape)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = sampleText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        listOf(R.drawable.ic_youtube, R.drawable.ic_spotify, R.drawable.ic_google).forEach { iconRes ->
            Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun PreviewWaveformBar() {
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    val sampleAmps = listOf(0.25f, 0.55f, 0.85f, 0.40f, 0.72f, 0.95f, 0.50f, 0.30f, 0.78f, 0.60f, 0.90f, 0.42f, 0.65f, 0.35f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .padding(vertical = 4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val barW = 3.dp.toPx()
            val gap = 3.dp.toPx()
            val pitch = barW + gap
            val totalBars = ((size.width + gap) / pitch).toInt().coerceAtLeast(4)
            val minH = 2.dp.toPx()
            val corner = CornerRadius(barW / 2f)
            val centerY = size.height / 2f
            for (i in 0 until totalBars) {
                val x = size.width - (i + 1) * pitch + gap
                if (i < sampleAmps.size) {
                    val h = (minH + sampleAmps[i] * (size.height - minH)).coerceIn(minH, size.height)
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, centerY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = corner
                    )
                } else {
                    drawRoundRect(
                        color = emptyColor,
                        topLeft = Offset(x, centerY - minH / 2f),
                        size = Size(barW, minH),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

@Composable
internal fun PreviewEqualizerBar() {
    val resting = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    val active = MaterialTheme.colorScheme.primary
    val peak = MaterialTheme.colorScheme.tertiary
    val sampleLevels = listOf(0.32f, 0.70f, 0.92f, 0.54f, 0.80f, 0.42f, 0.66f, 0.28f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = sampleLevels.size
            val gap = 4.dp.toPx()
            val pillW = ((size.width - gap * (count - 1)) / count).coerceIn(3.dp.toPx(), 10.dp.toPx())
            val totalW = count * pillW + (count - 1) * gap
            val startX = (size.width - totalW) / 2f
            val corner = CornerRadius(pillW / 2f)
            val centerY = size.height / 2f
            for (i in 0 until count) {
                val level = sampleLevels[i]
                val h = (pillW + level * (size.height - pillW)).coerceIn(pillW, size.height)
                val color = if (level < 0.7f) {
                    lerp(resting, active, (level / 0.7f).coerceIn(0f, 1f))
                } else {
                    lerp(active, peak, ((level - 0.7f) / 0.3f).coerceIn(0f, 1f))
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(startX + i * (pillW + gap), centerY - h / 2f),
                    size = Size(pillW, h),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
internal fun PreviewSeekBarPill() {
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val fillFraction = 0.52f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp)
            )
            .clip(RoundedCornerShape(20.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fillX = size.width * fillFraction
            val amp = 4.dp.toPx()
            val steps = 28
            val twoPi = (2f * PI).toFloat()
            val frontPath = Path().apply {
                moveTo(0f, 0f)
                for (i in 0..steps) {
                    val fy = i.toFloat() / steps
                    val x = (fillX + sin(fy * twoPi * 1.5f) * amp).coerceIn(0f, size.width)
                    lineTo(x, fy * size.height)
                }
                lineTo(0f, size.height)
                close()
            }
            val backPath = Path().apply {
                moveTo(0f, 0f)
                for (i in 0..steps) {
                    val fy = i.toFloat() / steps
                    val x = (fillX + 2.dp.toPx() + sin(fy * twoPi * 1.5f + 1.6f) * amp).coerceIn(0f, size.width)
                    lineTo(x, fy * size.height)
                }
                lineTo(0f, size.height)
                close()
            }
            drawPath(path = backPath, color = primaryColor.copy(alpha = 0.3f))
            drawPath(path = frontPath, color = primaryColor)
        }
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val timeStyle = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontFeatureSettings = "tnum",
                lineHeight = 11.sp
            )
            Text(
                text = "01:24",
                style = timeStyle,
                fontWeight = FontWeight.SemiBold,
                color = onSurface
            )
            Text(
                text = "03:10",
                style = timeStyle,
                color = onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun PreviewModeSwitcherPill() {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(9.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            AnimatedModeIcon(
                mode = ActivePlaybackMode.STATION,
                isPlaying = false,
                tint = MaterialTheme.colorScheme.onPrimary,
                contentDescription = "",
                modifier = Modifier.size(18.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedModeIcon(
                mode = ActivePlaybackMode.RECORDING,
                isPlaying = false,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                contentDescription = "",
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun PreviewArtworkCard() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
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

internal enum class PanelPreviewKind { LYRICS, HISTORY, SAVED_TRACKS, INFO }

@Composable
internal fun PreviewPanelCard(kind: PanelPreviewKind) {
    val icon = when (kind) {
        PanelPreviewKind.LYRICS -> Icons.Default.Lyrics
        PanelPreviewKind.HISTORY -> Icons.Default.History
        PanelPreviewKind.SAVED_TRACKS -> Icons.Default.Star
        PanelPreviewKind.INFO -> Icons.Default.Info
    }
    val titleRes = when (kind) {
        PanelPreviewKind.LYRICS -> R.string.player_widget_lyrics
        PanelPreviewKind.HISTORY -> R.string.player_widget_track_history
        PanelPreviewKind.SAVED_TRACKS -> R.string.player_widget_saved_tracks
        PanelPreviewKind.INFO -> R.string.player_widget_info
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        when (kind) {
            PanelPreviewKind.LYRICS -> {
                PreviewPlaceholderLine(widthFraction = 0.65f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
                PreviewPlaceholderLine(widthFraction = 0.90f, color = MaterialTheme.colorScheme.primary)
                PreviewPlaceholderLine(widthFraction = 0.72f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
                PreviewPlaceholderLine(widthFraction = 0.55f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f))
            }
            PanelPreviewKind.HISTORY, PanelPreviewKind.SAVED_TRACKS -> {
                repeat(3) { idx ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    color = if (kind == PanelPreviewKind.SAVED_TRACKS) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(3.dp)
                                )
                        )
                        PreviewPlaceholderLine(
                            widthFraction = if (idx == 1) 0.65f else 0.85f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        )
                    }
                }
            }
            PanelPreviewKind.INFO -> {
                PreviewPlaceholderLine(widthFraction = 0.80f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                PreviewPlaceholderLine(widthFraction = 0.60f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f))
                PreviewPlaceholderLine(widthFraction = 0.75f, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f))
                PreviewPlaceholderLine(widthFraction = 0.50f, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun PreviewPlaceholderLine(
    widthFraction: Float,
    color: Color
) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(5.dp)
            .background(color = color, shape = RoundedCornerShape(3.dp))
    )
}
