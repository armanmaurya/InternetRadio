package com.armanmaurya.internetradio.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.CarGrid
import com.armanmaurya.internetradio.domain.model.CarModeSettings

/** "6 across, 1 down": a grid's size in words, so it can't be read the wrong way round. */
@Composable
fun carGridLabel(grid: CarGrid): String = stringResource(R.string.car_grid_size, grid.columns, grid.rows)

/**
 * Picks the presets per page for landscape and for portrait. Tapping a cell of the picker makes
 * the grid that size, saved straight away. Cells past what fits [screen] are dimmed, and a grid
 * that reaches into them is flagged, but can still be chosen.
 */
@Composable
fun CarGridDialog(
    settings: CarModeSettings,
    screen: CarScreen,
    onSetGrid: (portrait: Boolean, grid: CarGrid) -> Unit,
    onDismiss: () -> Unit
) {
    // Start on the way the screen is turned now: that's the grid being looked at.
    var portrait by rememberSaveable { mutableStateOf(screen.isPortrait) }
    val grid = settings.grid(portrait)
    val fits = (if (portrait == screen.isPortrait) screen else screen.turned()).recommendedGrid
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.car_settings_grid_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf(false to R.string.car_grid_landscape, true to R.string.car_grid_portrait)
                        .forEachIndexed { position, (isPortrait, label) ->
                            SegmentedButton(
                                selected = portrait == isPortrait,
                                onClick = { portrait = isPortrait },
                                shape = SegmentedButtonDefaults.itemShape(position, 2)
                            ) { Text(stringResource(label)) }
                        }
                }

                CarGridPicker(
                    selected = grid,
                    fits = fits,
                    onSelect = { onSetGrid(portrait, it) }
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = carGridLabel(grid) + " · " +
                            pluralStringResource(R.plurals.car_grid_presets, grid.pageSize, grid.pageSize),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(
                            if (portrait) R.string.car_grid_fits_portrait else R.string.car_grid_fits_landscape,
                            fits.columns,
                            fits.rows
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                    if (!grid.fitsWithin(fits)) {
                        Text(
                            text = stringResource(R.string.car_grid_too_small),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.car_grid_arrange_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.car_arrange_done)) }
        }
    )
}

/**
 * Every grid from 1 × 1 to [CarGrid.MAX_COLUMNS] × [CarGrid.MAX_ROWS] as a block of cells, the
 * [selected] ones filled. Cells inside [fits] have a solid outline, the rest a faint one; selected
 * cells past [fits] are filled in the error colour.
 */
@Composable
private fun CarGridPicker(
    selected: CarGrid,
    fits: CarGrid,
    onSelect: (CarGrid) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 1..CarGrid.MAX_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (column in 1..CarGrid.MAX_COLUMNS) {
                    val cell = CarGrid(columns = column, rows = row)
                    val isSelected = cell.fitsWithin(selected)
                    val isFitting = cell.fitsWithin(fits)
                    val fill = when {
                        isSelected && isFitting -> colors.primary
                        isSelected -> colors.error
                        isFitting -> colors.surfaceVariant
                        else -> Color.Transparent
                    }
                    val edge = when {
                        isSelected -> Color.Transparent
                        isFitting -> colors.outline
                        else -> colors.outlineVariant.copy(alpha = 0.5f)
                    }
                    val label = carGridLabel(cell)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(shape)
                            .background(fill)
                            .border(1.dp, edge, shape)
                            .clickable(role = Role.RadioButton) { onSelect(cell) }
                            .semantics {
                                contentDescription = label
                                this.selected = cell == selected
                            }
                    )
                }
            }
        }
    }
}
