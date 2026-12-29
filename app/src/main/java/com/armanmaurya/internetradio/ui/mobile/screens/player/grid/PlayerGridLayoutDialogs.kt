@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.PlayerLayoutNames
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BuiltinPresetUiItem(
    val entityId: String,
    val presetId: String,
    val title: String,
    val description: String
)

class PlayerLayoutUiController<T : Enum<T>>(
    val savedLayouts: List<SavedPlayerLayout<T>>,
    val activeLayoutId: String?,
    val onSelectLayout: (String?) -> Unit,
    val onRenameLayout: (String, String) -> Unit,
    /** Takes the layout's id, null being Default, and the name of the copy. */
    val onDuplicateLayout: (String?, String) -> Unit,
    val onCreateLayout: (String) -> Unit,
    val onDeleteLayout: (String) -> Unit,
    val onExportAllLayouts: () -> Unit,
    val onExportSavedLayout: (String) -> Unit,
    val onImportLayouts: () -> Unit,
    val builtinPresets: List<BuiltinPresetUiItem> = emptyList()
)

@Composable
fun <T : Enum<T>> rememberPlayerLayoutUiController(
    layoutManager: PlayerLayoutManager<T>?,
    orientation: PlayerOrientation,
    gridSpec: GridSpec
): PlayerLayoutUiController<T>? {
    if (layoutManager == null) return null

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layouts by layoutManager.layouts.collectAsStateWithLifecycle()
    val exportSuccessMsg = stringResource(R.string.player_grid_export_success)
    val exportFailedMsg = stringResource(R.string.player_grid_export_failed)
    val importFailedMsg = stringResource(R.string.player_grid_import_failed)

    // The layout to export, or null for all of them
    var pendingExportId by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                val json = layoutManager.exportLayoutsJson(pendingExportId)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                        writer.write(json)
                    } ?: error("Cannot open output stream")
                }
            }.isSuccess
            Toast.makeText(
                context,
                if (ok) exportSuccessMsg else exportFailedMsg,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot read file")
                }
                layoutManager.importLayoutsJson(json).getOrThrow()
            }
            val msg = result.fold(
                onSuccess = { summary ->
                    context.getString(R.string.player_grid_import_success, summary.totalProcessed)
                },
                onFailure = { importFailedMsg }
            )
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val builtinPresetItems = layoutManager.builtins.presets.map { preset ->
        BuiltinPresetUiItem(
            entityId = layoutManager.builtins.entityId(preset),
            presetId = preset.id,
            title = stringResource(preset.titleRes),
            description = stringResource(preset.descriptionRes)
        )
    }

    return remember(layoutManager, layouts, builtinPresetItems, orientation, gridSpec) {
        PlayerLayoutUiController(
            savedLayouts = layouts.saved,
            activeLayoutId = layouts.selectedId,
            onSelectLayout = layoutManager::selectLayout,
            onRenameLayout = layoutManager::renameLayout,
            onDuplicateLayout = { id, name -> layoutManager.duplicateLayout(id, name, orientation, gridSpec) },
            onCreateLayout = { name -> layoutManager.createBlankLayout(name, orientation, gridSpec) },
            onDeleteLayout = layoutManager::deleteLayout,
            onExportAllLayouts = {
                pendingExportId = null
                exportLauncher.launch("internetradio_player_layouts.json")
            },
            onExportSavedLayout = { id ->
                pendingExportId = id
                val rawName = layouts.saved.firstOrNull { it.id == id }?.name ?: "layout"
                val safeName = rawName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "layout" }
                exportLauncher.launch("player_layout_$safeName.json")
            },
            onImportLayouts = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            builtinPresets = builtinPresetItems
        )
    }
}

