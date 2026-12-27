package com.armanmaurya.internetradio.ui.mobile.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.R

/**
 * A full-screen list to pick from, with a search field in the top bar. Back closes the search
 * first. [actions] show next to the search button, and hide while searching.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickerScaffold(
    title: String,
    searchPlaceholder: String,
    searchQuery: String,
    isSearchActive: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    BackHandler(enabled = isSearchActive, onBack = onToggleSearch)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = isSearchActive,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        contentAlignment = Alignment.CenterStart,
                        label = "PickerSearch"
                    ) { searching ->
                        if (searching) SearchField(searchQuery, onSearchQueryChange, searchPlaceholder)
                        else Text(title)
                    }
                },
                navigationIcon = {
                    // In line with the list below, as in Settings.
                    FilledTonalIconButton(
                        onClick = if (isSearchActive) onToggleSearch else onBackClick,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (!isSearchActive) actions()
                    IconButton(onClick = onToggleSearch, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = if (isSearchActive) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(if (isSearchActive) R.string.cd_close_search else R.string.cd_search)
                        )
                    }
                },
                // Keep the bar the same colour while content scrolls under it.
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = floatingActionButton,
        content = content
    )
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

/** The rows of a [PickerScaffold], as one group with Material's gap between them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickerList(
    innerPadding: PaddingValues,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    /** Room for a floating button over the last row. */
    extraBottom: Dp = 0.dp,
    content: LazyListScope.() -> Unit
) {
    val direction = LocalLayoutDirection.current
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(direction) + 16.dp,
            end = innerPadding.calculateEndPadding(direction) + 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            // Both include the navigation bar.
            bottom = maxOf(innerPadding.calculateBottomPadding(), contentPadding.calculateBottomPadding()) + 24.dp + extraBottom
        ),
        content = content
    )
}

/** A row to pick one from. The selected one is filled and has a check in place of [trailing]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickerRow(
    title: String,
    selected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = pickerColors(),
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = if (selected) ({ SelectedCheck() }) else trailing
    ) { Text(title) }
}

/** Like [PickerRow], for lists where several can be picked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MultiPickerRow(
    title: String,
    checked: Boolean,
    index: Int,
    count: Int,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = pickerColors(),
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = if (checked) ({ SelectedCheck() }) else null
    ) { Text(title) }
}

/** The same row color as in Settings; the rest are Material's. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun pickerColors(): ListItemColors =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

@Composable
private fun SelectedCheck() = Icon(Icons.Default.Check, contentDescription = null)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickerLoading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }

@Composable
fun PickerError(message: String?) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text(message ?: stringResource(R.string.error_unknown))
}
