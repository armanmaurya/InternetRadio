package com.armanmaurya.internetradio.ui.mobile.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter

/**
 * One item of an [ExpressiveMenu]. [destructive] colors it with the error color. A [selected]
 * item gets the selected shape and a check, as the current choice of a picker.
 */
class MenuEntry(
    val label: String,
    val icon: Painter? = null,
    val destructive: Boolean = false,
    val iconTint: Color = Color.Unspecified,
    val supportingText: String? = null,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val trailing: (@Composable () -> Unit)? = null,
    /** False keeps the menu open, for example to show a submenu. */
    val closesMenu: Boolean = true,
    val onClick: () -> Unit = {}
)

/** A [MenuEntry] with a vector icon. */
@Composable
fun menuEntry(
    label: String,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    iconTint: Color = Color.Unspecified,
    supportingText: String? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    closesMenu: Boolean = true,
    onClick: () -> Unit = {}
) = MenuEntry(
    label, icon?.let { rememberVectorPainter(it) }, destructive, iconTint, supportingText,
    enabled, selected, trailing, closesMenu, onClick
)

/**
 * An M3 Expressive menu: items in rounded groups, each item shaped by its place in its group.
 * Empty groups are left out, so callers can build groups from conditions.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    groups: List<List<MenuEntry>>,
    modifier: Modifier = Modifier
) {
    val shown = groups.filter { it.isNotEmpty() }
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier) {
        shown.forEachIndexed { groupIndex, group ->
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, shown.size)) {
                group.forEachIndexed { index, entry -> Item(entry, index, group.size, onDismissRequest) }
            }
            if (groupIndex != shown.lastIndex) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Item(entry: MenuEntry, index: Int, count: Int, dismiss: () -> Unit) {
    val color = if (entry.destructive) MaterialTheme.colorScheme.error else Color.Unspecified
    val iconTint = when {
        entry.iconTint != Color.Unspecified -> entry.iconTint
        entry.destructive -> MaterialTheme.colorScheme.error
        else -> Color.Unspecified
    }
    DropdownMenuItem(
        selected = entry.selected,
        onClick = {
            if (entry.closesMenu) dismiss()
            entry.onClick()
        },
        text = { Text(entry.label, color = if (entry.enabled) color else Color.Unspecified) },
        shapes = MenuDefaults.itemShape(index, count),
        leadingIcon = entry.icon?.let { painter ->
            {
                if (iconTint == Color.Unspecified || !entry.enabled) {
                    Icon(painter, contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
                } else {
                    Icon(painter, contentDescription = null, tint = iconTint, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
                }
            }
        },
        selectedLeadingIcon = {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
        },
        trailingContent = entry.trailing,
        supportingText = entry.supportingText?.let { { Text(it) } },
        enabled = entry.enabled
    )
}
