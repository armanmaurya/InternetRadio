@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    kotlinx.coroutines.ExperimentalCoroutinesApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CassetteShell
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayfulWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlin.math.sqrt

private const val SIDE_MS = 30 * 60_000L

// All sizes below are shares of the cassette's width, like a real 100 x 64 mm shell.
private const val HEIGHT = 0.64f
private const val HUB_RADIUS = 0.095f
private const val FULL_RADIUS = 0.185f
private const val REEL_Y = 0.375f
private const val LEFT_REEL_X = 0.2875f
private const val RIGHT_REEL_X = 0.7125f
private const val HUB_DEGREES_PER_SECOND = 170f

private val Tape = Color(0xFF4A2C1D)
private val TapeEdge = Color(0xFF6B4531)
private val Paper = Color(0xFFF6EFDC)
private val Ink = Color(0xFF26356B)
private val Hub = Color(0xFFF7F7F2)
private val Steel = Color(0xFF8D9299)

data class CassettePosition(val isSideB: Boolean, val progress: Float)

/** Live radio has no end, so a side lasts 30 minutes of listening before the tape is flipped. */
internal fun livePosition(listenedMs: Long): CassettePosition {
    val listened = listenedMs.coerceAtLeast(0L)
    return CassettePosition(
        isSideB = (listened / SIDE_MS) % 2 == 1L,
        progress = (listened % SIDE_MS) / SIDE_MS.toFloat()
    )
}

internal fun recordingPosition(positionMs: Long, durationMs: Long) = CassettePosition(
    isSideB = false,
    progress = if (durationMs <= 0L) 0f else (positionMs / durationMs.toFloat()).coerceIn(0f, 1f)
)

/** Radius of a reel holding [amount] of the tape; its area, not its radius, grows evenly. */
internal fun tapeRadius(amount: Float): Float {
    val hub = HUB_RADIUS * HUB_RADIUS
    return sqrt(hub + amount.coerceIn(0f, 1f) * (FULL_RADIUS * FULL_RADIUS - hub))
}

/** Tape passes at one speed, so a reel holding less of it turns faster. Degrees per second. */
internal fun hubSpeed(amount: Float): Float = HUB_DEGREES_PER_SECOND * HUB_RADIUS / tapeRadius(amount)

internal fun livePositionFlow(session: Flow<PlaybackSession>): Flow<CassettePosition> = session
    .map { it.sessionActiveDurationMs to it.sessionResumeTimeMs }
    .distinctUntilChanged()
    .transformLatest { (activeMs, resumeTimeMs) ->
        if (resumeTimeMs == null) {
            emit(livePosition(activeMs))
        } else {
            while (true) {
                emit(livePosition(activeMs + System.currentTimeMillis() - resumeTimeMs))
                delay(1_000L)
            }
        }
    }

class CassetteWidget<T : Enum<T>, D>(
    type: T,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val positionFlow: (D) -> Flow<CassettePosition>,
    private val labelFlow: (D) -> Flow<String>,
    private val onTogglePlayPause: (D) -> Unit
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_cassette,
    category = WidgetCategory.MEDIA,
    minColSpan = 3, minRowSpan = 2,
    defaultColSpan = 5, defaultRowSpan = 3,
    settings = listOf(PlayfulWidgetSettings.cassetteShell)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val latestPosition by remember(data) { positionFlow(data) }.collectAsStateWithLifecycle(initialValue = null)
        // Waits for the real position, so a tape already on side B does not flip when it appears.
        val position = latestPosition ?: return
        val label by remember(data) { labelFlow(data) }.collectAsStateWithLifecycle(initialValue = "")
        val action = stringResource(if (isPlaying) R.string.player_cd_pause else R.string.player_cd_play)
        val onScreen = rememberOnScreenState()

        var leftAngle by remember { mutableFloatStateOf(0f) }
        var rightAngle by remember { mutableFloatStateOf(0f) }
        var motor by remember { mutableFloatStateOf(0f) }
        FrameLoop(key = isPlaying, isOnScreen = onScreen.isVisible) { deltaMs ->
            motor = smoothLevel(motor, if (isPlaying) 1f else 0f, deltaMs)
            val seconds = motor * deltaMs / 1_000f
            leftAngle = (leftAngle - hubSpeed(1f - position.progress) * seconds) % 360f
            rightAngle = (rightAngle - hubSpeed(position.progress) * seconds) % 360f
            isPlaying || motor > 0f
        }

        Cassette(
            position = position,
            label = label,
            shell = widget.setting(PlayfulWidgetSettings.cassetteShell),
            leftAngle = { leftAngle },
            rightAngle = { rightAngle },
            modifier = onScreen.modifier,
            shellModifier = Modifier
                .clickable(role = Role.Button) { onTogglePlayPause(data) }
                .semantics { contentDescription = action }
        )
    }

    @Composable
    override fun Preview() {
        Cassette(
            position = CassettePosition(isSideB = false, progress = 0.35f),
            label = stringResource(R.string.player_widget_cassette_preview_label),
            shell = CassetteShell.CLEAR,
            leftAngle = { 0f },
            rightAngle = { 20f }
        )
    }
}

