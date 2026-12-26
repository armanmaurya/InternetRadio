@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.shared.viewmodels.SIGN_IN_CODE_LENGTH
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInError
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInUiState

/** One-time code step. The code is checked as soon as it is complete, so there is no button for it. */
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
    SignInScaffold(
        icon = Icons.Default.MarkEmailRead,
        iconShape = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf) },
        title = stringResource(R.string.account_check_email),
        onBackClick = onBackClick,
        contentPadding = contentPadding,
        message = {
            Text(
                text = stringResource(R.string.account_code_message),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = uiState.email.trim(),
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                IconButton(onClick = onBackClick, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.account_change_email),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    ) {
        CodeField(
            code = uiState.code,
            isError = uiState.error == SignInError.WrongCode,
            onCodeChange = onCodeChange,
            onDone = onVerify
        )
        uiState.error?.let {
            ErrorText(signInErrorText(it), Modifier.fillMaxWidth().padding(top = 12.dp), TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        when {
            uiState.isVerifying || uiState.isSending -> {
                val loadingLabel = stringResource(R.string.account_loading)
                LoadingIndicator(Modifier.size(48.dp).semantics { contentDescription = loadingLabel })
            }
            // Only a connection problem leaves a complete code behind
            uiState.error is SignInError.Cloud && uiState.canVerify -> SignInButton(
                text = stringResource(R.string.account_try_again),
                enabled = true,
                isLoading = false,
                onClick = onVerify
            )
            else -> TextButton(
                onClick = onResend,
                enabled = uiState.canResend,
                shapes = ButtonDefaults.shapes(
                    shape = RoundedCornerShape(12.dp),
                    pressedShape = RoundedCornerShape(8.dp)
                )
            ) {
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

    val shake = remember { Animatable(0f) }
    LaunchedEffect(isError) {
        if (isError) {
            shake.animateTo(0f, keyframes {
                durationMillis = 400
                -10f at 50
                10f at 130
                -6f at 210
                6f at 290
            })
        }
    }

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
                        .graphicsLayer { translationX = shake.value.dp.toPx() }
                        .clearAndSetSemantics {}
                ) {
                    repeat(SIGN_IN_CODE_LENGTH) { index ->
                        // Two groups are easier to read than one long row
                        if (index == SIGN_IN_CODE_LENGTH / 2) Spacer(Modifier.width(8.dp))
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
            val popIn = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            AnimatedContent(
                targetState = digit,
                transitionSpec = { scaleIn(popIn, initialScale = 0.4f) + fadeIn() togetherWith fadeOut() },
                label = "digit"
            ) {
                Text(
                    text = it?.toString().orEmpty(),
                    style = MaterialTheme.typography.headlineSmallEmphasized
                )
            }
        }
    }
}
