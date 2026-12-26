@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.components.ConfirmSheet
import com.armanmaurya.internetradio.ui.mobile.components.SheetAction
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncQuestion
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import kotlinx.coroutines.delay

/** The sync switch, and while sync is on, how it stands with a button to sync now. */
@Composable
internal fun StationSyncSection(
    email: String,
    state: StationSyncState,
    backupFailed: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onFixIds: () -> Unit,
    onAdd: () -> Unit,
    onReplace: (android.net.Uri) -> Unit,
    onDontSync: () -> Unit,
    onBackupFailureShown: () -> Unit
) {
    val on = state as? StationSyncState.On
    val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    // Closing the question keeps it waiting; the status row opens it again.
    var questionHidden by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(on?.choice) { if (on?.choice == null) questionHidden = false }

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
                shape = if (on.unsyncable > 0) MiddleShape else BottomShape,
                onSyncNow = onSyncNow,
                onChoose = { questionHidden = false }
            )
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

    val question = on?.choice
    if (question != null && !questionHidden) {
        FirstSyncSheet(
            email = email,
            question = question,
            onAdd = onAdd,
            onReplace = onReplace,
            onDontSync = onDontSync,
            onDismiss = { questionHidden = true }
        )
    }
    if (backupFailed) {
        ConfirmSheet(
            icon = Icons.Default.ErrorOutline,
            title = stringResource(R.string.account_sync_backup_failed_title),
            message = stringResource(R.string.account_sync_backup_failed),
            // Closing the sheet reports it as shown.
            actions = listOf(SheetAction(stringResource(R.string.general_ok), SheetAction.Style.PRIMARY, onClick = {})),
            onDismiss = onBackupFailureShown
        )
    }
}

@Composable
private fun StatusRow(
    state: StationSyncState.On,
    colors: androidx.compose.material3.ListItemColors,
    shape: androidx.compose.ui.graphics.Shape,
    onSyncNow: () -> Unit,
    onChoose: () -> Unit
) {
    val error = state.error
    val (icon, text) = when {
        state.syncing -> null to stringResource(R.string.account_sync_syncing)
        state.choice != null -> Icons.Default.HelpOutline to stringResource(R.string.account_sync_waiting_choice)
        error == CloudError.Offline -> Icons.Default.CloudOff to stringResource(R.string.account_sync_offline)
        error == CloudError.LoginExpired -> Icons.Default.ErrorOutline to stringResource(R.string.account_sync_login_expired)
        error != null -> Icons.Default.ErrorOutline to stringResource(R.string.account_sync_error)
        else -> Icons.Default.CloudDone to syncedText(state.lastSyncedAt)
    }
    val notSynced = when {
        state.notSynced == 0 -> null
        state.accountFull -> pluralStringResource(R.plurals.account_sync_account_full, state.notSynced, state.notSynced)
        else -> pluralStringResource(R.plurals.account_sync_not_synced, state.notSynced, state.notSynced)
    }
    ListItem(
        headlineContent = { Text(text) },
        supportingContent = notSynced?.let { { Text(it) } },
        leadingContent = {
            if (icon == null) LoadingIndicator(Modifier.size(24.dp)) else StatusIcon(icon, isError = error != null)
        },
        trailingContent = {
            if (state.choice != null) {
                TextButton(onClick = onChoose, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.account_sync_choose))
                }
            } else {
                TextButton(onClick = onSyncNow, enabled = !state.syncing, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.account_sync_now), modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        colors = colors,
        modifier = Modifier.clip(shape)
    )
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

/** What to tell someone who asked for a sync that ended with [result], or null if it worked. */
@StringRes
internal fun syncProblem(result: StationSyncResult): Int? = when (result) {
    StationSyncResult.Synced, StationSyncResult.Off -> null
    is StationSyncResult.NeedsChoice -> R.string.library_sync_needs_choice
    is StationSyncResult.Failed -> when (result.error) {
        CloudError.Offline -> R.string.library_sync_offline
        CloudError.LoginExpired -> R.string.account_sync_login_expired
        else -> R.string.account_sync_error
    }
}

/** Asked once, when this device and the account both have stations. */
@Composable
private fun FirstSyncSheet(
    email: String,
    question: FirstSyncQuestion,
    onAdd: () -> Unit,
    onReplace: (android.net.Uri) -> Unit,
    onDontSync: () -> Unit,
    onDismiss: () -> Unit
) {
    val backupName = stringResource(R.string.account_sync_backup_file)
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(onReplace)
    }
    ConfirmSheet(
        icon = Icons.Default.CloudSync,
        title = stringResource(R.string.account_sync_choice_title),
        message = stringResource(
            R.string.account_sync_choice_message,
            question.deviceStations,
            email,
            question.accountStations
        ),
        actions = listOf(
            SheetAction(
                label = stringResource(R.string.account_sync_add),
                style = SheetAction.Style.PRIMARY,
                explanation = buildString {
                    append(stringResource(R.string.account_sync_add_message))
                    if (question.removedByAdd > 0) {
                        append(' ')
                        append(
                            pluralStringResource(
                                R.plurals.account_sync_add_removed, question.removedByAdd, question.removedByAdd
                            )
                        )
                    }
                },
                onClick = onAdd
            ),
            // The sheet stays while the user picks where to save the backup.
            SheetAction(
                label = stringResource(R.string.account_sync_replace),
                style = SheetAction.Style.TONAL,
                explanation = stringResource(R.string.account_sync_replace_message),
                closesSheet = false,
                onClick = { saveBackup.launch(backupName) }
            ),
            SheetAction(stringResource(R.string.account_sync_dont), SheetAction.Style.TEXT, onClick = onDontSync)
        ),
        onDismiss = onDismiss
    )
}


private val WholeShape = RoundedCornerShape(24.dp)
private val TopShape = RoundedCornerShape(24.dp, 24.dp, 4.dp, 4.dp)
private val MiddleShape = RoundedCornerShape(4.dp)
private val BottomShape = RoundedCornerShape(4.dp, 4.dp, 24.dp, 24.dp)
