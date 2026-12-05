package com.armanmaurya.internetradio.ui.car

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.launch

/** The home screen's tabs, in the order of its pager. */
object CarHomeTabs {
    const val BROWSE = 0
    const val RECENT = 1
    const val LIBRARY = 2
    const val RECORDINGS = 3
    const val SCHEDULES = 4
}

private data class CarTab(val index: Int, @StringRes val label: Int, val icon: ImageVector)

private val carTabs = listOf(
    CarTab(CarHomeTabs.BROWSE, R.string.home_tab_browse, Icons.Rounded.Explore),
    CarTab(CarHomeTabs.RECENT, R.string.home_tab_recent, Icons.Rounded.History),
    CarTab(CarHomeTabs.LIBRARY, R.string.home_tab_library, Icons.Rounded.LibraryMusic),
    CarTab(CarHomeTabs.RECORDINGS, R.string.home_tab_recordings, Icons.Rounded.Mic),
    CarTab(CarHomeTabs.SCHEDULES, R.string.home_tab_schedules, Icons.Rounded.Schedule)
)

/** Narrower than this per tab (a phone held upright) and the tabs stack an icon over a small label. */
private val CompactTabWidth = 120.dp

/**
 * The car layout's home: its own preset page on the Library tab, the app's own screen ([home])
 * on every other tab.
 */
@Composable
fun CarHome(
    selectedTab: Int,
    playerViewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
    home: @Composable () -> Unit
) {
    if (selectedTab == CarHomeTabs.LIBRARY) {
        CarLibraryPage(playerViewModel = playerViewModel, onOpenPlayer = onOpenPlayer)
    } else {
        home()
    }
}

/**
 * Now playing at the top, the library as pages of station presets below it: the grid chosen for
 * a landscape or a portrait screen, whichever way it is turned now. The arrows page through the
 * presets a whole page at a time.
 */
