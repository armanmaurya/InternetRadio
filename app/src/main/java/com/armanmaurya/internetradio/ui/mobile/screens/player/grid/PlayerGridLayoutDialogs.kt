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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BuiltinPresetUiItem(
    val entityId: String,
    val presetId: String,
    val title: String,
    val description: String,
    val isPersisted: Boolean
)

class PlayerLayoutUiController<T : Enum<T>>(
    val savedLayouts: List<SavedPlayerLayout<T>>,
    val activeLayoutId: String?,
    val onSelectLayout: (String?) -> Unit,
    val onSaveLayoutAs: (String) -> Unit,
    val onRenameLayout: (String, String) -> Unit,
    val onDuplicateLayout: (String, String) -> Unit,
    val onDeleteLayout: (String) -> Unit,
    val onExportCurrentLayout: () -> Unit,
    val onExportAllLayouts: () -> Unit,
    val onExportSavedLayout: (String) -> Unit,
    val onImportLayouts: () -> Unit,
    val builtinPresets: List<BuiltinPresetUiItem> = emptyList(),
    val onSelectPreset: ((presetId: String, title: String, restoreOriginal: Boolean) -> Unit)? = null
)

private enum class PendingExportMode {
    CURRENT,
    ALL,
    SPECIFIC
}

@Composable
fun <T : Enum<T>> rememberPlayerLayoutUiController(
    layoutManager: PlayerLayoutManager<T>?,
    orientation: PlayerOrientation,
    gridSpec: GridSpec,
    activeLayout: PlayerGridLayout<T>
): PlayerLayoutUiController<T>? {
    if (layoutManager == null) return null

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedByOrientation by layoutManager.savedLayoutsByOrientation.collectAsStateWithLifecycle()
    val activeIdsByOrientation by layoutManager.activeLayoutIds.collectAsStateWithLifecycle()

    val savedLayouts = savedByOrientation[orientation].orEmpty()
    val activeLayoutId = activeIdsByOrientation[orientation]
    val defaultNameLabel = stringResource(R.string.player_grid_layout_default)
    val exportSuccessMsg = stringResource(R.string.player_grid_export_success)
    val exportFailedMsg = stringResource(R.string.player_grid_export_failed)
    val importFailedMsg = stringResource(R.string.player_grid_import_failed)

    var pendingExportMode by remember { mutableStateOf(PendingExportMode.CURRENT) }
    var pendingSpecificId by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                val json = when (pendingExportMode) {
                    PendingExportMode.ALL -> layoutManager.exportAllLayoutsJson()
                    PendingExportMode.SPECIFIC -> {
                        val id = pendingSpecificId
                        val item = savedLayouts.firstOrNull { it.id == id }
                        layoutManager.exportLayoutJson(
                            orientation = orientation,
                            activeName = item?.name ?: defaultNameLabel,
                            activeLayout = item?.layout ?: activeLayout,
                            layoutId = id
                        )
                    }
                    PendingExportMode.CURRENT -> {
                        val activeName = savedLayouts.firstOrNull { it.id == activeLayoutId }?.name
                            ?: defaultNameLabel
                        layoutManager.exportLayoutJson(
                            orientation = orientation,
                            activeName = activeName,
                            activeLayout = activeLayout,
                            layoutId = activeLayoutId
                        )
                    }
                }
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

    val builtinPresetItems = layoutManager.builtinPresets.map { preset ->
        val entityId = layoutManager.presetEntityId(orientation, preset.id)
        BuiltinPresetUiItem(
            entityId = entityId,
            presetId = preset.id,
            title = stringResource(preset.titleRes),
            description = stringResource(preset.descriptionRes),
            isPersisted = savedLayouts.any { it.id == entityId }
        )
    }

    return remember(
        layoutManager,
        orientation,
        gridSpec,
        activeLayout,
        savedLayouts,
        activeLayoutId,
        builtinPresetItems
    ) {
        PlayerLayoutUiController(
            savedLayouts = savedLayouts,
            activeLayoutId = activeLayoutId,
            onSelectLayout = { id -> layoutManager.selectLayout(orientation, id) },
            onSaveLayoutAs = { name -> layoutManager.saveLayoutAs(orientation, name, activeLayout, gridSpec) },
            onRenameLayout = { id, name -> layoutManager.renameLayout(id, name) },
            onDuplicateLayout = { id, copyName -> layoutManager.duplicateLayout(id, copyName) },
            onDeleteLayout = { id -> layoutManager.deleteLayout(id) },
            onExportCurrentLayout = {
                pendingExportMode = PendingExportMode.CURRENT
                pendingSpecificId = null
                val rawName = savedLayouts.firstOrNull { it.id == activeLayoutId }?.name ?: "default"
                val safeName = rawName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "layout" }
                exportLauncher.launch("player_layout_$safeName.json")
            },
            onExportAllLayouts = {
                pendingExportMode = PendingExportMode.ALL
                pendingSpecificId = null
                exportLauncher.launch("internetradio_player_layouts.json")
            },
            onExportSavedLayout = { id ->
                pendingExportMode = PendingExportMode.SPECIFIC
                pendingSpecificId = id
                val rawName = savedLayouts.firstOrNull { it.id == id }?.name ?: "layout"
                val safeName = rawName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "layout" }
                exportLauncher.launch("player_layout_$safeName.json")
            },
            onImportLayouts = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            builtinPresets = builtinPresetItems,
            onSelectPreset = { presetId, title, restoreOriginal ->
                val targetPreset = layoutManager.builtinPresets.firstOrNull { it.id == presetId }
                if (targetPreset != null) {
                    layoutManager.applyPreset(
                        orientation = orientation,
                        preset = targetPreset,
                        name = title,
                        spec = gridSpec,
                        restoreOriginal = restoreOriginal
                    )
                }
            }
        )
    }
}