@Composable
internal fun <T> SavedLayoutsBottomSheet(
    savedLayouts: List<SavedPlayerLayout<T>>,
    activeLayoutId: String?,
    onDismiss: () -> Unit,
    onSelectLayout: (String?) -> Unit,
    onRenameLayout: (String, String) -> Unit,
    onDuplicateLayout: (String?, String) -> Unit,
    onCreateLayout: (String) -> Unit,
    onDeleteLayout: (String) -> Unit,
    onExportSavedLayout: ((String) -> Unit)?,
    onExportAllLayouts: (() -> Unit)?,
    onImportLayouts: (() -> Unit)?,
    builtinPresets: List<BuiltinPresetUiItem> = emptyList()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val orientation = LocalWindowInfo.current.containerDpSize
        .let { PlayerGridDefaults.orientationFor(it.width, it.height) }
    var renamingTarget by remember { mutableStateOf<SavedPlayerLayout<T>?>(null) }
    var creatingLayout by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_grid_saved_layouts),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (onImportLayouts != null) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onImportLayouts()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.player_grid_import_short))
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (builtinPresets.isNotEmpty()) {
                    item(key = "header_builtin") {
                        Text(
                            text = stringResource(R.string.player_grid_builtin_layouts),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                }

                item(key = "builtin_default") {
                    BuiltinLayoutOptionCard(
                        title = stringResource(R.string.player_grid_layout_default),
                        description = stringResource(R.string.player_grid_layout_default_desc),
                        isSelected = activeLayoutId == null,
                        onSelect = {
                            onSelectLayout(null)
                            onDismiss()
                        },
                        onDuplicate = { copyName -> onDuplicateLayout(null, copyName) }
                    )
                }

                items(builtinPresets, key = { "preset_${it.presetId}" }) { preset ->
                    BuiltinLayoutOptionCard(
                        title = preset.title,
                        description = preset.description,
                        isSelected = activeLayoutId == preset.entityId,
                        onSelect = {
                            onSelectLayout(preset.entityId)
                            onDismiss()
                        },
                        onDuplicate = { copyName -> onDuplicateLayout(preset.entityId, copyName) }
                    )
                }

                if (savedLayouts.isNotEmpty()) {
                    item(key = "header_custom") {
                        Text(
                            text = stringResource(R.string.player_grid_saved_custom_layouts),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                }

                items(savedLayouts, key = { it.id }) { item ->
                    val isSelected = item.id == activeLayoutId
                    var menuExpanded by remember(item.id) { mutableStateOf(false) }
                    val copyLabel = stringResource(R.string.player_grid_copy_suffix, item.name)

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectLayout(item.id)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                )
                                Text(
                                    text = stringResource(
                                        R.string.player_grid_layout_summary,
                                        item.layoutFor(orientation).pageCount,
                                        item.layoutFor(orientation).items.size
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = null
                                    )
                                }
                                com.armanmaurya.internetradio.ui.mobile.components.ExpressiveMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                    groups = listOf(
                                        listOfNotNull(
                                            com.armanmaurya.internetradio.ui.mobile.components.menuEntry(stringResource(R.string.player_grid_rename), Icons.Default.Edit, onClick = { renamingTarget = item }),
                                            com.armanmaurya.internetradio.ui.mobile.components.menuEntry(stringResource(R.string.player_grid_duplicate), Icons.Default.ContentCopy, onClick = { onDuplicateLayout(item.id, copyLabel) }),
                                            onExportSavedLayout?.let { export ->
                                                com.armanmaurya.internetradio.ui.mobile.components.menuEntry(stringResource(R.string.player_grid_export_short), Icons.Default.FileUpload, onClick = {
                                                    onDismiss()
                                                    export(item.id)
                                                })
                                            }
                                        ),
                                        listOf(
                                            com.armanmaurya.internetradio.ui.mobile.components.menuEntry(
                                                label = stringResource(R.string.player_grid_delete),
                                                icon = Icons.Default.DeleteOutline,
                                                destructive = true,
                                                onClick = { onDeleteLayout(item.id) }
                                            )
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                item(key = "new_layout") {
                    FilledTonalButton(
                        onClick = { creatingLayout = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.player_grid_new_layout))
                    }
                }

                if (savedLayouts.isNotEmpty() && onExportAllLayouts != null) {
                    item(key = "export_all_footer") {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onExportAllLayouts()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.player_grid_export_all))
                        }
                    }
                }
            }
        }
    }

    val builtinNames = builtinPresets.map { it.title } + stringResource(R.string.player_grid_layout_default)
    if (creatingLayout) {
        val otherNames = savedLayouts.map { it.name } + builtinNames
        LayoutNameDialog(
            title = stringResource(R.string.player_grid_new_layout),
            initialName = remember { PlayerLayoutNames.unique(PlayerLayoutNames.CUSTOM, otherNames) },
            confirmLabel = stringResource(R.string.player_grid_create),
            isTaken = { PlayerLayoutNames.isTaken(it, otherNames) },
            onDismiss = { creatingLayout = false },
            onConfirm = { name ->
                creatingLayout = false
                onCreateLayout(name)
                onDismiss()
            }
        )
    }

    val renameItem = renamingTarget
    if (renameItem != null) {
        val otherNames = savedLayouts.filter { it.id != renameItem.id }.map { it.name } + builtinNames
        LayoutNameDialog(
            title = stringResource(R.string.player_grid_rename_layout_title),
            initialName = renameItem.name,
            confirmLabel = stringResource(R.string.player_grid_done),
            isTaken = { PlayerLayoutNames.isTaken(it, otherNames) },
            onDismiss = { renamingTarget = null },
            onConfirm = { newName ->
                renamingTarget = null
                onRenameLayout(renameItem.id, newName)
            }
        )
    }
}

@Composable
private fun BuiltinLayoutOptionCard(
    title: String,
    description: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDuplicate: (copyName: String) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val copyName = stringResource(R.string.player_grid_copy_suffix, title)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("builtin_layout_menu_$title")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null
                    )
                }
                com.armanmaurya.internetradio.ui.mobile.components.ExpressiveMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    groups = listOf(
                        listOf(
                            com.armanmaurya.internetradio.ui.mobile.components.menuEntry(
                                stringResource(R.string.player_grid_duplicate),
                                Icons.Default.ContentCopy,
                                onClick = { onDuplicate(copyName) }
                            )
                        )
                    )
                )
            }
        }
    }
}

@Composable
private fun LayoutNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    isTaken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val taken = isTaken(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.player_grid_layout_name_hint)) },
                isError = taken,
                supportingText = if (taken) {
                    { Text(stringResource(R.string.player_grid_layout_name_taken)) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !taken,
                onClick = { onConfirm(name.trim()) }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
