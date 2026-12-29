@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.home.tabs.library


import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Sync
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.StationCard
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.StationListCard
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.ToggleChip
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.ui.mobile.components.ConfirmSheet
import com.armanmaurya.internetradio.ui.mobile.components.SheetAction
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.ui.mobile.screens.account.syncProblem
import com.armanmaurya.internetradio.ui.shared.viewmodels.LibrarySyncViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.LibraryViewModel
import com.armanmaurya.internetradio.domain.library.model.LibrarySortOption
import sh.calvin.reorderable.*


import com.armanmaurya.internetradio.domain.model.RecordingSession

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LibraryContent(
    onStationClick: (List<RadioStation>, Int, PlaybackSource) -> Unit,
    onEditStation: (String?) -> Unit,
    onExportStation: ((RadioStation) -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: LibraryViewModel = hiltViewModel(),
    syncViewModel: LibrarySyncViewModel = hiltViewModel(),
    playingStationUuid: String? = null,
    isPlaybackActive: Boolean = false,
    searchQuery: String = "",
    activeSessions: Map<String, RecordingSession> = emptyMap(),
    onToggleRecording: (RadioStation) -> Unit = {},
    onDragStateChange: (Boolean) -> Unit = {},
    onReviewSync: () -> Unit = {}
) {
    LaunchedEffect(searchQuery) {
        viewModel.onSearchQueryChange(searchQuery)
    }
    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val useFilter by viewModel.useFilter.collectAsStateWithLifecycle()
    val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val syncStatuses by syncViewModel.statuses.collectAsStateWithLifecycle()
    val syncOn by syncViewModel.syncOn.collectAsStateWithLifecycle()
    val syncing by syncViewModel.syncing.collectAsStateWithLifecycle()
    val conflicts by syncViewModel.conflicts.collectAsStateWithLifecycle()
    val snackbarHostState = androidx.compose.runtime.remember { SnackbarHostState() }
    val context = LocalContext.current
    val openReview by rememberUpdatedState(onReviewSync)
    LaunchedEffect(syncViewModel) {
        syncViewModel.syncResults.collect { result ->
            if (result == StationSyncResult.NeedsReview) openReview()
            syncProblem(result)?.let { snackbarHostState.showSnackbar(context.getString(it)) }
        }
    }
    val stationCount by syncViewModel.stationCount.collectAsStateWithLifecycle()
    var showRemoveAll by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showRemoveAll) {
        RemoveAllSheet(
            count = stationCount,
            syncOn = syncOn,
            onRemove = { everywhere ->
                showRemoveAll = false
                syncViewModel.removeAll(everywhere)
            },
            onDismiss = { showRemoveAll = false }
        )
    }
    var showSortMenu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var isDragLocked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }

    val isLoading = stations == null
    Crossfade(
        targetState = isLoading,
        label = "LibraryContentTransition",
        modifier = modifier.fillMaxSize()
    ) { loading ->
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
        } else {
            var currentStations by androidx.compose.runtime.remember(stations) { 
                androidx.compose.runtime.mutableStateOf(stations ?: emptyList()) 
            }
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            val showScrollToTop by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { gridState.firstVisibleItemIndex > 0 } }
            

            val coroutineScope = rememberCoroutineScope()
            val reorderableState = rememberReorderableLazyGridState(gridState) { from, to ->
                if (sortOption == LibrarySortOption.CUSTOM) {
                    currentStations = currentStations.toMutableList().apply {
                        val fromIndex = indexOfFirst { it.stationUuid == from.key }
                        val toIndex = indexOfFirst { it.stationUuid == to.key }
                        if (fromIndex != -1 && toIndex != -1) {
                            add(toIndex, removeAt(fromIndex))
                        }
                    }
                }
            }
            
            // Wait for drag completion to update database
            LaunchedEffect(reorderableState.isAnyItemDragging) {
                onDragStateChange(reorderableState.isAnyItemDragging)
                if (!reorderableState.isAnyItemDragging && sortOption == LibrarySortOption.CUSTOM) {
                    // Update database only when dragging is completely done
                    // Since moveStation takes indices, we'd need to update based on the full list.
                    // Instead, let's add a new function updateStationsOrder to ViewModel.
                    viewModel.updateStationsOrder(currentStations)
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = if (isGridView) GridCells.Adaptive(150.dp) else GridCells.Fixed(1),
                    modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + contentPadding.calculateBottomPadding() + 120.dp // Extra padding for stacked FABs
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.onGridViewChange(!isGridView) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = isGridView,
                            label = "view_toggle"
                        ) { isGrid ->
                            Icon(
                                imageVector = if (isGrid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.ViewModule,
                                contentDescription = stringResource(R.string.home_toggle_view),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (syncOn) SyncButton(syncing = syncing, onClick = syncViewModel::syncNow)
                }

                Spacer(Modifier.width(8.dp))

                // Scrolls when a narrow phone or a long translation can't fit every chip.
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ToggleChip(
                        text = if (useFilter) stringResource(R.string.home_filters_active) else stringResource(R.string.home_use_filters),
                        onClick = { viewModel.toggleFilter() },
                        isActive = useFilter,
                        leadingIcon = Icons.Default.FilterList,
                        trailingIcon = if (useFilter) Icons.Default.Close else null,
                        trailingIconContentDescription = if (useFilter) stringResource(R.string.general_clear) else null
                    )

                    androidx.compose.animation.AnimatedVisibility(visible = sortOption == LibrarySortOption.CUSTOM) {
                        Box(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .background(if (isDragLocked) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer)
                                .clickable { isDragLocked = !isDragLocked }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDragLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = stringResource(if (isDragLocked) R.string.library_cd_unlock_reordering else R.string.library_cd_lock_reordering),
                                tint = if (isDragLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Box {
                        val sortText = when (sortOption) {
                            LibrarySortOption.NAME_A_Z, LibrarySortOption.NAME_Z_A -> stringResource(R.string.home_sort_name)
                            LibrarySortOption.RECENTLY_ADDED, LibrarySortOption.OLDEST_ADDED -> stringResource(R.string.home_sort_added)
                            LibrarySortOption.RECENTLY_PLAYED, LibrarySortOption.LEAST_RECENTLY_PLAYED -> stringResource(R.string.home_sort_played)
                            LibrarySortOption.CUSTOM -> stringResource(R.string.home_sort_custom)
                        }
                        
                        val sortIconRes = when (sortOption) {
                            LibrarySortOption.NAME_A_Z, LibrarySortOption.RECENTLY_ADDED, LibrarySortOption.RECENTLY_PLAYED -> R.drawable.ic_sort_down
                            LibrarySortOption.NAME_Z_A, LibrarySortOption.OLDEST_ADDED, LibrarySortOption.LEAST_RECENTLY_PLAYED -> R.drawable.ic_sort_up
                            else -> null
                        }
                        ToggleChip(
                            text = sortText,
                            onClick = { showSortMenu = !showSortMenu },
                            leadingContent = {
                                if (sortIconRes != null) {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(id = sortIconRes),
                                        contentDescription = stringResource(R.string.library_cd_sort_options),
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = stringResource(R.string.library_cd_sort_options),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            },
                            trailingIcon = if (showSortMenu) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown
                        )
                        val directionIcon: @Composable (down: Boolean, description: String) -> Unit = { down, description ->
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(if (down) R.drawable.ic_sort_down else R.drawable.ic_sort_up),
                                contentDescription = description,
                                modifier = Modifier.size(androidx.compose.material3.MenuDefaults.TrailingIconSize)
                            )
                        }
                        val descending = stringResource(R.string.home_cd_descending)
                        val ascending = stringResource(R.string.home_cd_ascending)
                        val aToZ = stringResource(R.string.library_cd_sort_a_z)
                        val zToA = stringResource(R.string.library_cd_sort_z_a)
                        // Tapping the current sort again flips its direction.
                        fun sortEntry(label: String, first: LibrarySortOption, second: LibrarySortOption, firstText: String, secondText: String) =
                            com.armanmaurya.internetradio.ui.mobile.components.MenuEntry(
                                label = label,
                                selected = sortOption == first || sortOption == second,
                                trailing = when (sortOption) {
                                    first -> { { directionIcon(true, firstText) } }
                                    second -> { { directionIcon(false, secondText) } }
                                    else -> null
                                },
                                onClick = { viewModel.setSortOption(if (sortOption == first) second else first) }
                            )
                        com.armanmaurya.internetradio.ui.mobile.components.ExpressiveMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            groups = listOf(
                                listOf(
                                    sortEntry(stringResource(R.string.home_sort_played), LibrarySortOption.RECENTLY_PLAYED, LibrarySortOption.LEAST_RECENTLY_PLAYED, descending, ascending),
                                    sortEntry(stringResource(R.string.home_sort_added), LibrarySortOption.RECENTLY_ADDED, LibrarySortOption.OLDEST_ADDED, descending, ascending),
                                    sortEntry(stringResource(R.string.home_sort_name), LibrarySortOption.NAME_A_Z, LibrarySortOption.NAME_Z_A, aToZ, zToA),
                                    com.armanmaurya.internetradio.ui.mobile.components.MenuEntry(
                                        label = stringResource(R.string.home_sort_custom),
                                        selected = sortOption == LibrarySortOption.CUSTOM,
                                        onClick = { viewModel.setSortOption(LibrarySortOption.CUSTOM) }
                                    )
                                ),
                                listOf(
                                    com.armanmaurya.internetradio.ui.mobile.components.menuEntry(
                                        label = stringResource(R.string.library_remove_all),
                                        icon = Icons.Default.DeleteSweep,
                                        destructive = true,
                                        enabled = stationCount > 0,
                                        onClick = { showRemoveAll = true }
                                    )
                                )
                            )
                        )
                    }
                }
            }
        }

        if (conflicts > 0) {
            item(key = "sync_review", span = { GridItemSpan(maxLineSpan) }) { ReviewBanner(conflicts, onReviewSync) }
        }

        if (currentStations.isEmpty()) { /* handled below as overlay */ }
        else {
            itemsIndexed(
                items = currentStations,
                key = { _, it -> it.stationUuid }
            ) { index, station ->
                ReorderableItem(reorderableState, key = station.stationUuid) { isDragging ->
                    val dragModifier = if (sortOption == LibrarySortOption.CUSTOM && !isDragLocked) Modifier.longPressDraggableHandle() else Modifier
                    
                    val session = activeSessions[station.stationUuid]
                    val duration by (session?.durationSeconds ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsStateWithLifecycle(initialValue = 0L)
                    val isReconnecting by (session?.isReconnecting ?: kotlinx.coroutines.flow.flowOf(false)).collectAsStateWithLifecycle(initialValue = false)
                    
                    Box(modifier = Modifier.animateItem()) {
                        if (isGridView) {
                            StationCard(
                                station = station,
                                onClick = { onStationClick(currentStations, index, PlaybackSource.Library) },
                                onToggleFavoriteClick = { viewModel.removeStation(station.stationUuid) },
                                onEditClick = { onEditStation(station.stationUuid) },
                                onExportClick = { onExportStation?.invoke(station) },
                                modifier = Modifier.fillMaxWidth().then(dragModifier),
                                isCurrentlyPlaying = playingStationUuid == station.stationUuid,
                                isPlaybackActive = isPlaybackActive,
                                isFavorite = true,
                                isRecording = session != null,
                                recordingDuration = duration,
                                isReconnecting = isReconnecting,
                                onRecordClick = { onToggleRecording(station) },
                                onStopRecordingClick = if (session != null) { { onToggleRecording(station) } } else null,
                                syncStatus = syncStatuses[station.stationUuid]
                            )
                        } else {
                            StationListCard(
                                station = station,
                                onClick = { onStationClick(currentStations, index, PlaybackSource.Library) },
                                onToggleFavoriteClick = { viewModel.removeStation(station.stationUuid) },
                                onEditClick = { onEditStation(station.stationUuid) },
                                onExportClick = { onExportStation?.invoke(station) },
                                modifier = Modifier.fillMaxWidth().then(dragModifier),
                                isCurrentlyPlaying = playingStationUuid == station.stationUuid,
                                isPlaybackActive = isPlaybackActive,
                                isFavorite = true,
                                isRecording = session != null,
                                recordingDuration = duration,
                                isReconnecting = isReconnecting,
                                onRecordClick = { onToggleRecording(station) },
                                onStopRecordingClick = if (session != null) { { onToggleRecording(station) } } else null,
                                syncStatus = syncStatuses[station.stationUuid]
                            )
                        }
                    }
                }
            }
        }
        } // LazyVerticalGrid

                // Overlay: centered empty state
                if (currentStations.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (useFilter)
                                stringResource(R.string.home_no_library_stations_filter)
                            else
                                stringResource(R.string.home_no_library_stations_yet),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(32.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 16.dp + contentPadding.calculateBottomPadding(), end = 16.dp)
        ) {
            FloatingActionButton(
                onClick = { onEditStation(null) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.edit_station_add_station)
                )
            }
        }

        AnimatedVisibility(
            visible = showScrollToTop,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 16.dp + contentPadding.calculateBottomPadding() + 72.dp, end = 16.dp),
            enter = scaleIn() + fadeIn() + slideIn(initialOffset = { androidx.compose.ui.unit.IntOffset(it.width, it.height) }),
            exit = scaleOut() + fadeOut() + slideOut(targetOffset = { androidx.compose.ui.unit.IntOffset(it.width, it.height) })
        ) {
            SmallFloatingActionButton(
                onClick = {
                    coroutineScope.launch {
                        gridState.animateScrollToItem(0)
                    }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = stringResource(R.string.home_cd_scroll_to_top)
                )
            }
        } // AnimatedVisibility closes

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // Above the add button.
                .padding(bottom = 16.dp + contentPadding.calculateBottomPadding() + 64.dp)
        )
    } // Box closes
    } // else closes
} // Crossfade closes
} // LibraryContent closes

