package com.armanmaurya.internetradio.ui.mobile.screens.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.ui.mobile.screens.home.components.StationListCard
import com.armanmaurya.internetradio.ui.mobile.screens.settings.FieldDiffRow
import com.armanmaurya.internetradio.ui.mobile.screens.settings.buildDiffDetail
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.ConnectedChips
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.Section
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.StationPickerAction
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.StationPickerScaffold
import com.armanmaurya.internetradio.ui.mobile.screens.settings.components.StationPlayback
import com.armanmaurya.internetradio.ui.shared.components.detailVersions
import com.armanmaurya.internetradio.ui.shared.components.removedDetailTexts
import com.armanmaurya.internetradio.ui.shared.components.toRadioStation
import com.armanmaurya.internetradio.ui.shared.viewmodels.ReviewSide
import com.armanmaurya.internetradio.ui.shared.viewmodels.SyncReviewViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.side

/**
 * Stations that changed both here and on the account, with both versions side by side, like the
 * import review. Nothing is replaced or removed before the user applies their choice; leaving the
 * screen keeps everything as it is, and the stations wait to be reviewed.
 */
@Composable
fun SyncReviewScreen(
    viewModel: SyncReviewViewModel,
    onClose: () -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    playingStationUuid: String?,
    isPlaybackActive: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val applying by viewModel.applying.collectAsStateWithLifecycle()

    // Applied, signed out, or settled some other way.
    val done = choices?.isEmpty() == true
    LaunchedEffect(done) { if (done) onClose() }
    BackHandler { onClose() }

    StationPickerScaffold(
        title = stringResource(R.string.sync_review_title),
        onClose = onClose,
        closeEnabled = true,
        stationCount = choices?.size ?: 0,
        action = choices?.let {
            StationPickerAction(
                text = stringResource(R.string.sync_review_apply),
                enabled = it.isNotEmpty(),
                isWorking = applying,
                onClick = viewModel::apply
            )
        },
        contentPadding = contentPadding
    ) { innerPadding, searchQuery ->
        val shown = choices.orEmpty().filter { it.conflict.mine.name.contains(searchQuery, ignoreCase = true) }
        val (removed, changed) = shown.partition { it.conflict is SyncConflict.Removed }
        val playback = StationPlayback(onPlayStation, playingStationUuid, isPlaybackActive)
        // Choosing for all also acts on stations a search hides, so it waits.
        val showForAll = searchQuery.isEmpty()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            )
        ) {
            item(key = "message") {
                Text(
                    text = stringResource(R.string.sync_review_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            reviewSection(R.string.sync_review_section_changed, removed = false, changed, showForAll, !applying, viewModel, playback)
            reviewSection(R.string.sync_review_section_removed, removed = true, removed, showForAll, !applying, viewModel, playback)
            if (shown.isEmpty()) item(key = "no_matches") {
                Text(
                    text = stringResource(R.string.import_no_matches),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp)
                )
            }
        }
    }
}

private fun LazyListScope.reviewSection(
    title: Int,
    removed: Boolean,
    choices: List<ConflictChoice>,
    showForAll: Boolean,
    enabled: Boolean,
    viewModel: SyncReviewViewModel,
    playback: StationPlayback
) {
    if (choices.isEmpty()) return
    item(key = "header_$title") {
        Section(title = "${stringResource(title)} · ${choices.size}") {
            if (showForAll && choices.size > 1) {
                Text(
                    text = stringResource(R.string.sync_review_all),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                SideChips(
                    removed = removed,
                    side = choices.map { it.side }.distinct().singleOrNull(),
                    enabled = enabled,
                    onSelect = { viewModel.chooseForAll(removed, it) }
                )
            }
        }
    }
    items(choices, key = { it.conflict.id }) { choice ->
        val conflict = choice.conflict
        val station = conflict.mine.toRadioStation(conflict.id)
        StationListCard(
            station = station,
            onClick = { playback.onPlay(station) },
            isCurrentlyPlaying = playback.playingStationUuid == conflict.id,
            isPlaybackActive = playback.isPlaybackActive,
            footerContent = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                ) {
                    when (conflict) {
                        is SyncConflict.Changed -> conflict.fields.forEach { field ->
                            ChangedDetail(conflict, field, field in choice.fromAccount, enabled) {
                                viewModel.toggleDetail(conflict.id, field)
                            }
                        }
                        is SyncConflict.Removed -> RemovedDetails(conflict)
                    }
                    SideChips(removed, choice.side, enabled) { viewModel.choose(conflict.id, it) }
                }
            }
        )
    }
}

@Composable
private fun SideChips(removed: Boolean, side: ReviewSide?, enabled: Boolean, onSelect: (ReviewSide) -> Unit) {
    ConnectedChips(
        first = stringResource(if (removed) R.string.sync_review_keep else R.string.sync_review_device),
        second = stringResource(if (removed) R.string.sync_review_remove else R.string.sync_review_account),
        selected = side?.ordinal,
        enabled = enabled,
        onSelect = { onSelect(ReviewSide.entries[it]) }
    )
}

/** This device's version and the account's, with the one that would be dropped crossed out. Tapping swaps them. */
@Composable
private fun ChangedDetail(
    conflict: SyncConflict.Changed, field: StationField, fromAccount: Boolean, enabled: Boolean, onSwap: () -> Unit
) {
    val versions = detailVersions(field, conflict.mine, conflict.account)
    FieldDiffRow(
        label = versions.label,
        badgeText = stringResource(if (fromAccount) R.string.sync_review_account else R.string.sync_review_device),
        detail = buildDiffDetail(versions.old, versions.new, isChanging = true, checked = fromAccount, nonePlaceholder = ""),
        isChanging = true,
        checked = fromAccount,
        enabled = enabled,
        onToggle = onSwap,
        trailing = {
            Icon(
                Icons.Default.SwapHoriz,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    )
}

/** What would be lost with the station: changes and songs that only this device has. */
@Composable
private fun RemovedDetails(conflict: SyncConflict.Removed) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
        removedDetailTexts(conflict).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
