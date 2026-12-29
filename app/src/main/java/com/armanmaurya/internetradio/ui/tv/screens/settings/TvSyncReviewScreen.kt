package com.armanmaurya.internetradio.ui.tv.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.RadioButton
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.ui.shared.components.detailVersions
import com.armanmaurya.internetradio.ui.shared.components.removedDetailTexts
import com.armanmaurya.internetradio.ui.shared.viewmodels.ReviewSide
import com.armanmaurya.internetradio.ui.shared.viewmodels.SyncReviewViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.side

/**
 * TV version of the review of stations that changed both here and on the account. OK on a station
 * opens its two versions. Nothing changes until Apply; Back leaves everything as it is.
 */
@Composable
internal fun TvSyncReviewScreen(viewModel: SyncReviewViewModel, onClose: () -> Unit) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val applying by viewModel.applying.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnFocusTo by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    // Applied, signed out, or settled some other way.
    val done = choices?.isEmpty() == true
    LaunchedEffect(done) { if (done) onClose() }

    val open = choices?.firstOrNull { it.conflict.id == openId }
    if (open != null) {
        fun close() {
            returnFocusTo = open.conflict.id
            openId = null
        }
        BackHandler { close() }
        VersionsPage(open) { side ->
            viewModel.choose(open.conflict.id, side)
            close()
        }
        return
    }

    SettingsColumn(title = stringResource(R.string.sync_review_title)) {
        val shown = choices.orEmpty()
        if (shown.isEmpty()) return@SettingsColumn
        val applyFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (returnFocusTo == null) applyFocus.tryRequest() }
        val (removed, changed) = shown.partition { it.conflict is SyncConflict.Removed }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "message") {
                Text(
                    text = stringResource(R.string.sync_review_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
                )
            }
            item(key = "apply") {
                ListItem(
                    selected = false,
                    enabled = !applying,
                    onClick = viewModel::apply,
                    headlineContent = { Text(stringResource(R.string.sync_review_apply)) },
                    leadingContent = { Icon(Icons.Default.Check, contentDescription = null) },
                    scale = ListItemDefaults.scale(focusedScale = 1.02f),
                    modifier = Modifier.fillMaxWidth().focusRequester(applyFocus)
                )
            }
            for ((title, section) in listOf(R.string.sync_review_section_changed to changed, R.string.sync_review_section_removed to removed)) {
                tvReviewSection(
                    title = title,
                    choices = section,
                    returnFocusTo = returnFocusTo,
                    onFocusRestored = { returnFocusTo = null },
                    onChooseForAll = { side -> viewModel.chooseForAll(removed = section === removed, side) },
                    onOpen = { openId = it }
                )
            }
        }
    }
}

private fun LazyListScope.tvReviewSection(
    title: Int,
    choices: List<ConflictChoice>,
    returnFocusTo: String?,
    onFocusRestored: () -> Unit,
    onChooseForAll: (ReviewSide) -> Unit,
    onOpen: (String) -> Unit
) {
    if (choices.isEmpty()) return
    val isRemoved = choices.first().conflict is SyncConflict.Removed
    item(key = "header_$title") { SettingsSectionHeader("${stringResource(title)} · ${choices.size}") }
    if (choices.size > 1) items(ReviewSide.entries, key = { "all_${title}_$it" }) { side ->
        ListItem(
            selected = false,
            onClick = { onChooseForAll(side) },
            headlineContent = { Text(stringResource(R.string.sync_review_all) + ": " + sideLabel(isRemoved, side)) },
            trailingContent = { RadioButton(selected = choices.all { it.side == side }, onClick = null) },
            scale = ListItemDefaults.scale(focusedScale = 1.02f),
            modifier = Modifier.fillMaxWidth()
        )
    }
    items(choices, key = { it.conflict.id }) { choice ->
        val focus = remember { FocusRequester() }
        if (choice.conflict.id == returnFocusTo) {
            LaunchedEffect(Unit) {
                focus.tryRequest()
                onFocusRestored()
            }
        }
        ListItem(
            selected = false,
            onClick = { onOpen(choice.conflict.id) },
            headlineContent = { Text(choice.conflict.mine.name, maxLines = 1) },
            supportingContent = { Text(sideLabel(isRemoved, choice.side ?: ReviewSide.DEVICE), maxLines = 1) },
            scale = ListItemDefaults.scale(focusedScale = 1.02f),
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
    }
}

/** Both versions of one station. OK on one chooses it and goes back to the list. */
@Composable
private fun VersionsPage(choice: ConflictChoice, onChoose: (ReviewSide) -> Unit) {
    val conflict = choice.conflict
    val isRemoved = conflict is SyncConflict.Removed
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.tryRequest() }
    SettingsColumn(title = conflict.mine.name) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
            if (conflict is SyncConflict.Removed) item(key = "removed") {
                Text(
                    text = removedDetailTexts(conflict).joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
                )
            }
            items(ReviewSide.entries, key = { it.name }) { side ->
                ListItem(
                    selected = false,
                    onClick = { onChoose(side) },
                    headlineContent = { Text(sideLabel(isRemoved, side)) },
                    supportingContent = (conflict as? SyncConflict.Changed)?.let { changed ->
                        { Text(versionText(changed, side)) }
                    },
                    trailingContent = { RadioButton(selected = choice.side == side, onClick = null) },
                    scale = ListItemDefaults.scale(focusedScale = 1.02f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (side == (choice.side ?: ReviewSide.DEVICE)) Modifier.focusRequester(focus) else Modifier)
                )
            }
        }
    }
}

/** Each detail that differs, as it is on [side], one per line. */
@Composable
private fun versionText(conflict: SyncConflict.Changed, side: ReviewSide): String = conflict.fields.map { field ->
    val versions = detailVersions(field, conflict.mine, conflict.account)
    "${versions.label}: ${if (side == ReviewSide.DEVICE) versions.old else versions.new}"
}.joinToString("\n")

@Composable
private fun sideLabel(removed: Boolean, side: ReviewSide): String = stringResource(
    when (side) {
        ReviewSide.DEVICE -> if (removed) R.string.sync_review_keep else R.string.sync_review_device
        ReviewSide.ACCOUNT -> if (removed) R.string.sync_review_remove else R.string.sync_review_account
    }
)

/** The row may not be laid out yet; then the focus stays where it is. */
private fun FocusRequester.tryRequest() {
    try {
        requestFocus()
    } catch (_: Exception) {
    }
}
