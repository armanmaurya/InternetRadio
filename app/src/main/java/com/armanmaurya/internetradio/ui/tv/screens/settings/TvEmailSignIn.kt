package com.armanmaurya.internetradio.ui.tv.screens.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.screens.account.signInErrorText
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInError
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInUiState

/** Signing in on the TV itself: the email to send a code to. The code page follows. */
@Composable
internal fun TvEmailSignInPage(
    uiState: SignInUiState,
    onEmailChange: (String) -> Unit,
    onSendCode: () -> Unit
) {
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusSafely(fieldFocus) }
    SettingsColumn(title = stringResource(R.string.tv_email_sign_in_title)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Hint(stringResource(R.string.account_email_message))
            TvTextField(
                value = uiState.email,
                onValueChange = onEmailChange,
                label = stringResource(R.string.account_email_label),
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                isError = uiState.error == SignInError.InvalidEmail,
                readOnly = uiState.isSending,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(onSend = { onSendCode() }),
                modifier = Modifier.focusRequester(fieldFocus)
            )
            uiState.error?.let { TvErrorText(signInErrorText(it)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = onSendCode, enabled = uiState.canSend) {
                    Text(stringResource(R.string.tv_email_send_code))
                }
                if (uiState.isSending) Busy()
            }
            Hint(stringResource(R.string.account_new_here))
        }
    }
}

/** The 6-digit code from the email; it is checked as soon as it is complete. */
@Composable
internal fun TvEmailCodePage(
    uiState: SignInUiState,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onChangeEmail: () -> Unit
) {
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusSafely(fieldFocus) }
    SettingsColumn(title = stringResource(R.string.account_check_email)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Hint(stringResource(R.string.tv_email_code_message, uiState.email.trim()))
            TvTextField(
                value = uiState.code,
                onValueChange = onCodeChange,
                label = stringResource(R.string.account_code_title),
                leadingIcon = { Icon(Icons.Default.Password, contentDescription = null) },
                isError = uiState.error == SignInError.WrongCode,
                readOnly = uiState.isVerifying,
                monospace = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onVerify() }),
                modifier = Modifier.focusRequester(fieldFocus)
            )
            uiState.error?.let { TvErrorText(signInErrorText(it)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Only a connection problem leaves a complete code behind.
                if (uiState.error is SignInError.Cloud && uiState.canVerify) {
                    Button(onClick = onVerify) { Text(stringResource(R.string.account_try_again)) }
                }
                OutlinedButton(onClick = onResend, enabled = uiState.canResend) {
                    Text(
                        if (uiState.resendSeconds > 0) {
                            stringResource(
                                R.string.account_resend_in,
                                DateUtils.formatElapsedTime(uiState.resendSeconds.toLong())
                            )
                        } else {
                            stringResource(R.string.account_resend)
                        }
                    )
                }
                OutlinedButton(onClick = onChangeEmail, enabled = !uiState.isVerifying) {
                    Text(stringResource(R.string.account_change_email))
                }
                if (uiState.isVerifying || uiState.isSending) Busy()
            }
        }
    }
}

@Composable
private fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    leadingIcon: @Composable () -> Unit,
    isError: Boolean,
    readOnly: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
    monospace: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = leadingIcon,
        singleLine = true,
        readOnly = readOnly,
        isError = isError,
        textStyle = if (monospace) {
            MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp)
        } else {
            MaterialTheme.typography.titleMedium
        },
        shape = RoundedCornerShape(8.dp),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.border,
            errorBorderColor = MaterialTheme.colorScheme.error,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = MaterialTheme.colorScheme.primary
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun TvErrorText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Busy() {
    LoadingIndicator(Modifier.size(36.dp))
}

private fun requestFocusSafely(focus: FocusRequester) {
    try {
        focus.requestFocus()
    } catch (_: Exception) {
    }
}
