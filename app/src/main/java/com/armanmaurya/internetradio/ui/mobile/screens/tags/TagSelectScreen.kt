package com.armanmaurya.internetradio.ui.mobile.screens.tags

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.components.ConfirmSheet
import com.armanmaurya.internetradio.ui.mobile.components.MultiPickerRow
import com.armanmaurya.internetradio.ui.mobile.components.PickerError
import com.armanmaurya.internetradio.ui.mobile.components.PickerList
import com.armanmaurya.internetradio.ui.mobile.components.PickerLoading
import com.armanmaurya.internetradio.ui.mobile.components.PickerScaffold
import com.armanmaurya.internetradio.ui.mobile.components.SheetAction
import com.armanmaurya.internetradio.ui.shared.viewmodels.TagSelectViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TagSelectScreen(
    initialTags: Set<String>,
    onTagsSelected: (Set<String>) -> Unit,
    onBackClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: TagSelectViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTags = uiState.selectedTags
    var askToDiscard by remember { mutableStateOf(false) }
    val onBack = { if (selectedTags != initialTags) askToDiscard = true else onBackClick() }

    LaunchedEffect(Unit) { viewModel.setInitialTags(initialTags) }
    // PickerScaffold's own handler comes later, so an open search closes first.
    BackHandler(onBack = onBack)

    if (askToDiscard) {
        ConfirmSheet(
            icon = Icons.Default.ClearAll,
            title = stringResource(R.string.select_tags_discard_changes),
            message = stringResource(R.string.select_tags_discard_changes_message),
            actions = listOf(
                SheetAction(stringResource(R.string.general_discard), SheetAction.Style.DESTRUCTIVE, onClick = onBackClick),
                SheetAction(stringResource(R.string.general_cancel), SheetAction.Style.TEXT, onClick = { askToDiscard = false })
            ),
            onDismiss = { askToDiscard = false }
        )
    }

    val query = uiState.searchQuery
    val tags = remember(uiState.tags, query) {
        if (query.isBlank()) uiState.tags else uiState.tags.filter { it.name.contains(query, ignoreCase = true) }
    }

    PickerScaffold(
        title = stringResource(R.string.select_tags_title),
        searchPlaceholder = stringResource(R.string.select_tags_search),
        searchQuery = query,
        isSearchActive = uiState.isSearchActive,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onToggleSearch = viewModel::toggleSearch,
        onBackClick = onBack,
        actions = {
            if (selectedTags.isNotEmpty()) {
                IconButton(onClick = viewModel::clearSelectedTags, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Default.ClearAll, contentDescription = stringResource(R.string.select_tags_cd_clear_all))
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onTagsSelected(selectedTags) },
                modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding())
            ) {
                Icon(Icons.Default.Done, contentDescription = stringResource(R.string.select_tags_cd_apply))
            }
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
            AnimatedVisibility(
                visible = selectedTags.isNotEmpty(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                SelectedTags(selectedTags.toList(), onRemove = viewModel::toggleTagSelection)
            }
            Box(Modifier.weight(1f)) {
                when {
                    uiState.isLoading -> PickerLoading()
                    uiState.error != null -> PickerError(uiState.error)
                    else -> PickerList(
                        innerPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding()),
                        contentPadding = contentPadding,
                        extraBottom = 72.dp
                    ) {
                        itemsIndexed(tags, key = { _, tag -> tag.name }) { index, tag ->
                            MultiPickerRow(
                                title = tag.name,
                                checked = tag.name in selectedTags,
                                index = index,
                                count = tags.size,
                                onCheckedChange = { viewModel.toggleTagSelection(tag.name) },
                                modifier = Modifier.animateItem(),
                                supporting = stringResource(R.string.general_station_count_msg, tag.stationCount)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The picked tags as chips; tapping one removes it. Scrolls to the newest. */
@Composable
private fun SelectedTags(tags: List<String>, onRemove: (String) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(tags.size) {
        if (tags.isNotEmpty()) state.animateScrollToItem(tags.size - 1)
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tags, key = { it }) { tag ->
            InputChip(
                selected = true,
                onClick = { onRemove(tag) },
                label = { Text(tag) },
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.select_tags_cd_remove_tag),
                        modifier = Modifier.size(InputChipDefaults.IconSize)
                    )
                },
                modifier = Modifier.animateItem()
            )
        }
    }
}
