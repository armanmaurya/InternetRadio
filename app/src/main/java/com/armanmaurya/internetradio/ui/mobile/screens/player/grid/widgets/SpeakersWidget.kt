@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayfulWidgetSettings
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.SpeakerCabinet
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.setting
import kotlinx.coroutines.flow.Flow

private val WoodLight = Color(0xFF9A6A43)
private val WoodDark = Color(0xFF6E4526)
private val DarkCabinet = Color(0xFF2C2C30)
private val Rubber = Color(0xFF161618)
private val Cone = Color(0xFF3A3A40)
private val ConeEdge = Color(0xFF242428)
private val Metal = Color(0xFFB9BDC4)

/** Colors of everything on the cabinet's face: the drivers' rings, cones and screws, and the grille. */
private data class SpeakerPalette(
    val metal: Color,
    val rubber: Color,
    val cone: Color,
    val coneEdge: Color,
    val grilleShade: Color,
    val grilleHole: Color
)

private val HardwarePalette = SpeakerPalette(
    metal = Metal,
    rubber = Rubber,
    cone = Cone,
    coneEdge = ConeEdge,
    grilleShade = Color.Black.copy(alpha = 0.35f),
    grilleHole = Color.Black.copy(alpha = 0.55f)
)

/** The Theme cabinet takes its drivers and grille from the theme too, so nothing looks pasted on. */
private fun themePalette(colors: ColorScheme) = SpeakerPalette(
    metal = lerp(colors.primaryContainer, colors.onPrimaryContainer, 0.35f),
    rubber = lerp(colors.primary, Color.Black, 0.75f),
    cone = lerp(colors.primary, Color.Black, 0.35f),
    coneEdge = lerp(colors.primary, Color.Black, 0.6f),
    grilleShade = colors.onPrimaryContainer.copy(alpha = 0.16f),
    grilleHole = colors.onPrimaryContainer.copy(alpha = 0.32f)
)

class SpeakersWidget<T : Enum<T>, D>(
    type: T,
    private val audioFrameFlow: (D) -> Flow<AudioSampleFrame>,
    private val isPlayingFlow: (D) -> Flow<Boolean>
) : PlayerWidget<T, D>(
    type = type,
    titleRes = R.string.player_widget_speakers,
    category = WidgetCategory.MEDIA,
    minColSpan = 2, minRowSpan = 2,
    defaultColSpan = 3, defaultRowSpan = 4,
    allowMultiple = true,
    settings = listOf(PlayfulWidgetSettings.speakerCabinet, PlayfulWidgetSettings.speakerGrille)
) {
    @Composable
    override fun SharedTransitionScope.Content(widget: PlacedWidget<T>, data: D) {
        val isPlaying by remember(data) { isPlayingFlow(data) }.collectAsStateWithLifecycle(initialValue = false)
        val onScreen = rememberOnScreenState()
        val levels = rememberAudioLevels(remember(data) { audioFrameFlow(data) }, isPlaying, onScreen.isVisible)
        Speakers(
            bass = { levels.bass },
            treble = { levels.treble },
            cabinet = widget.setting(PlayfulWidgetSettings.speakerCabinet),
            showGrille = widget.setting(PlayfulWidgetSettings.speakerGrille),
            modifier = onScreen.modifier
        )
    }

    @Composable
    override fun Preview() {
        Speakers(bass = { 0.4f }, treble = { 0.2f }, cabinet = SpeakerCabinet.WOOD, showGrille = false)
    }
}

@Composable
private fun Speakers(
    bass: () -> Float,
    treble: () -> Float,
    cabinet: SpeakerCabinet,
    showGrille: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.fillMaxSize()) {
        val isPair = size.width > size.height * 1.1f
        val gap = if (isPair) 8.dp.toPx() else 0f
        val cabinetSize = Size(if (isPair) (size.width - gap) / 2f else size.width, size.height)
        repeat(if (isPair) 2 else 1) { index ->
            translate(left = index * (cabinetSize.width + gap)) {
                drawSpeaker(cabinetSize, bass(), treble(), cabinet, showGrille, colors)
            }
        }
    }
}

