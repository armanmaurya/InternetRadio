@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.shared.viewmodels.DeleteAccountUiState

private enum class AccountDialog { SignOut, Delete }

/** The signed-in account, with sign out and account deletion. */
@Composable
fun AccountScreen(
    email: String,
    deleteState: DeleteAccountUiState,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDeleteErrorShown: () -> Unit,
    onBackClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues()
) {
    var dialog by rememberSaveable { mutableStateOf<AccountDialog?>(null) }

    Scaffold(
        modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_title)) },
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
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Keeps the rows readable on tablets.
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(96.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(48.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = email,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.account_signed_in),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(32.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AccountRow(
                        title = stringResource(R.string.account_sign_out),
                        subtitle = stringResource(R.string.account_sign_out_message),
                        icon = Icons.AutoMirrored.Filled.Logout,
                        shape = RoundedCornerShape(24.dp, 24.dp, 4.dp, 4.dp),
                        onClick = { dialog = AccountDialog.SignOut }
                    )
                    AccountRow(
                        title = stringResource(R.string.account_delete),
                        icon = Icons.Default.DeleteForever,
                        shape = RoundedCornerShape(4.dp, 4.dp, 24.dp, 24.dp),
                        color = MaterialTheme.colorScheme.error,
                        onClick = { dialog = AccountDialog.Delete }
                    )
                }
            }
        }
    }

    when (dialog) {
        AccountDialog.SignOut -> SignOutDialog(
            email = email,
            onSignOut = {
                dialog = null
                onSignOut()
            },
            onDismiss = { dialog = null }
        )
        AccountDialog.Delete -> DeleteAccountDialog(
            email = email,
            state = deleteState,
            onDelete = onDeleteAccount,
            onDismiss = {
                dialog = null
                onDeleteErrorShown()
            }
        )
        null -> Unit
    }
}

@Composable
private fun AccountRow(
    title: String,
    icon: ImageVector,
    shape: Shape,
    onClick: () -> Unit,
    subtitle: String? = null,
    color: Color = Color.Unspecified
) {
    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = if (color == Color.Unspecified) colors
        else ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            headlineColor = color,
            leadingIconColor = color
        ),
        modifier = Modifier.clip(shape).clickable(onClick = onClick)
    )
}

@Composable
private fun SignOutDialog(email: String, onSignOut: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_sign_out_title)) },
        text = { Text(email) },
        confirmButton = {
            TextButton(onClick = onSignOut, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.account_sign_out))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.general_cancel))
            }
        }
    )
}

@Composable
private fun DeleteAccountDialog(
    email: String,
    state: DeleteAccountUiState,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!state.isDeleting) onDismiss() },
        title = { Text(stringResource(R.string.account_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_delete_message, email))
                state.error?.let { ErrorText(cloudErrorText(it)) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDelete,
                enabled = !state.isDeleting,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(if (state.isDeleting) R.string.account_deleting else R.string.account_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isDeleting, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.general_cancel))
            }
        }
    )
}