@Composable
internal fun <T> SavedLayoutsBottomSheet(
    savedLayouts: List<SavedPlayerLayout<T>>,
    activeLayoutId: String?,
    onDismiss: () -> Unit,
    onSelectLayout: (String?) -> Unit,
    onSaveCurrentAs: (String) -> Unit,
    onRenameLayout: (String, String) -> Unit,
    onDuplicateLayout: (String, String) -> Unit,
    onDeleteLayout: (String) -> Unit,
    onExportSavedLayout: ((String) -> Unit)?,
    onExportAllLayouts: (() -> Unit)?,
    onImportLayouts: (() -> Unit)?,
    builtinPresets: List<BuiltinPresetUiItem> = emptyList(),
    onSelectPreset: ((presetId: String, title: String, restoreOriginal: Boolean) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var renamingTarget by remember { mutableStateOf<SavedPlayerLayout<T>?>(null) }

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
                FilledTonalButton(
                    onClick = { showSaveAsDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.player_grid_save_as))
                }
            }

            val customSavedLayouts = remember(savedLayouts) {
                savedLayouts.filterNot { PlayerGridPresets.isPresetId(it.id) }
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
                        showRestore = false,
                        onSelect = {
                            onSelectLayout(null)
                            onDismiss()
                        },
                        onRestore = {}
                    )
                }

                items(builtinPresets, key = { "preset_${it.presetId}" }) { preset ->
                    BuiltinLayoutOptionCard(
                        title = preset.title,
                        description = preset.description,
                        isSelected = activeLayoutId == preset.entityId,
                        showRestore = preset.isPersisted,
                        onSelect = {
                            onSelectPreset?.invoke(preset.presetId, preset.title, false)
                            onDismiss()
                        },
                        onRestore = {
                            onSelectPreset?.invoke(preset.presetId, preset.title, true)
                            onDismiss()
                        }
                    )
                }

                if (customSavedLayouts.isNotEmpty()) {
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

                items(customSavedLayouts, key = { it.id }) { item ->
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
                                        item.layout.pageCount,
                                        item.layout.items.size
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
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.player_grid_rename)) },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            renamingTarget = item
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.player_grid_duplicate)) },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onDuplicateLayout(item.id, copyLabel)
                                        }
                                    )
                                    if (onExportSavedLayout != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.player_grid_export_short)) },
                                            leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onDismiss()
                                                onExportSavedLayout(item.id)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(R.string.player_grid_delete),
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onDeleteLayout(item.id)
                                        }
                                    )
                                }
                            }
                        }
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

    if (showSaveAsDialog) {
        LayoutNameDialog(
            title = stringResource(R.string.player_grid_save_layout_title),
            initialName = stringResource(R.string.player_grid_custom_default_name),
            onDismiss = { showSaveAsDialog = false },
            onConfirm = { name ->
                showSaveAsDialog = false
                onSaveCurrentAs(name)
            }
        )
    }

    val renameItem = renamingTarget
    if (renameItem != null) {
        LayoutNameDialog(
            title = stringResource(R.string.player_grid_rename_layout_title),
            initialName = renameItem.name,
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
    showRestore: Boolean,
    onSelect: () -> Unit,
    onRestore: () -> Unit
) {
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
                .padding(start = 16.dp, end = if (showRestore) 6.dp else 16.dp, top = 12.dp, bottom = 12.dp),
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
            if (showRestore) {
                IconButton(onClick = onRestore) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = stringResource(R.string.player_grid_restore_preset),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = if (showRestore) 6.dp else 0.dp)
                )
            }
        }
    }
}

@Composable
private fun LayoutNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.player_grid_layout_name_hint)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim()) }
            ) {
                Text(stringResource(R.string.player_grid_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