private fun DrawScope.drawSpeaker(
    box: Size,
    bass: Float,
    treble: Float,
    cabinet: SpeakerCabinet,
    showGrille: Boolean,
    colors: ColorScheme
) {
    val corner = CornerRadius(16.dp.toPx())
    val palette = if (cabinet == SpeakerCabinet.THEME) themePalette(colors) else HardwarePalette
    val brush = when (cabinet) {
        SpeakerCabinet.WOOD -> Brush.horizontalGradient(
            listOf(WoodDark, WoodLight, WoodDark, WoodLight, WoodDark), endX = box.width
        )
        SpeakerCabinet.DARK -> Brush.verticalGradient(listOf(lerp(DarkCabinet, Color.White, 0.08f), DarkCabinet))
        SpeakerCabinet.THEME -> Brush.verticalGradient(
            listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.primary, 0.25f))
        )
    }
    drawRoundRect(brush, size = box, cornerRadius = corner)
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.25f),
        size = box,
        cornerRadius = corner,
        style = Stroke(1.dp.toPx())
    )

    // Woofer below, tweeter above, together filling the taller of the two directions.
    val woofer = minOf(box.width * 0.41f, box.height * 0.29f)
    val tweeter = woofer * 0.46f
    val gap = (box.height - 2 * (woofer + tweeter)) / 3f
    drawDriver(Offset(box.width / 2f, gap + tweeter), tweeter, push = treble * 0.10f, palette)
    drawDriver(Offset(box.width / 2f, box.height - gap - woofer), woofer, push = bass * 0.14f, palette)

    if (showGrille) {
        val inset = 8.dp.toPx()
        val pitch = 5.dp.toPx()
        drawRoundRect(
            color = palette.grilleShade,
            topLeft = Offset(inset, inset),
            size = Size(box.width - inset * 2, box.height - inset * 2),
            cornerRadius = CornerRadius(10.dp.toPx())
        )
        var y = inset + pitch
        while (y < box.height - inset) {
            var x = inset + pitch
            while (x < box.width - inset) {
                drawCircle(palette.grilleHole, radius = pitch * 0.3f, center = Offset(x, y))
                x += pitch
            }
            y += pitch
        }
    }
}

/** [push] is how far the cone has moved towards the viewer, as a share of its size. */
private fun DrawScope.drawDriver(center: Offset, radius: Float, push: Float, palette: SpeakerPalette) {
    drawCircle(palette.metal, radius, center)
    drawCircle(palette.rubber, radius * 0.94f, center)
    drawCircle(Color.White.copy(alpha = 0.10f), radius * 0.86f, center, style = Stroke(radius * 0.05f))
    val cone = radius * 0.74f * (1f + push)
    drawCircle(
        brush = Brush.radialGradient(
            0f to palette.rubber, 0.45f to palette.coneEdge, 1f to lerp(palette.cone, Color.White, push),
            center = center, radius = cone
        ),
        radius = cone,
        center = center
    )
    val cap = radius * 0.27f * (1f + push * 1.8f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(lerp(palette.cone, Color.White, 0.35f), palette.coneEdge),
            center = center - Offset(cap * 0.35f, cap * 0.35f),
            radius = cap * 1.4f
        ),
        radius = cap,
        center = center
    )
    repeat(4) { index ->
        val angle = Math.toRadians(45.0 + index * 90.0)
        val screw = Offset(
            center.x + (radius * 0.97f * kotlin.math.cos(angle)).toFloat(),
            center.y + (radius * 0.97f * kotlin.math.sin(angle)).toFloat()
        )
        drawCircle(palette.rubber, radius * 0.035f, screw)
    }
}
