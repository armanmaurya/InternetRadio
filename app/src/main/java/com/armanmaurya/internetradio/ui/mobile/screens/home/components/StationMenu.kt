package com.armanmaurya.internetradio.ui.mobile.screens.home.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.ui.mobile.components.ExpressiveMenu
import com.armanmaurya.internetradio.ui.mobile.components.rememberShortcutMenuEntry
import com.armanmaurya.internetradio.ui.mobile.components.menuEntry

/**
 * The station's ⋮ menu, shared by the grid and list cards. Groups: shortcut and recording,
 * export and edit, library and recents, then sync. Items without a handler are left out.
 */
@Composable
internal fun StationMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    station: RadioStation,
    isFavorite: Boolean,
    isRecording: Boolean,
    onStopRecordingClick: (() -> Unit)?,
    onRecordClick: (() -> Unit)?,
    onExportClick: (() -> Unit)?,
    onEditClick: (() -> Unit)?,
    onToggleFavoriteClick: (() -> Unit)?,
    onRemoveFromRecentClick: (() -> Unit)?,
    syncStatus: StationSyncStatus?,
    onDeviceOnlyChange: ((Boolean) -> Unit)?
) {
    // Shortcuts only exist for library stations
    val shortcut = if (isFavorite) rememberShortcutMenuEntry(station) else null
    val recording = when {
        onStopRecordingClick != null -> menuEntry(
            label = stringResource(R.string.action_stop_recording),
            icon = Icons.Default.Stop,
            iconTint = Color.Red,
            onClick = onStopRecordingClick
        )
        onRecordClick != null -> menuEntry(
            label = stringResource(if (isRecording) R.string.action_stop_recording else R.string.action_record_station),
            icon = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
            iconTint = if (isRecording) Color.Red else Color.Unspecified,
            onClick = onRecordClick
        )
        else -> null
    }
    val export = onExportClick?.let {
        menuEntry(stringResource(R.string.home_export_station), Icons.Default.FileUpload, onClick = it)
    }
    val edit = onEditClick?.let {
        menuEntry(stringResource(R.string.edit_station_title), Icons.Default.Edit, onClick = it)
    }
    val library = onToggleFavoriteClick?.let {
        menuEntry(
            label = stringResource(if (isFavorite) R.string.home_remove_from_library else R.string.home_add_to_library),
            icon = if (isFavorite) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
            destructive = isFavorite,
            onClick = it
        )
    }
    val recent = onRemoveFromRecentClick?.let {
        menuEntry(stringResource(R.string.home_remove_from_recent), Icons.Default.History, destructive = true, onClick = it)
    }
    val sync = if (syncStatus != null && onDeviceOnlyChange != null) stationSyncMenuEntries(syncStatus, onDeviceOnlyChange) else emptyList()

    ExpressiveMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        groups = listOf(
            listOfNotNull(shortcut, recording),
            listOfNotNull(export, edit),
            listOfNotNull(library, recent),
            sync
        )
    )
}
