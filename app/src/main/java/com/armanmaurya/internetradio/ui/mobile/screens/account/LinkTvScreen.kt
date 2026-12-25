@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ConnectedTv
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.TvOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.LinkCode
import com.armanmaurya.internetradio.ui.shared.viewmodels.LinkTvError
import com.armanmaurya.internetradio.ui.shared.viewmodels.LinkTvStep
import com.armanmaurya.internetradio.ui.shared.viewmodels.LinkTvUiState

/**
 * "Link a TV": the code the TV shows is typed here or arrives from its QR code, then the TV is
 * named so the user can check it is theirs before linking it. Signed out, it asks to sign in first.
 */
@Composable
fun LinkTvScreen(
    accountState: AccountState?,
    uiState: LinkTvUiState,
    onCodeChange: (String) -> Unit,
    onLookUp: () -> Unit,
    onLink: () -> Unit,
    onDeny: () -> Unit,
    onEditCode: () -> Unit,
    onSignIn: () -> Unit,
    onClose: () -> Unit,
    contentPadding: PaddingValues = PaddingValues()
) {
    // Back from confirming returns to the code, so a mistyped one is easy to fix.
    BackHandler(enabled = uiState.step is LinkTvStep.Confirm && !uiState.isBusy, onBack = onEditCode)
    val onBack = if (uiState.step is LinkTvStep.Confirm) onEditCode else onClose

    when {
        // The saved login is still being read.
        accountState == null -> Unit
        accountState !is AccountState.SignedIn -> SignedOut(onSignIn, onBack, contentPadding)
        else -> when (val step = uiState.step) {
            LinkTvStep.Enter -> EnterCode(uiState, onCodeChange, onLookUp, onBack, contentPadding)
            is LinkTvStep.Confirm -> Confirm(
                step = step,
                email = accountState.account.email,
                uiState = uiState,
                onLink = onLink,
                onDeny = onDeny,
                onBack = onBack,
                contentPadding = contentPadding
            )
            is LinkTvStep.Linked -> Finished(
                icon = Icons.Default.CheckCircle,
                title = stringResource(R.string.link_tv_linked_title),
                message = stringResource(R.string.link_tv_linked_message, deviceName(step.deviceName)),
                onClose = onClose,
                contentPadding = contentPadding
            )
            is LinkTvStep.Denied -> Finished(
                icon = Icons.Default.TvOff,
                title = stringResource(R.string.link_tv_denied_title),
                message = stringResource(R.string.link_tv_denied_message, deviceName(step.deviceName)),
                onClose = onClose,
                contentPadding = contentPadding
            )
        }
    }
}

@Composable
private fun SignedOut(
    onSignIn: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues
) {
    SignInScaffold(
        icon = Icons.Default.Tv,
        iconShape = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) },
        title = stringResource(R.string.link_tv_title),
        onBackClick = onBack,
        contentPadding = contentPadding,
        message = { Message(stringResource(R.string.link_tv_sign_in_first)) }
    ) {
        SignInButton(
            text = stringResource(R.string.account_sign_in),
            enabled = true,
            isLoading = false,
            onClick = onSignIn
        )
    }
}

@Composable
private fun EnterCode(
    uiState: LinkTvUiState,
    onCodeChange: (String) -> Unit,
    onLookUp: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues
) {
    SignInScaffold(
        icon = Icons.Default.Tv,
        iconShape = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) },
        title = stringResource(R.string.link_tv_title),
        onBackClick = onBack,
        contentPadding = contentPadding,
        message = { Message(stringResource(R.string.link_tv_enter_message)) }
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            if (!LinkCode.isComplete(uiState.code)) focus.requestFocus()
        }
        val shown = LinkCode.format(uiState.code)
        TextField(
            // The caret stays at the end, as the dash is added and removed while typing.
            value = TextFieldValue(shown, selection = TextRange(shown.length)),
            onValueChange = { onCodeChange(it.text) },
            label = { Text(stringResource(R.string.link_tv_code_label)) },
            placeholder = { Text(CODE_PLACEHOLDER, fontFamily = FontFamily.Monospace) },
            singleLine = true,
            readOnly = uiState.isBusy,
            isError = uiState.error == LinkTvError.InvalidCode,
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            ),
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { onLookUp() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
        )
        uiState.error?.let { ErrorText(linkTvErrorText(it), Modifier.fillMaxWidth().padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        SignInButton(
            text = stringResource(R.string.account_continue),
            enabled = uiState.canLookUp,
            isLoading = uiState.isBusy,
            onClick = onLookUp
        )
    }
}

@Composable
private fun Confirm(
    step: LinkTvStep.Confirm,
    email: String,
    uiState: LinkTvUiState,
    onLink: () -> Unit,
    onDeny: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues
) {
    val name = deviceName(step.request.deviceName)
    SignInScaffold(
        icon = Icons.Default.ConnectedTv,
        iconShape = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf) },
        title = stringResource(R.string.link_tv_confirm_title),
        onBackClick = onBack,
        contentPadding = contentPadding,
        message = {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLargeEmphasized,
                textAlign = TextAlign.Center
            )
            Text(
                text = LinkCode.format(step.request.code),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            val warning = stringResource(R.string.link_tv_confirm_message, email)
            Text(
                text = buildAnnotatedString {
                    val at = warning.indexOf(email)
                    if (at < 0) {
                        append(warning)
                    } else {
                        append(warning.substring(0, at))
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(email) }
                        append(warning.substring(at + email.length))
                    }
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    ) {
        uiState.error?.let { ErrorText(linkTvErrorText(it), Modifier.fillMaxWidth().padding(bottom = 12.dp)) }
        SignInButton(
            text = stringResource(R.string.link_tv_link),
            enabled = !uiState.isBusy,
            isLoading = uiState.isBusy,
            onClick = onLink
        )
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onDeny,
            enabled = !uiState.isBusy,
            shapes = ButtonDefaults.shapes(
                shape = RoundedCornerShape(12.dp),
                pressedShape = RoundedCornerShape(8.dp)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ButtonDefaults.MediumContainerHeight)
        ) {
            Text(stringResource(R.string.link_tv_deny), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Finished(
    icon: ImageVector,
    title: String,
    message: String,
    onClose: () -> Unit,
    contentPadding: PaddingValues
) {
    SignInScaffold(
        icon = icon,
        iconShape = remember { Morph(MaterialShapes.Clover4Leaf, MaterialShapes.Sunny) },
        title = title,
        onBackClick = onClose,
        contentPadding = contentPadding,
        message = { Message(message) }
    ) {
        SignInButton(
            text = stringResource(R.string.link_tv_done),
            enabled = true,
            isLoading = false,
            onClick = onClose
        )
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun deviceName(name: String): String =
    name.ifBlank { stringResource(R.string.link_tv_unnamed_device) }

@Composable
private fun linkTvErrorText(error: LinkTvError): String = when (error) {
    LinkTvError.InvalidCode -> stringResource(R.string.link_tv_invalid_code)
    is LinkTvError.Cloud -> cloudErrorText(error.error)
}

private const val CODE_PLACEHOLDER = "XXXX-XXXX"
