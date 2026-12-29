package com.armanmaurya.internetradio.ui.mobile.screens.home.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.ui.mobile.components.MenuEntry
import com.armanmaurya.internetradio.ui.mobile.components.menuEntry

private val StationSyncStatus.icon: ImageVector
    get() = when (this) {
        StationSyncStatus.SYNCED -> Icons.Default.CloudDone
        StationSyncStatus.WAITING -> Icons.Default.CloudUpload
        StationSyncStatus.CONFLICT -> Icons.Default.Difference
        else -> Icons.Default.CloudOff
    }

private val StationSyncStatus.isProblem: Boolean
    get() = this != StationSyncStatus.SYNCED && this != StationSyncStatus.WAITING

@Composable
private fun StationSyncStatus.label(): String = stringResource(
    when (this) {
        StationSyncStatus.SYNCED -> R.string.station_sync_synced
        StationSyncStatus.WAITING -> R.string.station_sync_waiting
        StationSyncStatus.CONFLICT -> R.string.station_sync_conflict
        StationSyncStatus.ACCOUNT_FULL -> R.string.station_sync_account_full
        StationSyncStatus.REFUSED -> R.string.station_sync_refused
        StationSyncStatus.OLD_ID -> R.string.station_sync_old_id
    }
)

/**
 * A small icon for a station that isn't synced; nothing for a synced one, so the list stays
 * clean. [tint] is the color for waiting stations; problems use the error color.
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

/** Where the station stands with the account. It only says so; there is nothing to tap. */
@Composable
fun stationSyncMenuEntry(status: StationSyncStatus): MenuEntry = menuEntry(
    label = status.label(),
    icon = status.icon,
    iconTint = if (status.isProblem) MaterialTheme.colorScheme.error else Color.Unspecified,
    enabled = false
)
