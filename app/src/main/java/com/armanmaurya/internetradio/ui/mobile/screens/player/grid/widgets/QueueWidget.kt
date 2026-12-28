@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.animation.ExperimentalSharedTransitionApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid.widgets

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridCardFrame
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences

object StationQueueWidget : PlayerWidget<StationWidgetType, StationPlayerData>(
    type = StationWidgetType.QUEUE,
    titleRes = R.string.player_widget_queue,
    category = WidgetCategory.PANELS,
    minColSpan = 2, minRowSpan = 1,
    defaultColSpan = 6, defaultRowSpan = 5
) {
    @Composable
    override fun SharedTransitionScope.Content(
        widget: PlacedWidget<StationWidgetType>,
        data: StationPlayerData
    ) {
        val session by data.session.collectAsStateWithLifecycle()
        val station = session.currentStation ?: return
        val hasPlaylist = session.currentPlaylist.isNotEmpty()

        PlayerGridCardFrame {
            QueueContent(
                stations = if (hasPlaylist) session.currentPlaylist else listOf(station),
                currentIndex = if (hasPlaylist) session.currentPlaylistIndex else 0,
                isStrip = widget.rowSpan == 1,
                onPlayIndex = data.onPlayIndex
            )
        }
    }

    @Composable
    override fun Preview() {
        PreviewPanelCard(kind = PanelPreviewKind.QUEUE)
    }
}

/** The stations being played: a list, or a row of logos when [isStrip] is set. */
@Composable
internal fun QueueContent(
    stations: List<RadioStation>,
    currentIndex: Int,
    isStrip: Boolean,
    onPlayIndex: (Int) -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0))
    KeepCurrentVisible(listState, stations, currentIndex)
    val playOther: (Int) -> Unit = { index -> if (index != currentIndex) onPlayIndex(index) }

    // The index is part of each key because a playlist can hold the same station twice.
    if (isStrip) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(stations, key = { index, item -> "$index-${item.stationUuid}" }) { index, station ->
                val shape = MaterialTheme.shapes.medium
                val isCurrent = index == currentIndex
                QueueLogo(
                    station = station,
                    index = index,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(shape)
                        .then(
                            if (isCurrent) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                            else Modifier
                        )
                        .selectable(selected = isCurrent, role = Role.Button) { playOther(index) }
                        .semantics { contentDescription = station.name }
                        .testTag("queue_item_$index")
                )
            }
        }
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(stations, key = { index, item -> "$index-${item.stationUuid}" }) { index, station ->
                SegmentedListItem(
                    selected = index == currentIndex,
                    onClick = { playOther(index) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = stations.size),
                    leadingContent = {
                        QueueLogo(
                            station = station,
                            index = index,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(MaterialTheme.shapes.small)
                        )
                    },
                    modifier = Modifier.testTag("queue_item_$index")
                ) {
                    Text(text = station.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Follows station changes, but leaves the scroll position alone while the current item is on screen. */
@Composable
private fun KeepCurrentVisible(listState: LazyListState, stations: List<RadioStation>, currentIndex: Int) {
    val awake = LocalPlayerAwake.current
    LaunchedEffect(stations, currentIndex) {
        val layout = listState.layoutInfo
        if (currentIndex !in 0 until layout.totalItemsCount) return@LaunchedEffect
        val isVisible = layout.visibleItemsInfo.any { item ->
            item.index == currentIndex &&
                item.offset >= layout.viewportStartOffset &&
                item.offset + item.size <= layout.viewportEndOffset
        }
        if (isVisible) return@LaunchedEffect
        if (awake.value) listState.animateScrollToItem(currentIndex) else listState.scrollToItem(currentIndex)
    }
}

@Composable
private fun QueueLogo(station: RadioStation, index: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(MaterialTheme.colorScheme.secondaryContainer)
    ) {
        val fallback: @Composable () -> Unit = {
            Icon(
                imageVector = Icons.Default.Radio,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .size(24.dp)
                    .testTag("queue_fallback_$index")
            )
        }
        if (LocalAppPreferences.current.showStationThumbnails && station.favicon.isNotBlank()) {
            SubcomposeAsyncImage(
                model = station.favicon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = { Box(contentAlignment = Alignment.Center) { fallback() } },
                error = { Box(contentAlignment = Alignment.Center) { fallback() } },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            fallback()
        }
    }
}
