package com.armanmaurya.internetradio.ui.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * One choice in a [ConfirmSheet], with an optional [explanation] under its button. With
 * [closesSheet] false the sheet stays while the action runs, for example to open a file picker.
 */
class SheetAction(
    val label: String,
    val style: Style,
    val explanation: String? = null,
    val closesSheet: Boolean = true,
    val onClick: () -> Unit
) {
    enum class Style { DESTRUCTIVE, PRIMARY, TONAL, TEXT }
}

/**
 * A bottom sheet that asks before an action: an icon in an expressive shape, a title, a
 * message, and stacked full-width medium buttons. The sheet slides away, reports [onDismiss],
 * then runs the chosen action. With a destructive action, the icon takes the error colors.
 * While [busy], every button is disabled and the sheet can't be closed; [error] shows above
 * the buttons, for an action that failed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConfirmSheet(
    icon: ImageVector,
    title: String,
    message: String,
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    error: String? = null
) {
    val isBusy by rememberUpdatedState(busy)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !isBusy || it != SheetValue.Hidden }
    )
    val scope = rememberCoroutineScope()
    val destructive = actions.any { it.style == SheetAction.Style.DESTRUCTIVE }
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(if (destructive) colors.errorContainer else colors.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (destructive) colors.onErrorContainer else colors.onSecondaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Spacer(Modifier.height(24.dp))
            val height = ButtonDefaults.MediumContainerHeight
            val modifier = Modifier.fillMaxWidth().heightIn(min = height)
            val padding = ButtonDefaults.contentPaddingFor(height)
            val shapes = ButtonDefaults.shapesFor(height)
            val textStyle = ButtonDefaults.textStyleFor(height)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (action in actions) {
                    val onClick: () -> Unit = if (!action.closesSheet) action.onClick else {
                        {
                            scope.launch { sheetState.hide() }.invokeOnCompletion {
                                onDismiss()
                                action.onClick()
                            }
                        }
                    }
                    val label: @Composable () -> Unit = { Text(action.label, style = textStyle) }
                    when (action.style) {
                        SheetAction.Style.DESTRUCTIVE -> Button(
                            onClick = onClick,
                            modifier = modifier,
                            enabled = !busy,
                            shapes = shapes,
                            contentPadding = padding,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.error,
                                contentColor = colors.onError
                            )
                        ) { label() }
                        SheetAction.Style.PRIMARY ->
                            Button(onClick = onClick, modifier = modifier, enabled = !busy, shapes = shapes, contentPadding = padding) { label() }
                        SheetAction.Style.TONAL ->
                            FilledTonalButton(onClick = onClick, modifier = modifier, enabled = !busy, shapes = shapes, contentPadding = padding) { label() }
                        SheetAction.Style.TEXT ->
                            TextButton(onClick = onClick, modifier = modifier, enabled = !busy, shapes = shapes, contentPadding = padding) { label() }
                    }
                    action.explanation?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
