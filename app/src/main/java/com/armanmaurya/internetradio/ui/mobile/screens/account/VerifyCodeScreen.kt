@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.shared.viewmodels.SIGN_IN_CODE_LENGTH
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInUiState

/** One-time code step. */
@Composable
fun VerifyCodeScreen(
    uiState: SignInUiState,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    /** Goes back to the email step; also used by "Change email". */
    onBackClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues()
) {
    val buttonShapes = ButtonDefaults.shapes(
        shape = RoundedCornerShape(12.dp),
        pressedShape = RoundedCornerShape(8.dp)
    )
    SignInScaffold(
        title = stringResource(R.string.account_code_title),
        message = stringResource(R.string.account_code_message, uiState.email.trim()),
        onBackClick = onBackClick,
        contentPadding = contentPadding
    ) {
        CodeField(
            code = uiState.code,
            isError = uiState.isCodeWrong,
            onCodeChange = onCodeChange,
            onDone = onVerify
        )
        if (uiState.isCodeWrong) {
            Text(
                text = stringResource(R.string.account_code_wrong),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Spacer(Modifier.height(24.dp))
        SignInButton(
            text = stringResource(R.string.account_verify),
            enabled = uiState.canVerify,
            isLoading = uiState.isVerifying,
            onClick = onVerify
        )
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onResend,
            enabled = uiState.canResend,
            shapes = buttonShapes,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (uiState.resendSeconds > 0) {
                    stringResource(R.string.account_resend_in, uiState.resendSeconds)
                } else {
                    stringResource(R.string.account_resend)
                }
            )
        }
        TextButton(
            onClick = onBackClick,
            shapes = buttonShapes,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.account_change_email))
        }
    }
}

/** A single text field drawn as one box per digit, so typing, deleting and pasting just work. */
@Composable
private fun CodeField(
    code: String,
    isError: Boolean,
    onCodeChange: (String) -> Unit,
    onDone: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.account_code_title)
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    BasicTextField(
        // The caret is pinned to the end: the real text is invisible, so it can't be placed by eye.
        value = TextFieldValue(code, selection = TextRange(code.length)),
        onValueChange = { onCodeChange(it.text) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused = it.isFocused }
            .semantics { contentDescription = label },
        decorationBox = { innerTextField ->
            Box {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {}
                ) {
                    repeat(SIGN_IN_CODE_LENGTH) { index ->
                        DigitBox(
                            digit = code.getOrNull(index),
                            isActive = isFocused && index == code.length,
                            isError = isError,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Box(Modifier.matchParentSize().alpha(0f)) { innerTextField() }
            }
        }
    )
}

@Composable
private fun DigitBox(
    digit: Char?,
    isActive: Boolean,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        else -> null
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = borderColor?.let { BorderStroke(2.dp, it) },
        modifier = modifier.height(60.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = digit?.toString().orEmpty(),
                style = MaterialTheme.typography.headlineSmallEmphasized
            )
        }
    }
}
