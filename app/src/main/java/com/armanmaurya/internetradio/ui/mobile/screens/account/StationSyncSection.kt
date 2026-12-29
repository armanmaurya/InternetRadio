@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import kotlinx.coroutines.delay

/** The sync switch, and while sync is on, how it stands with a button to sync now. */
@Composable
internal fun StationSyncSection(
    state: StationSyncState,
    onEnabledChange: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onFixIds: () -> Unit,
    onReview: () -> Unit
) {
    val on = state as? StationSyncState.On
    val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.account_sync_title)) },
            supportingContent = { Text(stringResource(R.string.account_sync_subtitle)) },
            leadingContent = { Icon(Icons.Default.CloudSync, contentDescription = null) },
            trailingContent = {
                Switch(
                    checked = on != null,
                    onCheckedChange = null,
                    thumbContent = if (on != null) {
                        { Icon(Icons.Default.Check, contentDescription = null, Modifier.size(SwitchDefaults.IconSize)) }
                    } else null
                )
            },
            colors = rowColors,
            modifier = Modifier
                .clip(if (on != null) TopShape else WholeShape)
                .toggleable(value = on != null, role = Role.Switch, onValueChange = onEnabledChange)
        )
        if (on != null) {
            StatusRow(
                state = on,
                colors = rowColors,
                shape = if (on.conflicts > 0 || on.unsyncable > 0) MiddleShape else BottomShape,
                onSyncNow = onSyncNow
            )
            if (on.conflicts > 0) {
                ListItem(
                    headlineContent = {
                        Text(pluralStringResource(R.plurals.sync_review_stations, on.conflicts, on.conflicts))
                    },
                    supportingContent = { Text(stringResource(R.string.sync_review_waiting)) },
                    leadingContent = { StatusIcon(Icons.Default.Difference, isError = false) },
                    trailingContent = {
                        TextButton(onClick = onReview, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.sync_review_open))
                        }
                    },
                    colors = rowColors,
                    modifier = Modifier.clip(if (on.unsyncable > 0) MiddleShape else BottomShape)
                )
            }
            if (on.unsyncable > 0) {
                ListItem(
                    headlineContent = {
                        Text(pluralStringResource(R.plurals.account_sync_unsyncable, on.unsyncable, on.unsyncable))
                    },
                    supportingContent = { Text(stringResource(R.string.account_sync_unsyncable_message)) },
                    leadingContent = { StatusIcon(Icons.Default.ErrorOutline, isError = false) },
                    trailingContent = {
                        TextButton(onClick = onFixIds, enabled = !on.syncing, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.account_sync_fix))
                        }
                    },
                    colors = rowColors,
                    modifier = Modifier.clip(BottomShape)
                )
            }
        }
    }
}

@Composable
private fun StatusRow(
    state: StationSyncState.On,
    colors: androidx.compose.material3.ListItemColors,
    shape: androidx.compose.ui.graphics.Shape,
    onSyncNow: () -> Unit
) {
    val error = state.error
    val (icon, text) = when {
        state.syncing -> null to stringResource(R.string.account_sync_syncing)
        error == CloudError.Offline -> Icons.Default.CloudOff to stringResource(R.string.account_sync_offline)
        error == CloudError.LoginExpired -> Icons.Default.ErrorOutline to stringResource(R.string.account_sync_login_expired)
        error != null -> Icons.Default.ErrorOutline to stringResource(R.string.account_sync_error)
        state.conflicts > 0 -> Icons.Default.CloudQueue to stringResource(R.string.account_sync_review)
        else -> Icons.Default.CloudDone to syncedText(state.lastSyncedAt)
    }
    val notSynced = notSyncedTexts(state)
    ListItem(
        headlineContent = { Text(text) },
        supportingContent = if (notSynced.isEmpty()) null else ({ Text(notSynced.joinToString("\n")) }),
        leadingContent = {
            if (icon == null) LoadingIndicator(Modifier.size(24.dp)) else StatusIcon(icon, isError = error != null)
        },
        trailingContent = {
            TextButton(onClick = onSyncNow, enabled = !state.syncing, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.account_sync_now), modifier = Modifier.padding(start = 8.dp))
            }
        },
        colors = colors,
        modifier = Modifier.clip(shape)
    )
}

/** What the server refused: stations, then saved songs. */
@Composable
internal fun notSyncedTexts(state: StationSyncState.On): List<String> = buildList {
    if (state.notSynced > 0) {
        val text = if (state.accountFull) R.plurals.account_sync_account_full else R.plurals.account_sync_not_synced
        add(pluralStringResource(text, state.notSynced, state.notSynced))
    }
    if (state.songsNotSynced > 0) {
        val text = if (state.songsFull) R.plurals.account_sync_songs_full else R.plurals.account_sync_songs_not_synced
        add(pluralStringResource(text, state.songsNotSynced, state.songsNotSynced))
    }
}

@Composable
private fun StatusIcon(icon: ImageVector, isError: Boolean) {
    Icon(
        icon,
        contentDescription = null,
        tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    )
}

/** "Synced 5 minutes ago", kept up to date while shown. */
@Composable
internal fun syncedText(lastSyncedAt: Long?): String {
    if (lastSyncedAt == null) return stringResource(R.string.account_sync_never)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lastSyncedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    if (now - lastSyncedAt < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.account_sync_just_now)
    val ago = DateUtils.getRelativeTimeSpanString(lastSyncedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    return stringResource(R.string.account_sync_synced, ago)
}

/** What to tell someone who asked for a sync that ended with [result], or null if nothing went wrong. */
@StringRes
internal fun syncProblem(result: StationSyncResult): Int? = when (result) {
    StationSyncResult.Synced, StationSyncResult.NeedsReview, StationSyncResult.Off -> null
    is StationSyncResult.Failed -> when (result.error) {
        CloudError.Offline -> R.string.library_sync_offline
        CloudError.LoginExpired -> R.string.account_sync_login_expired
        else -> R.string.account_sync_error
    }
}

private val WholeShape = RoundedCornerShape(24.dp)
private val TopShape = RoundedCornerShape(24.dp, 24.dp, 4.dp, 4.dp)
private val MiddleShape = RoundedCornerShape(4.dp)
private val BottomShape = RoundedCornerShape(4.dp, 4.dp, 24.dp, 24.dp)
