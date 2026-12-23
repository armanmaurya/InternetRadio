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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.CommonWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PetFur
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayfulWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.PI
import kotlin.math.sin

private const val SWAY_MS = 1_200f
private const val PETTED_MS = 1_400L

internal enum class PetMood { SLEEPING, DANCING, PUZZLED }

internal fun petMood(isPlaying: Boolean, isLoading: Boolean): PetMood = when {
    isLoading -> PetMood.PUZZLED
    isPlaying -> PetMood.DANCING
    else -> PetMood.SLEEPING
}

class DancingPetWidget<T : Enum<T>, D>(
    type: T,
    private val audioFrameFlow: (D) -> Flow<AudioSampleFrame>,
    private val isPlayingFlow: (D) -> Flow<Boolean>,
    private val isLoadingFlow: (D) -> Flow<Boolean>,
    private val isRecordingFlow: (D) -> Flow<Boolean>
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_dancing_pet,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2,
    defaultColSpan = 3, defaultRowSpan = 3,
    settings = listOf(PlayfulWidgetSettings.petFur, CommonWidgetSettings.showBackground)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isLoading by remember(data) { isLoadingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val isRecording by remember(data) { isRecordingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val mood = petMood(isPlaying, isLoading)
        val isDancing = mood == PetMood.DANCING
        val onScreen = rememberOnScreenState()
        val levels = rememberAudioLevels(remember(data) { audioFrameFlow(data) }, isDancing, onScreen.isVisible)

        var swayMs by remember { mutableFloatStateOf(0f) }
        var energy by remember { mutableFloatStateOf(0f) }
        FrameLoop(key = isDancing, isOnScreen = onScreen.isVisible) { deltaMs ->
            energy = smoothLevel(energy, if (isDancing) 1f else 0f, deltaMs)
            swayMs = (swayMs + deltaMs) % SWAY_MS
            isDancing || energy > 0f
        }

        var pets by remember { mutableIntStateOf(0) }
        var isPetted by remember { mutableStateOf(false) }
        LaunchedEffect(pets) {
            if (pets == 0) return@LaunchedEffect
            isPetted = true
            delay(PETTED_MS)
            isPetted = false
        }
        val haptic = LocalHapticFeedback.current
        val description = stringResource(
            when (mood) {
                PetMood.SLEEPING -> R.string.player_widget_pet_sleeping
                PetMood.DANCING -> R.string.player_widget_pet_dancing
                PetMood.PUZZLED -> R.string.player_widget_pet_puzzled
            }
        )

        Pet(
            mood = mood,
            isPetted = isPetted,
            hasHeadphones = isRecording,
            fur = widget.setting(PlayfulWidgetSettings.petFur),
            showBackground = widget.setting(CommonWidgetSettings.showBackground),
            bounce = { levels.bass },
            sway = { energy * sin(2 * PI * swayMs / SWAY_MS).toFloat() },
            modifier = onScreen.modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = stringResource(R.string.player_widget_pet_action), role = Role.Button) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pets++
                }
                .semantics { contentDescription = description }
        )
    }

    @Composable
    override fun Preview() {
        Pet(
            mood = PetMood.DANCING,
            isPetted = false,
            hasHeadphones = true,
            fur = PetFur.ORANGE,
            showBackground = true,
            bounce = { 0.3f },
            sway = { 0.6f }
        )
    }
}

