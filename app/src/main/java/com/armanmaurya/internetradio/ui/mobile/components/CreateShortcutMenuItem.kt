package com.armanmaurya.internetradio.ui.mobile.components

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.ShortcutController
import com.armanmaurya.internetradio.domain.model.RadioStation

/** Null outside the mobile app (previews), which hides the shortcut menu item. */
val LocalShortcutController = staticCompositionLocalOf<ShortcutController?> { null }

/**
 * "Create shortcut" for a library station, or a disabled "Shortcut added" when the station
 * already has one. Checked each time the menu opens, since the user can remove the icon any time.
 * Null outside the mobile app (previews).
 */
@Composable
fun rememberShortcutMenuEntry(station: RadioStation): MenuEntry? {
    val shortcutController = LocalShortcutController.current ?: return null
    val context = LocalContext.current
    var hasShortcut by remember(station.stationUuid) { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(station.stationUuid) {
        hasShortcut = shortcutController.hasShortcut(station.stationUuid)
    }

    return menuEntry(
        label = stringResource(
            if (hasShortcut == true) R.string.action_shortcut_added else R.string.action_create_shortcut
        ),
        icon = if (hasShortcut == true) Icons.Default.Check else Icons.Default.Add,
        enabled = hasShortcut == false,
        onClick = {
            if (!shortcutController.pinStationShortcut(station)) {
                Toast.makeText(context, R.string.shortcut_not_supported, Toast.LENGTH_SHORT).show()
            }
        }
    )
}
