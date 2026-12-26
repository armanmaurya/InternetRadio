package com.armanmaurya.internetradio.ui.mobile.screens.home.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.components.ConfirmSheet
import com.armanmaurya.internetradio.ui.mobile.components.MenuEntry
import com.armanmaurya.internetradio.ui.mobile.components.menuEntry
import com.armanmaurya.internetradio.ui.mobile.components.SheetAction
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus

private val StationSyncStatus.icon: ImageVector
    get() = when (this) {
        StationSyncStatus.SYNCED -> Icons.Default.CloudDone
        StationSyncStatus.WAITING -> Icons.Default.CloudUpload
        StationSyncStatus.DEVICE_ONLY -> Icons.Default.PhoneAndroid
        else -> Icons.Default.CloudOff
    }

private val StationSyncStatus.isProblem: Boolean
    get() = this == StationSyncStatus.ACCOUNT_FULL || this == StationSyncStatus.REFUSED || this == StationSyncStatus.OLD_ID

@Composable
private fun StationSyncStatus.label(): String = stringResource(
    when (this) {
        StationSyncStatus.SYNCED -> R.string.station_sync_synced
        StationSyncStatus.WAITING -> R.string.station_sync_waiting
        StationSyncStatus.ACCOUNT_FULL -> R.string.station_sync_account_full
        StationSyncStatus.REFUSED -> R.string.station_sync_refused
        StationSyncStatus.OLD_ID -> R.string.station_sync_old_id
        StationSyncStatus.DEVICE_ONLY -> R.string.station_sync_device_only
    }
)

/**
 * A small icon for a station that isn't synced; nothing for a synced one, so the list stays
 * clean. [tint] is the color for waiting and device-only stations; problems use the error color.
 */
@Composable
fun StationSyncBadge(status: StationSyncStatus?, tint: Color, modifier: Modifier = Modifier) {
    if (status == null || status == StationSyncStatus.SYNCED) return
    Icon(
        imageVector = status.icon,
        contentDescription = status.label(),
        tint = if (status.isProblem) MaterialTheme.colorScheme.error else tint,
        modifier = modifier.size(14.dp)
    )
}

/** The station menu's sync group: where it stands, then keeping it here only or syncing it again. */
@Composable
fun stationSyncMenuEntries(status: StationSyncStatus, onDeviceOnlyChange: (Boolean) -> Unit): List<MenuEntry> {
    val deviceOnly = status == StationSyncStatus.DEVICE_ONLY
    return listOf(
        menuEntry(
            label = status.label(),
            icon = status.icon,
            iconTint = if (status.isProblem) MaterialTheme.colorScheme.error else Color.Unspecified,
            enabled = false
        ),
        menuEntry(
            label = stringResource(if (deviceOnly) R.string.station_sync_include else R.string.station_sync_exclude),
            icon = if (deviceOnly) Icons.Default.Cloud else Icons.Default.PhoneAndroid,
            onClick = { onDeviceOnlyChange(!deviceOnly) }
        )
    )
}

/** Asks before keeping a station on this device only, since that removes it from the account. */
@Composable
fun DeviceOnlySheet(stationName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmSheet(
        icon = Icons.Default.PhoneAndroid,
        title = stringResource(R.string.station_sync_exclude_title),
        message = stringResource(R.string.station_sync_exclude_message, stationName),
        actions = listOf(
            SheetAction(stringResource(R.string.station_sync_exclude_confirm), SheetAction.Style.PRIMARY, onClick = onConfirm),
            SheetAction(stringResource(R.string.general_cancel), SheetAction.Style.TEXT, onClick = onDismiss)
        ),
        onDismiss = onDismiss
    )
}

/**
 * [onDeviceOnlyChange], asking first when the station is to stay on this device only. Shows the
 * question itself, so call it where a dialog may appear.
 */
@Composable
fun rememberDeviceOnlyChange(stationName: String, onDeviceOnlyChange: (Boolean) -> Unit): (Boolean) -> Unit {
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        DeviceOnlySheet(
            stationName = stationName,
            onConfirm = {
                asking = false
                onDeviceOnlyChange(true)
            },
            onDismiss = { asking = false }
        )
    }
    return { deviceOnly -> if (deviceOnly) asking = true else onDeviceOnlyChange(false) }
}