@Composable
private fun Pet(
    mood: PetMood,
    isPetted: Boolean,
    hasHeadphones: Boolean,
    fur: PetFur,
    showBackground: Boolean,
    bounce: () -> Float,
    sway: () -> Float,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val hearts by animateFloatAsState(
        targetValue = if (isPetted) 1f else 0f,
        animationSpec = remember { MotionScheme.expressive().slowSpatialSpec() },
        label = "hearts"
    )
    val furColor = when (fur) {
        PetFur.ORANGE -> Color(0xFFF0A04B)
        PetFur.GRAY -> Color(0xFF9AA0A8)
        PetFur.BLACK -> Color(0xFF50505C)
    }
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .then(
                if (showBackground) Modifier.background(colors.surfaceContainerHigh, RoundedCornerShape(16.dp))
                else Modifier
            )
    ) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.size(side)) {
            drawCat(mood, isPetted, hasHeadphones, furColor, colors.primary, bounce(), sway())
            if (hearts > 0.01f) {
                val alpha = hearts.coerceIn(0f, 1f)
                drawHeart(Offset(size.width * 0.17f, size.height * (0.34f - 0.12f * hearts)), size.width * 0.07f, colors.tertiary.copy(alpha = alpha))
                drawHeart(Offset(size.width * 0.86f, size.height * (0.28f - 0.12f * hearts)), size.width * 0.05f, colors.primary.copy(alpha = alpha))
            }
        }
        val symbol = when {
            isPetted -> null
            mood == PetMood.SLEEPING -> "z Z"
            mood == PetMood.PUZZLED -> "?"
            else -> null
        }
        if (symbol != null) {
            Text(
                text = symbol,
                style = MaterialTheme.typography.titleLargeEmphasized.copy(
                    fontSize = with(LocalDensity.current) { (side * 0.13f).toSp() }
                ),
                color = colors.primary,
                modifier = Modifier
                    .offset(x = side * 0.40f, y = -side * 0.38f)
                    .clearAndSetSemantics {}
            )
        }
    }
}