@Composable
private fun Cassette(
    position: CassettePosition,
    label: String,
    shell: CassetteShell,
    leftAngle: () -> Float,
    rightAngle: () -> Float,
    modifier: Modifier = Modifier,
    shellModifier: Modifier = Modifier
) {
    // Swaps the side while the cassette is edge-on, so the flip hides the change.
    var shown by remember { mutableStateOf(position) }
    val flip = remember { Animatable(0f) }
    LaunchedEffect(position.isSideB) {
        if (shown.isSideB != position.isSideB) {
            flip.animateTo(90f, MotionScheme.expressive().defaultEffectsSpec())
            shown = position
            flip.snapTo(-90f)
            flip.animateTo(0f, MotionScheme.expressive().slowSpatialSpec())
        }
    }
    val current = if (shown.isSideB == position.isSideB) position else shown

    val shellColor = when (shell) {
        CassetteShell.CLEAR -> Color(0xFFDDE4EA).copy(alpha = 0.75f)
        CassetteShell.SMOKE -> Color(0xFF34343A)
        CassetteShell.THEME -> MaterialTheme.colorScheme.primaryContainer
    }
    val stripe = MaterialTheme.colorScheme.primary

    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = modifier.fillMaxSize()) {
        val width = minOf(maxWidth, maxHeight / HEIGHT)
        Box(
            modifier = Modifier
                .size(width, width * HEIGHT)
                .graphicsLayer {
                    rotationY = flip.value
                    cameraDistance = 14f * density
                }
                .clip(RoundedCornerShape(width * 0.035f))
                .then(shellModifier)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCassette(current.progress, shellColor, stripe, leftAngle(), rightAngle())
            }
            val density = LocalDensity.current
            Text(
                text = if (current.isSideB) "B" else "A",
                color = Ink,
                fontWeight = FontWeight.Black,
                fontSize = with(density) { (width * 0.065f).toSp() },
                lineHeight = with(density) { (width * 0.075f).toSp() },
                modifier = Modifier
                    .offset(x = width * 0.085f, y = width * 0.055f)
                    .clearAndSetSemantics {}
            )
            Text(
                text = label,
                color = Ink,
                fontFamily = FontFamily.Cursive,
                fontWeight = FontWeight.Bold,
                fontSize = with(density) { (width * 0.062f).toSp() },
                lineHeight = with(density) { (width * 0.075f).toSp() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .offset(x = width * 0.16f, y = width * 0.052f)
                    .size(width * 0.76f, width * 0.08f)
            )
        }
    }
}

