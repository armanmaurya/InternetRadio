package com.armanmaurya.internetradio.ui.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.components.removalDescription
import com.armanmaurya.internetradio.ui.shared.viewmodels.PendingStationRemoval

/** Asks before removing a station that something else goes with, like the phone's sheet. */
@Composable
fun TvRemoveStationDialog(removal: PendingStationRemoval, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    // Focus starts on the safe choice.
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            cancelFocus.requestFocus()
        } catch (_: Exception) {
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.width(420.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = stringResource(R.string.library_remove_title, removal.stationName),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Text(
                    text = removalDescription(removal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                )
                ListItem(
                    selected = false,
                    onClick = onDismiss,
                    headlineContent = { Text(stringResource(R.string.general_cancel)) },
                    scale = ListItemDefaults.scale(focusedScale = 1.02f),
                    modifier = Modifier.fillMaxWidth().focusRequester(cancelFocus)
                )
                ListItem(
                    selected = false,
                    onClick = onConfirm,
                    headlineContent = { Text(stringResource(R.string.library_remove_confirm)) },
                    scale = ListItemDefaults.scale(focusedScale = 1.02f),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