/** [bounce] is 0 to 1 and squashes the cat towards the floor; [sway] is -1 to 1, left to right. */
private fun DrawScope.drawCat(
    mood: PetMood,
    isPetted: Boolean,
    hasHeadphones: Boolean,
    fur: Color,
    accent: Color,
    bounce: Float,
    sway: Float
) {
    val s = size.minDimension
    val belly = lerp(fur, Color.White, 0.6f)
    // Dark fur is shaded lighter, so its stripes and tail still show on dark cards.
    val shade = if (fur.luminance() < 0.15f) lerp(fur, Color.White, 0.22f) else lerp(fur, Color.Black, 0.22f)
    val line = Color(0xFF2A2024)
    val isAsleep = mood == PetMood.SLEEPING
    val floor = s * 0.93f

    drawOval(Color.Black.copy(alpha = 0.12f), Offset(s * 0.22f, floor - s * 0.03f), Size(s * 0.56f, s * 0.07f))

    // Tail wags against the sway
    val tail = Path().apply {
        moveTo(s * 0.70f, s * 0.84f)
        cubicTo(s * 0.92f, s * 0.86f, s * (0.86f - sway * 0.06f), s * 0.62f, s * (0.90f - sway * 0.10f), s * 0.52f)
    }
    drawPath(tail, shade, style = Stroke(s * 0.065f, cap = StrokeCap.Round))

    // Body
    val bodyTop = s * (0.52f + bounce * 0.05f)
    drawOval(fur, Offset(s * 0.25f, bodyTop), Size(s * 0.50f, floor - bodyTop))
    drawOval(belly, Offset(s * 0.36f, bodyTop + s * 0.12f), Size(s * 0.28f, floor - bodyTop - s * 0.13f))
    val pawLift = s * 0.05f
    drawOval(fur, Offset(s * 0.27f, floor - s * 0.09f - maxOf(0f, sway) * pawLift), Size(s * 0.18f, s * 0.10f))
    drawOval(fur, Offset(s * 0.55f, floor - s * 0.09f - maxOf(0f, -sway) * pawLift), Size(s * 0.18f, s * 0.10f))

    // Head
    val tilt = if (mood == PetMood.PUZZLED) 14f else sway * 9f
    val headDrop = bounce * 0.07f + if (isAsleep) 0.05f else 0f
    translate(left = sway * s * 0.035f, top = headDrop * s) {
        rotate(degrees = tilt, pivot = Offset(s * 0.5f, s * 0.58f)) {
            fun ear(x: Float, direction: Float) {
                fun triangle(inset: Float) = Path().apply {
                    moveTo(s * (x - direction * (0.09f - inset)), s * (0.29f + inset * 0.4f))
                    lineTo(s * (x + direction * 0.05f), s * (0.11f + inset * 1.6f))
                    lineTo(s * (x + direction * (0.11f - inset)), s * (0.36f - inset * 0.4f))
                    close()
                }
                drawPath(triangle(0f), fur)
                drawPath(triangle(0.03f), Color(0xFFF3A6A6))
            }
            ear(0.33f, -1f)
            ear(0.67f, 1f)
            drawOval(fur, Offset(s * 0.21f, s * 0.21f), Size(s * 0.58f, s * 0.44f))
            listOf(0.44f, 0.50f, 0.56f).forEach { x ->
                drawLine(shade, Offset(s * x, s * 0.225f), Offset(s * x, s * 0.29f), s * 0.022f, StrokeCap.Round)
            }
            drawOval(belly, Offset(s * 0.38f, s * 0.46f), Size(s * 0.24f, s * 0.16f))

            val stroke = Stroke(s * 0.018f, cap = StrokeCap.Round)
            listOf(0.37f, 0.63f).forEach { x ->
                val eye = Offset(s * x, s * 0.42f)
                val eyeSize = Size(s * 0.10f, s * 0.07f)
                val eyeBox = eye - Offset(eyeSize.width / 2, eyeSize.height / 2)
                when {
                    isPetted -> drawArc(line, 180f, 180f, false, eyeBox, eyeSize, style = stroke)
                    isAsleep -> drawArc(line, 0f, 180f, false, eyeBox, eyeSize, style = stroke)
                    else -> {
                        val radius = s * if (mood == PetMood.PUZZLED && x > 0.5f) 0.052f else 0.042f
                        drawCircle(Color.White, radius * 1.2f, eye)
                        drawCircle(line, radius, eye)
                        drawCircle(Color.White, radius * 0.35f, eye - Offset(radius * 0.3f, radius * 0.35f))
                    }
                }
            }
            drawOval(Color(0xFFE77C86), Offset(s * 0.475f, s * 0.485f), Size(s * 0.05f, s * 0.035f))
            drawArc(line, 0f, 180f, false, Offset(s * 0.44f, s * 0.51f), Size(s * 0.06f, s * 0.045f), style = stroke)
            drawArc(line, 0f, 180f, false, Offset(s * 0.50f, s * 0.51f), Size(s * 0.06f, s * 0.045f), style = stroke)
            listOf(-1f, 1f).forEach { direction ->
                listOf(-0.02f, 0.03f).forEach { slope ->
                    drawLine(
                        color = shade,
                        start = Offset(s * (0.5f + direction * 0.17f), s * 0.52f),
                        end = Offset(s * (0.5f + direction * 0.33f), s * (0.52f + slope)),
                        strokeWidth = s * 0.008f,
                        cap = StrokeCap.Round
                    )
                }
            }
            if (hasHeadphones) {
                drawArc(
                    color = accent,
                    startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(s * 0.19f, s * 0.15f), size = Size(s * 0.62f, s * 0.56f),
                    style = Stroke(s * 0.045f, cap = StrokeCap.Round)
                )
                listOf(0.19f, 0.81f).forEach { x ->
                    drawOval(accent, Offset(s * (x - 0.055f), s * 0.35f), Size(s * 0.11f, s * 0.19f))
                }
            }
        }
    }
}

private fun DrawScope.drawHeart(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y + radius)
        cubicTo(center.x - radius * 1.8f, center.y - radius * 0.2f, center.x - radius * 0.7f, center.y - radius * 1.4f, center.x, center.y - radius * 0.4f)
        cubicTo(center.x + radius * 0.7f, center.y - radius * 1.4f, center.x + radius * 1.8f, center.y - radius * 0.2f, center.x, center.y + radius)
        close()
    }
    drawPath(path, color)
}