@Composable
private fun CarLibraryPage(
    playerViewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
    carModeViewModel: CarModeViewModel = hiltViewModel()
) {
    val settings = carModeViewModel.settings.collectAsStateWithLifecycle().value ?: return
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val stations by carModeViewModel.presets.collectAsStateWithLifecycle()

    // Arranging: a long press picks a preset up, a tap on another preset puts it down there.
    var isArranging by rememberSaveable { mutableStateOf(false) }
    var pickedUuid by rememberSaveable { mutableStateOf<String?>(null) }
    // The new order, shown straight away and kept until the library has caught up with it.
    var arranged by remember { mutableStateOf<List<RadioStation>?>(null) }
    LaunchedEffect(stations) {
        val pending = arranged ?: return@LaunchedEffect
        val saved = stations ?: return@LaunchedEffect
        val sameOrder = pending.map { it.stationUuid } == saved.map { it.stationUuid }
        val sameStations = pending.map { it.stationUuid }.toSet() == saved.map { it.stationUuid }.toSet()
        // Caught up, or the library changed underneath (a station added or removed): show it.
        if (sameOrder || !sameStations) arranged = null
    }
    val library = arranged ?: stations.orEmpty()
    fun stopArranging() {
        isArranging = false
        pickedUuid = null
    }
    BackHandler(enabled = isArranging) { stopArranging() }

    val grid = settings.grid(portrait = currentCarScreen().isPortrait)
    val pageSize = grid.pageSize
    val pagerState = rememberPagerState { pageCount(library.size, pageSize) }
    val scope = rememberCoroutineScope()
    val pages = pagerState.pageCount

    // Follow the station when it changes (a tap, the steering wheel, the next/previous buttons),
    // so the playing preset is always on screen. Not while arranging: that would yank the page.
    if (!isArranging) {
        FollowCurrentStation(pagerState, library, uiState.currentStation?.stationUuid, pageSize)
    }
    val previousPage = {
        scope.launch {
            val target = if (pagerState.currentPage == 0) pages - 1 else pagerState.currentPage - 1
            pagerState.animateScrollToPage(target)
        }
        Unit
    }
    val nextPage = {
        scope.launch {
            val target = if (pagerState.currentPage >= pages - 1) 0 else pagerState.currentPage + 1
            pagerState.animateScrollToPage(target)
        }
        Unit
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CarLibraryBackground(
            style = settings.background,
            imagePath = settings.backgroundImage,
            modifier = Modifier.fillMaxSize()
        )

        // The backdrop runs edge to edge; the controls keep clear of status and side bars.
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            if (isArranging) {
                CarArrangeBar(
                    pickedStationName = library.firstOrNull { it.stationUuid == pickedUuid }?.name,
                    canPage = pages > 1,
                    onPreviousPage = previousPage,
                    onNextPage = nextPage,
                    onDone = { stopArranging() },
                    modifier = Modifier.weight(1f - CarGridFit.GRID_HEIGHT_SHARE).fillMaxWidth()
                )
            } else {
                CarNowPlayingBar(
                    uiState = uiState,
                    canPage = pages > 1,
                    onPreviousPage = previousPage,
                    onNextPage = nextPage,
                    onTogglePlayPause = playerViewModel::togglePlayPause,
                    onOpenPlayer = onOpenPlayer,
                    modifier = Modifier.weight(1f - CarGridFit.GRID_HEIGHT_SHARE).fillMaxWidth()
                )
            }

            FadedDivider(modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth())

            Box(
                modifier = Modifier
                    .weight(CarGridFit.GRID_HEIGHT_SHARE)
                    .fillMaxWidth()
                    .padding(
                        horizontal = CarGridFit.GRID_PADDING_HORIZONTAL_DP.dp,
                        vertical = CarGridFit.GRID_PADDING_VERTICAL_DP.dp
                    )
            ) {
                when {
                    // Still loading: keep the space empty rather than flash the empty message.
                    stations == null -> Unit
                    library.isEmpty() -> Text(
                        text = stringResource(R.string.car_library_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 20.sp,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    )
                    else -> CarStationGrid(
                        stations = library,
                        pagerState = pagerState,
                        grid = grid,
                        currentStationUuid = uiState.currentStation?.stationUuid,
                        isPlaybackActive = uiState.isPlaying,
                        isArranging = isArranging,
                        pickedStationUuid = pickedUuid,
                        onStationClick = { station ->
                            // Look the station up rather than trusting a position on screen.
                            val index = library.indexOfFirst { it.stationUuid == station.stationUuid }
                            val picked = pickedUuid
                            when {
                                !isArranging -> {
                                    if (index >= 0) playerViewModel.play(library, index, PlaybackSource.Library)
                                }
                                picked == null -> pickedUuid = station.stationUuid
                                picked == station.stationUuid -> pickedUuid = null
                                index >= 0 -> {
                                    val moved = CarModeViewModel.movePreset(library, picked, index)
                                    arranged = moved
                                    carModeViewModel.savePresetOrder(moved)
                                    pickedUuid = null
                                }
                            }
                        },
                        onStationLongClick = { station ->
                            isArranging = true
                            pickedUuid = station.stationUuid
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * Large tabs along the bottom, the same ones as the app's tab row, plus Settings. Shown on every
 * screen, so any tab is one tap away.
 *
 * @param selectedTab The highlighted tab, or null when a screen other than home is open.
 */
@Composable
fun CarBottomBar(
    selectedTab: Int?,
    isSettingsOpen: Boolean,
    onTabSelect: (Int) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .height(60.dp)
    ) {
        // The wide layout's labels need about 120dp a tab; past that they'd end in "…".
        val compact = (maxWidth - SettingsWidth) / carTabs.size < CompactTabWidth
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            carTabs.forEachIndexed { position, tab ->
                if (position > 0) BarDivider()
                val isSelected = tab.index == selectedTab
                BarItem(
                    isSelected = isSelected,
                    onClick = { onTabSelect(tab.index) },
                    modifier = Modifier.weight(1f)
                ) { color ->
                    if (compact) {
                        CompactTabLabel(tab = tab, isSelected = isSelected, color = color)
                    } else {
                        Text(
                            text = stringResource(tab.label).uppercase(),
                            color = color,
                            fontSize = 17.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            BarDivider()
            BarItem(
                isSelected = isSettingsOpen,
                onClick = onSettingsClick,
                modifier = Modifier.width(if (compact) CompactSettingsWidth else SettingsWidth)
            ) { color ->
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.car_cd_settings),
                    tint = color,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

private val SettingsWidth = 88.dp
private val CompactSettingsWidth = 64.dp

/** An icon over the tab's name, the name shrinking to fit rather than being cut short. */
@Composable
private fun CompactTabLabel(tab: CarTab, isSelected: Boolean, color: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp)
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = stringResource(tab.label),
            color = color,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun BarItem(
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Color) -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val colors = MaterialTheme.colorScheme
        content(if (isSelected) colors.primary else colors.onSurfaceVariant)
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .width(32.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun BarDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight(0.4f)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

@Composable
private fun FollowCurrentStation(
    pagerState: PagerState,
    stations: List<RadioStation>,
    currentUuid: String?,
    pageSize: Int
) {
    val hasStations = stations.isNotEmpty()
    LaunchedEffect(currentUuid, pageSize, hasStations) {
        val index = stations.indexOfFirst { it.stationUuid == currentUuid }
        if (index >= 0) pagerState.animateScrollToPage(index / pageSize)
    }
}

internal fun pageCount(itemCount: Int, pageSize: Int): Int =
    if (itemCount <= 0 || pageSize <= 0) 1 else (itemCount + pageSize - 1) / pageSize
