@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.SubcomposeAsyncImage
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.coroutineContext

private const val FULL_SPEED_DEGREES_PER_SECOND = 90f
private const val SPEED_CHANGE_MS = 800f

/** Longest step per frame, so the record does not jump after a stall. */
private const val MAX_FRAME_MS = 64L

/** Rotation in degrees and speed in degrees per second. */
internal data class VinylSpin(val angle: Float, val velocity: Float)

internal fun VinylSpin.advance(isPlaying: Boolean, deltaMs: Long): VinylSpin {
    val speedChange = FULL_SPEED_DEGREES_PER_SECOND * deltaMs / SPEED_CHANGE_MS
    val newVelocity = (if (isPlaying) velocity + speedChange else velocity - speedChange)
        .coerceIn(0f, FULL_SPEED_DEGREES_PER_SECOND)
    return VinylSpin(angle = (angle + newVelocity * deltaMs / 1_000f) % 360f, velocity = newVelocity)
}

/** Spins up while playing and eases to a stop. Requests no frames when stopped or not visible. */
@Composable
internal fun rememberVinylAngle(isPlaying: Boolean): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    val spin = remember { mutableStateOf(VinylSpin(0f, 0f)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, isPlaying) {
        val motionScale = coroutineContext[MotionDurationScale]
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // The system "remove animations" setting, which can change while the app is in the background.
            if (motionScale?.scaleFactor == 0f) return@repeatOnLifecycle
            var lastFrameMs = withFrameMillis { it }
            while (isPlaying || spin.value.velocity > 0f) {
                withFrameMillis { frameMs ->
                    val deltaMs = (frameMs - lastFrameMs).coerceIn(0L, MAX_FRAME_MS)
                    lastFrameMs = frameMs
                    spin.value = spin.value.advance(isPlaying, deltaMs)
                    angle.floatValue = spin.value.angle
                }
            }
        }
    }
    return angle
}

/**
 * A record with artwork as its label; tapping it toggles playback.
 * [artwork] returns the label image, given whether the user prefers the track cover.
 */
class VinylWidget<T : Enum<T>, D>(
    type: T,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val artwork: @Composable (data: D, preferTrackCover: Boolean) -> Any?,
    private val onTogglePlayPause: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_vinyl,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2,
    defaultColSpan = 4, defaultRowSpan = 4,
    settings = listOf(CommonWidgetSettings.vinylTonearm, CommonWidgetSettings.artworkShowsTrackCover)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val angle = rememberVinylAngle(isPlaying)
        val image = artwork(data, widget.setting(CommonWidgetSettings.artworkShowsTrackCover))
        val action = stringResource(if (isPlaying) R.string.player_cd_pause else R.string.player_cd_play)

        Vinyl(
            image = image.takeIf { LocalAppPreferences.current.showStationThumbnails },
            isPlaying = isPlaying,
            showTonearm = widget.setting(CommonWidgetSettings.vinylTonearm),
            angle = { angle.value },
            discModifier = Modifier
                .clickable(role = Role.Button) { onTogglePlayPause(data) }
                .semantics { contentDescription = action }
        )
    }

    @Composable
    override fun Preview() {
        Vinyl(image = null, isPlaying = true, showTonearm = true, angle = { 0f })
    }
}

@Composable
private fun Vinyl(
    image: Any?,
    isPlaying: Boolean,
    showTonearm: Boolean,
    angle: () -> Float,
    discModifier: Modifier = Modifier
) {
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        val side = minOf(maxWidth, maxHeight)
        // Leaves room beside the record for the resting tonearm.
        val discSize = if (showTonearm) side * 0.88f else side
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(x = (discSize - side) / 2)
                .size(discSize)
                .clip(CircleShape)
                .then(discModifier)
        ) {
            VinylDisc()
            VinylLabel(
                image = image,
                modifier = Modifier
                    .size(discSize * 0.42f)
                    .graphicsLayer { rotationZ = angle() }
            )
            // Spindle hole
            Box(
                Modifier
                    .size(discSize * 0.03f)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
        if (showTonearm) Tonearm(isPlaying = isPlaying, modifier = Modifier.size(side))
    }
}

@Composable
private fun VinylDisc() {
    val colors = MaterialTheme.colorScheme
    // Records are dark in both themes; inverseSurface turns light in the dark theme.
    val isDarkTheme = colors.surface.luminance() < 0.5f
    val discColor = if (isDarkTheme) colors.surfaceContainerHighest else colors.inverseSurface
    val grooveColor = (if (isDarkTheme) colors.onSurface else colors.inverseOnSurface).copy(alpha = 0.12f)

    Canvas(Modifier.fillMaxSize()) {
        val radius = size.minDimension / 2f
        drawCircle(discColor, radius)
        listOf(0.52f, 0.60f, 0.68f, 0.76f, 0.84f, 0.92f).forEach { fraction ->
            drawCircle(grooveColor, radius * fraction, style = Stroke(width = radius * 0.012f))
        }
    }
}

@Composable
private fun VinylLabel(image: Any?, modifier: Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        val fallback: @Composable () -> Unit = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Default.Radio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxSize(0.5f)
                )
            }
        }
        if (image == null) {
            fallback()
        } else {
            SubcomposeAsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = { fallback() },
                error = { fallback() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Rests beside the record, and swings onto the grooves while playing. */
@Composable
private fun Tonearm(isPlaying: Boolean, modifier: Modifier) {
    val swing by animateFloatAsState(
        targetValue = if (isPlaying) 24f else 0f,
        animationSpec = remember { MotionScheme.expressive().defaultSpatialSpec() },
        label = "tonearm"
    )
    val armColor: Color = MaterialTheme.colorScheme.outline
    val headColor: Color = MaterialTheme.colorScheme.primary

    Canvas(modifier) {
        val side = size.minDimension
        val pivot = Offset(side * 0.94f, side * 0.08f)
        val head = Offset(side * 0.955f, side * 0.62f)
        rotate(degrees = swing, pivot = pivot) {
            drawLine(armColor, pivot, head, strokeWidth = side * 0.018f, cap = StrokeCap.Round)
            drawLine(
                color = headColor,
                start = head,
                end = Offset(head.x, head.y + side * 0.05f),
                strokeWidth = side * 0.04f,
                cap = StrokeCap.Round
            )
        }
        drawCircle(armColor, side * 0.05f, pivot)
        drawCircle(headColor, side * 0.022f, pivot)
    }
}
