package com.armanmaurya.internetradio.ui.tv.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.usecase.DeviceSignInState
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncQuestion
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.ui.mobile.screens.account.cloudErrorText
import com.armanmaurya.internetradio.ui.mobile.screens.account.syncedText
import com.armanmaurya.internetradio.ui.tv.components.QrCode
import kotlinx.coroutines.delay
import androidx.compose.material3.MaterialTheme as M3Theme

/** The Account rows at the top of TV Settings: sign in, or the account and its sync. */
@Composable
internal fun TvAccountSection(
    account: AccountState?,
    sync: StationSyncState,
    signInFocus: FocusRequester,
    signOutFocus: FocusRequester,
    chooseFocus: FocusRequester,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSetSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onChoose: () -> Unit,
    onFixIds: () -> Unit
) {
    // Nothing until the saved login is read, so the rows don't flash "Sign in" for a signed-in user.
    account ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingsSectionHeader(stringResource(R.string.account_title))
        when (account) {
            AccountState.SignedOut -> SettingsRow(
                title = stringResource(R.string.account_sign_in),
                value = stringResource(R.string.tv_account_sign_in_subtitle),
                icon = Icons.Default.AccountCircle,
                onClick = onSignIn,
                modifier = Modifier.focusRequester(signInFocus)
            )

            is AccountState.LoginExpired -> {
                SettingsRow(
                    title = stringResource(R.string.account_sign_in_again),
                    value = account.account.email,
                    icon = Icons.Default.AccountCircle,
                    onClick = onSignIn,
                    modifier = Modifier.focusRequester(signInFocus)
                )
                SignOutRow(account.account.email, signOutFocus, onSignOut)
            }

            is AccountState.SignedIn -> {
                SignOutRow(account.account.email, signOutFocus, onSignOut)
                SettingsToggleRow(
                    title = stringResource(R.string.account_sync_title),
                    icon = Icons.Default.CloudSync,
                    checked = sync is StationSyncState.On,
                    onCheckedChange = onSetSync,
                    description = syncDescription(sync)
                )
                if (sync is StationSyncState.On) {
                    if (sync.choice != null) {
                        SettingsRow(
                            title = stringResource(R.string.account_sync_waiting_choice),
                            icon = Icons.AutoMirrored.Filled.HelpOutline,
                            onClick = onChoose,
                            modifier = Modifier.focusRequester(chooseFocus)
                        )
                    } else {
                        SettingsRow(
                            title = stringResource(R.string.account_sync_now),
                            icon = Icons.Default.Sync,
                            onClick = { if (!sync.syncing) onSyncNow() },
                            showChevron = false
                        )
                    }
                    if (sync.unsyncable > 0) {
                        SettingsRow(
                            title = pluralStringResource(R.plurals.account_sync_unsyncable, sync.unsyncable, sync.unsyncable),
                            value = stringResource(R.string.account_sync_fix),
                            icon = Icons.Default.ErrorOutline,
                            onClick = { if (!sync.syncing) onFixIds() },
                            showChevron = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignOutRow(email: String, focus: FocusRequester, onSignOut: () -> Unit) {
    SettingsRow(
        title = stringResource(R.string.account_sign_out),
        value = email,
        icon = Icons.AutoMirrored.Filled.Logout,
        onClick = onSignOut,
        modifier = Modifier.focusRequester(focus)
    )
}

/** What sync is doing, the same words as the phone's Account screen. */
@Composable
private fun syncDescription(sync: StationSyncState): String {
    if (sync !is StationSyncState.On) return stringResource(R.string.account_sync_subtitle)
    val error = sync.error
    val status = when {
        sync.syncing -> stringResource(R.string.account_sync_syncing)
        sync.choice != null -> stringResource(R.string.account_sync_waiting_choice)
        error == CloudError.Offline -> stringResource(R.string.account_sync_offline)
        error == CloudError.LoginExpired -> stringResource(R.string.account_sync_login_expired)
        error != null -> stringResource(R.string.account_sync_error)
        else -> syncedText(sync.lastSyncedAt)
    }
    val notSynced = when {
        sync.notSynced == 0 -> null
        sync.accountFull -> pluralStringResource(R.plurals.account_sync_account_full, sync.notSynced, sync.notSynced)
        else -> pluralStringResource(R.plurals.account_sync_not_synced, sync.notSynced, sync.notSynced)
    }
    return if (notSynced == null) status else "$status · $notSynced"
}

/**
 * Signing in by scanning a QR code with a phone: the steps and the code on the left, the QR code
 * on the right. Asking the server runs only while the page is open.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TvSignInPage(
    state: DeviceSignInState,
    signedInEmail: String?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onUseEmail: () -> Unit,
    onDone: () -> Unit
) {
    val start by rememberUpdatedState(onStart)
    val stop by rememberUpdatedState(onStop)
    DisposableEffect(Unit) {
        start()
        onDispose { stop() }
    }
    if (state == DeviceSignInState.SignedIn) {
        LaunchedEffect(Unit) {
            delay(SIGNED_IN_SHOWN_MS)
            onDone()
        }
    }

    SettingsColumnWide(title = stringResource(R.string.tv_sign_in_title)) {
        when (state) {
            DeviceSignInState.Starting -> Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Status(stringResource(R.string.tv_sign_in_starting), loading = true)
                UseEmailButton(onUseEmail)
            }

            is DeviceSignInState.Waiting -> Row(
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Step(1, stringResource(R.string.tv_sign_in_step_scan))
                    Step(2, stringResource(R.string.tv_sign_in_step_visit, state.signIn.verificationUri.withoutScheme()))
                    Text(
                        text = state.signIn.userCode,
                        style = M3Theme.typography.displayMediumEmphasized.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 40.dp, top = 4.dp, bottom = 4.dp)
                    )
                    Step(3, stringResource(R.string.tv_sign_in_step_approve))
                    Text(
                        text = stringResource(R.string.tv_sign_in_in_app),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 40.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    val waiting = stringResource(R.string.tv_sign_in_waiting)
                    Status(
                        text = state.error?.let { stringResource(R.string.tv_sign_in_retrying, cloudErrorText(it)) } ?: waiting,
                        loading = true,
                        isError = state.error != null
                    )
                    Spacer(Modifier.height(12.dp))
                    UseEmailButton(onUseEmail)
                }
                QrCode(
                    text = state.signIn.verificationUriComplete,
                    contentDescription = stringResource(R.string.tv_sign_in_qr_description)
                )
            }

            DeviceSignInState.Denied -> Ended(
                message = stringResource(R.string.tv_sign_in_denied),
                action = stringResource(R.string.tv_sign_in_new_code),
                onAction = onRestart,
                onUseEmail = onUseEmail
            )

            is DeviceSignInState.Failed -> Ended(
                message = cloudErrorText(state.error),
                action = stringResource(R.string.account_try_again),
                onAction = onRestart,
                onUseEmail = onUseEmail
            )

            DeviceSignInState.SignedIn -> Status(
                text = signedInEmail?.let { stringResource(R.string.tv_sign_in_done, it) }
                    ?: stringResource(R.string.account_signed_in),
                loading = false
            )
        }
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "$number.",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp)
        )
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Status(text: String, loading: Boolean, isError: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        if (loading) LoadingIndicator(Modifier.size(36.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Signing in on the TV with an emailed code, for those who'd rather not use a phone. */
@Composable
private fun UseEmailButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.tv_sign_in_use_email))
    }
}

/** Denied or failed: the reason, and a button to start over, focused so OK presses it. */
@Composable
private fun Ended(message: String, action: String, onAction: () -> Unit, onUseEmail: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(message) {
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(start = 16.dp)) {
        Text(
            text = message,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onAction, modifier = Modifier.focusRequester(focus)) { Text(action) }
            UseEmailButton(onUseEmail)
        }
    }
}

/** Like [SettingsColumn], but as wide as the screen allows, for the QR code beside the steps. */
@Composable
private fun SettingsColumnWide(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 40.dp, top = 32.dp, end = 56.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(bottom = 32.dp)
        )
        content()
    }
}