/** Says that stations changed here and on the account, so nothing is sent; tapping it opens the review. */
@Composable
private fun ReviewBanner(count: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Icon(Icons.Default.Difference, contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pluralStringResource(R.plurals.sync_review_stations, count, count),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(stringResource(R.string.sync_review_waiting), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.sync_review_open), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Syncs the library now; shows a loading indicator in place of the icon until it is done. */
@Composable
private fun SyncButton(syncing: Boolean, onClick: () -> Unit) {
    val syncingLabel = stringResource(R.string.account_sync_syncing)
    Box(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = !syncing, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (syncing) {
            LoadingIndicator(
                modifier = Modifier.size(24.dp).semantics { contentDescription = syncingLabel },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Icon(
                imageVector = Icons.Default.Sync,
                contentDescription = stringResource(R.string.account_sync_now),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Asks before emptying the library. While sync is on, the user picks whether the account and
 * other devices lose the stations too, or only this device does (which turns sync off).
 */
@Composable
internal fun RemoveAllSheet(count: Int, syncOn: Boolean, onRemove: (everywhere: Boolean) -> Unit, onDismiss: () -> Unit) {
    val cancel = SheetAction(stringResource(R.string.general_cancel), SheetAction.Style.TEXT, onClick = onDismiss)
    ConfirmSheet(
        icon = Icons.Default.DeleteSweep,
        title = androidx.compose.ui.res.pluralStringResource(R.plurals.library_remove_all_title, count, count),
        message = stringResource(if (syncOn) R.string.library_remove_all_sync_message else R.string.library_remove_all_message),
        actions = if (syncOn) listOf(
            SheetAction(stringResource(R.string.library_remove_all_everywhere), SheetAction.Style.DESTRUCTIVE, onClick = { onRemove(true) }),
            SheetAction(stringResource(R.string.library_remove_all_device), SheetAction.Style.TONAL, onClick = { onRemove(false) }),
            cancel
        ) else listOf(
            SheetAction(stringResource(R.string.library_remove_all_confirm), SheetAction.Style.DESTRUCTIVE, onClick = { onRemove(true) }),
            cancel
        ),
        onDismiss = onDismiss
    )
}