private fun DrawScope.drawCassette(
    progress: Float,
    shell: Color,
    stripe: Color,
    leftAngle: Float,
    rightAngle: Float
) {
    val w = size.width
    fun at(x: Float, y: Float) = Offset(x * w, y * w)

    drawRoundRect(shell, cornerRadius = CornerRadius(w * 0.035f))

    // Tape path: down from each reel, around the rollers and along the bottom edge.
    val leftReel = at(LEFT_REEL_X, REEL_Y)
    val rightReel = at(RIGHT_REEL_X, REEL_Y)
    val leftRadius = tapeRadius(1f - progress) * w
    val rightRadius = tapeRadius(progress) * w
    val tapeWidth = w * 0.006f
    drawLine(Tape, leftReel - Offset(leftRadius * 0.97f, 0f), at(0.055f, 0.575f), tapeWidth)
    drawLine(Tape, rightReel + Offset(rightRadius * 0.97f, 0f), at(0.945f, 0.575f), tapeWidth)
    drawLine(Tape, at(0.07f, 0.602f), at(0.93f, 0.602f), tapeWidth)
    listOf(at(0.07f, 0.585f), at(0.93f, 0.585f)).forEach { roller ->
        drawCircle(Hub, w * 0.018f, roller)
        drawCircle(Steel, w * 0.006f, roller)
    }

    drawReel(leftReel, leftRadius, leftAngle)
    drawReel(rightReel, rightRadius, rightAngle)

    // Raised part around the tape heads
    val head = Path().apply {
        moveTo(w * 0.22f, w * HEIGHT)
        lineTo(w * 0.25f, w * 0.565f)
        lineTo(w * 0.75f, w * 0.565f)
        lineTo(w * 0.78f, w * HEIGHT)
        close()
    }
    drawPath(head, shell.copy(alpha = 0.9f))
    drawPath(head, Color.Black.copy(alpha = 0.25f), style = Stroke(w * 0.004f))
    listOf(0.33f, 0.43f, 0.57f, 0.67f).forEach { x ->
        drawCircle(Color.Black.copy(alpha = 0.45f), w * 0.011f, at(x, 0.605f))
    }

    // Paper label
    drawRoundRect(Paper, at(0.06f, 0.04f), Size(w * 0.88f, w * 0.135f), CornerRadius(w * 0.015f))
    drawLine(Ink.copy(alpha = 0.3f), at(0.16f, 0.128f), at(0.92f, 0.128f), w * 0.002f)
    drawRect(stripe, at(0.06f, 0.145f), Size(w * 0.88f, w * 0.018f))

    listOf(at(0.03f, 0.03f), at(0.97f, 0.03f), at(0.03f, 0.61f), at(0.97f, 0.61f), at(0.5f, 0.50f)).forEach { screw ->
        drawCircle(Steel, w * 0.012f, screw)
        drawLine(
            color = Color.Black.copy(alpha = 0.6f),
            start = screw - Offset(w * 0.007f, w * 0.004f),
            end = screw + Offset(w * 0.007f, w * 0.004f),
            strokeWidth = w * 0.003f
        )
    }
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.3f),
        cornerRadius = CornerRadius(w * 0.035f),
        style = Stroke(w * 0.006f)
    )
}

private fun DrawScope.drawReel(center: Offset, tapeRadius: Float, angle: Float) {
    val w = size.width
    drawCircle(Tape, tapeRadius, center)
    var ring = tapeRadius
    while (ring > HUB_RADIUS * w) {
        drawCircle(TapeEdge.copy(alpha = 0.35f), ring, center, style = Stroke(w * 0.0015f))
        ring -= w * 0.012f
    }
    val hub = HUB_RADIUS * 0.88f * w
    drawCircle(Hub, hub, center)
    drawCircle(Color.Black.copy(alpha = 0.55f), hub * 0.62f, center)
    drawCircle(Hub, hub * 0.62f, center, style = Stroke(w * 0.006f))
    repeat(6) { tooth ->
        rotate(degrees = angle + tooth * 60f, pivot = center) {
            drawLine(
                color = Hub,
                start = center - Offset(0f, hub * 0.62f),
                end = center - Offset(0f, hub * 0.36f),
                strokeWidth = hub * 0.17f,
                cap = StrokeCap.Round
            )
        }
    }
    // The clip holding the end of the tape shows that the whole hub turns.
    rotate(degrees = angle, pivot = center) {
        drawLine(
            color = Steel,
            start = center + Offset(0f, hub * 0.74f),
            end = center + Offset(0f, hub * 0.94f),
            strokeWidth = hub * 0.2f
        )
    }
}