/** "http://localhost:8080/device" → "localhost:8080/device": shorter to read and type. */
internal fun String.withoutScheme(): String = substringAfter("://").trimEnd('/')

/** Asked once when this TV and the account both have stations, the TV's version of the phone's sheet. */
@Composable
internal fun TvSyncChoicePage(
    question: FirstSyncQuestion,
    email: String,
    onAdd: () -> Unit,
    onReplace: () -> Unit,
    onDontSync: () -> Unit
) {
    val addFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            addFocus.requestFocus()
        } catch (_: Exception) {
        }
    }
    SettingsColumn(title = stringResource(R.string.account_sync_choice_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.tv_sync_choice_message, question.deviceStations, email, question.accountStations),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            )
            val addMessage = stringResource(R.string.account_sync_add_message) +
                if (question.removedByAdd > 0) " " + pluralStringResource(
                    R.plurals.account_sync_add_removed, question.removedByAdd, question.removedByAdd
                ) else ""
            ChoiceRow(stringResource(R.string.tv_sync_add), addMessage, onAdd, Modifier.focusRequester(addFocus))
            ChoiceRow(stringResource(R.string.account_sync_replace), stringResource(R.string.tv_sync_replace_message), onReplace)
            ChoiceRow(stringResource(R.string.account_sync_dont), null, onDontSync)
        }
    }
}

@Composable
private fun ChoiceRow(title: String, description: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        selected = false,
        onClick = onClick,
        headlineContent = { Text(title) },
        supportingContent = description?.let { { Text(it, maxLines = 3) } },
        scale = ListItemDefaults.scale(focusedScale = 1.02f),
        modifier = modifier.fillMaxWidth()
    )
}

private const val SIGNED_IN_SHOWN_MS = 1_500L
