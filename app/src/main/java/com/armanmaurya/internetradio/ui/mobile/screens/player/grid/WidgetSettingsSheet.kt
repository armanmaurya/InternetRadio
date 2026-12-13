@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.rotate
import com.armanmaurya.internetradio.R
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.Slider

@Composable
internal fun WidgetSettingsBottomSheet(
    title: String,
    settings: List<WidgetSetting>,
    values: Map<String, String>,
    onValuesChange: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { onValuesChange(emptyMap()) },
                    enabled = values.isNotEmpty()
                ) {
                    Text(stringResource(R.string.player_widget_setting_reset))
                }
            }

            settings.forEach { setting ->
                when (setting) {
                    is WidgetSetting.Toggle -> ToggleSettingRow(setting, values, onValuesChange)
                    is WidgetSetting.Choice<*> -> ChoiceSettingRow(setting, values, onValuesChange)
                    is WidgetSetting.Count -> CountSettingRow(setting, values, onValuesChange)
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    setting: WidgetSetting.Toggle,
    values: Map<String, String>,
    onValuesChange: (Map<String, String>) -> Unit
) {
    val checked = setting.read(values)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { onValuesChange(setting.write(values, it)) }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(setting.titleRes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ChoiceSettingRow(
    setting: WidgetSetting.Choice<*>,
    values: Map<String, String>,
    onValuesChange: (Map<String, String>) -> Unit
) {
    val selectedIndex = setting.selectedIndex(values)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(setting.titleRes),
            style = MaterialTheme.typography.bodyLarge
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            repeat(setting.optionCount) { index ->
                val shapes = connectedChoiceShapes(index = index, count = setting.optionCount)
                ToggleButton(
                    checked = index == selectedIndex,
                    onCheckedChange = { onValuesChange(setting.writeIndex(values, index)) },
                    shapes = shapes,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton }
                ) {
                    val label = stringResource(setting.labelResAt(index))
                    val icon = setting.iconAt(index)
                    if (icon != null) {
                        Icon(
                            imageVector = icon.vector,
                            contentDescription = label,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(icon.rotationDegrees)
                        )
                    } else {
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private val ChoiceOuterCorner = 12.dp
private val ChoiceInnerCorner = 4.dp

/** Connected group shapes with softened (not pill) outer corners; checked keeps the same shape. */
private fun connectedChoiceShapes(index: Int, count: Int): ToggleButtonShapes {
    val start = if (index == 0) ChoiceOuterCorner else ChoiceInnerCorner
    val end = if (index == count - 1) ChoiceOuterCorner else ChoiceInnerCorner
    val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
    return ToggleButtonShapes(
        shape = shape,
        pressedShape = RoundedCornerShape(ChoiceInnerCorner),
        checkedShape = shape
    )
}

@Composable
private fun CountSettingRow(
    setting: WidgetSetting.Count,
    values: Map<String, String>,
    onValuesChange: (Map<String, String>) -> Unit
) {
    // Auto occupies one stop just below the range; drag locally and persist once on release.
    val autoStop = setting.range.first - 1
    val firstStop = if (setting.allowsAuto) autoStop else setting.range.first
    val stored = setting.read(values) ?: firstStop
    var position by remember(stored) { mutableFloatStateOf(stored.toFloat()) }
    val current = position.roundToInt()
    val isAuto = setting.allowsAuto && current == autoStop

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(setting.titleRes),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (isAuto) stringResource(setting.autoLabelRes!!) else current.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = position,
            onValueChange = { position = it },
            onValueChangeFinished = {
                val picked = position.roundToInt()
                onValuesChange(setting.write(values, if (setting.allowsAuto && picked == autoStop) null else picked))
            },
            valueRange = firstStop.toFloat()..setting.range.last.toFloat(),
            steps = (setting.range.last - firstStop - 1).coerceAtLeast(0)
        )
    }
}
