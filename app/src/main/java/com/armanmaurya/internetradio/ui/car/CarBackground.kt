package com.armanmaurya.internetradio.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.armanmaurya.internetradio.domain.model.CarBackgroundStyle
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** What's behind the Library presets, as picked in Settings. */
@Composable
internal fun CarLibraryBackground(
    style: CarBackgroundStyle,
    imagePath: String?,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    when (style) {
        CarBackgroundStyle.APP -> Box(
            modifier = modifier.background(
                Brush.verticalGradient(listOf(colors.surfaceContainerLow, colors.surface))
            )
        )
        CarBackgroundStyle.WAVES -> WaveBackground(modifier)
        CarBackgroundStyle.BLACK -> Box(modifier = modifier.background(Color.Black))
        CarBackgroundStyle.PICTURE -> Box(modifier = modifier.background(colors.surface)) {
            if (imagePath != null) {
                AsyncImage(
                    model = File(imagePath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Darken the picture so names and logos stay readable on any photo.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.6f))
                            )
                        )
                )
            }
        }
    }
}

/** Dark backdrop with a soft wave of dots, in the style of a head unit's radio screen. */
@Composable
private fun WaveBackground(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val gradient = Brush.verticalGradient(
                listOf(Color(0xFF0C1619), Color(0xFF04080A), Color(0xFF0A1417))
            )
            val dotColor = Color(0xFF7FB8C0)
            val rows = 18
            val columns = 120
            val dot = 1.6.dp.toPx()
            val waveRows = List(rows) { row ->
                val depth = row / rows.toFloat()
                val baseY = size.height * (0.18f + depth * 0.62f)
                val amplitude = size.height * (0.09f - depth * 0.04f)
                val points = List(columns) { column ->
                    val t = column / (columns - 1f)
                    val phase = t * 2f * PI.toFloat() * 1.3f + row * 0.28f
                    Offset(size.width * t, baseY + sin(phase) * amplitude)
                }
                // Rows further back are fainter.
                points to (0.05f + 0.16f * (1f - depth))
            }
            onDrawBehind {
                drawRect(gradient)
                waveRows.forEach { (points, alpha) ->
                    drawPoints(
                        points = points,
                        pointMode = PointMode.Points,
                        color = dotColor.copy(alpha = alpha),
                        strokeWidth = dot,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    )
}
