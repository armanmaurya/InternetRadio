@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.graphics.shapes.Morph
import com.armanmaurya.internetradio.BuildConfig
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.ui.shared.viewmodels.SignInError

/** Shared frame of the sign-in steps: back button, large icon, title, [message], then [content]. */
@Composable
internal fun SignInScaffold(
    icon: ImageVector,
    iconShape: Morph,
    title: String,
    onBackClick: () -> Unit,
    contentPadding: PaddingValues,
    message: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val bottomPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding())
    Scaffold(
        modifier = Modifier
            .padding(bottomPadding)
            .consumeWindowInsets(bottomPadding)
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBackClick, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Keeps the form readable on tablets.
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                StepIcon(icon, iconShape)
                Spacer(Modifier.height(24.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(8.dp))
                message()
                Spacer(Modifier.height(24.dp))
                content()
            }
        }
    }
}

/** The step's icon, on a shape that morphs into place as the step opens. */
@Composable
private fun StepIcon(icon: ImageVector, shape: Morph) {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(shape) { progress.animateTo(1f, spec) }

    val color = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(112.dp)
            .drawWithCache {
                val path = Path()
                onDrawBehind {
                    shape.toPath(progress.value, path)
                    scale(size.width, size.height, pivot = Offset.Zero) { drawPath(path, color) }
                }
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(48.dp)
        )
    }
}

/** What to tell the user about [error]. */
@Composable
internal fun signInErrorText(error: SignInError): String = when (error) {
    SignInError.InvalidEmail -> stringResource(R.string.account_error_invalid_email)
    SignInError.WrongCode -> stringResource(R.string.account_code_wrong)
    is SignInError.Cloud -> cloudErrorText(error.error)
}

@Composable
internal fun cloudErrorText(error: CloudError): String = when (error) {
    CloudError.Offline -> stringResource(R.string.cloud_error_offline)
    is CloudError.TooManyRequests ->
        stringResource(R.string.cloud_error_too_many, DateUtils.formatElapsedTime(error.retryAfterSeconds.toLong()))
    CloudError.LoginExpired -> stringResource(R.string.cloud_error_login_expired)
    CloudError.Server -> stringResource(R.string.cloud_error_server)
}

@Composable
internal fun ErrorText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = textAlign,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** Opens the privacy policy of the account's server in the browser. */
@Composable
internal fun PrivacyPolicyButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cannotOpen = stringResource(R.string.error_cannot_open_website)
    TextButton(
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, "${BuildConfig.CLOUD_URL}/privacy".toUri()))
            } catch (_: Exception) {
                Toast.makeText(context, cannotOpen, Toast.LENGTH_SHORT).show()
            }
        },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier
    ) {
        Text(stringResource(R.string.account_privacy_policy))
    }
}

/** Full-width main action, which shows a loading indicator in place of its label while busy. */
@Composable
internal fun SignInButton(
    text: String,
    enabled: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val loadingLabel = stringResource(R.string.account_loading)
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(
            shape = RoundedCornerShape(12.dp),
            pressedShape = RoundedCornerShape(8.dp)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ButtonDefaults.MediumContainerHeight)
    ) {
        if (isLoading) {
            LoadingIndicator(
                color = LocalContentColor.current,
                modifier = Modifier
                    .size(32.dp)
                    .semantics { contentDescription = loadingLabel }
            )
        } else {
            Text(text = text, style = MaterialTheme.typography.titleMedium)
        }
    }
}
