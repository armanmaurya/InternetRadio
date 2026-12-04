package com.armanmaurya.internetradio.ui.mobile

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.navigation.compose.currentBackStackEntryAsState
import com.armanmaurya.internetradio.ui.car.CarBottomBar
import com.armanmaurya.internetradio.ui.car.CarHome
import com.armanmaurya.internetradio.ui.car.CarHomeTabs
import com.armanmaurya.internetradio.ui.shared.theme.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.AppPreferences
import com.armanmaurya.internetradio.ui.mobile.components.AppOverlays
import com.armanmaurya.internetradio.ui.mobile.components.LocalShortcutController
import com.armanmaurya.internetradio.ui.mobile.components.rememberManualUpdateChecker
import com.armanmaurya.internetradio.ui.mobile.navigation.AppDestination
import com.armanmaurya.internetradio.ui.mobile.navigation.AppIntentHandler
import com.armanmaurya.internetradio.ui.mobile.navigation.AppNavHost
import com.armanmaurya.internetradio.ui.mobile.screens.home.HomeViewModel
import com.armanmaurya.internetradio.ui.mobile.screens.player.PlayerBottomSheet
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_MODE_BAR_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.rememberPlayerSheetProgress
import com.armanmaurya.internetradio.ui.shared.theme.InternetRadioTheme
import com.armanmaurya.internetradio.ui.shared.theme.LocalAppPreferences
import androidx.compose.runtime.CompositionLocalProvider
import com.armanmaurya.internetradio.ui.shared.viewmodels.MainViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingPlayerViewModel
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileApp(
    intentFlow: Flow<Intent>,
    widthSizeClass: WindowWidthSizeClass,
    /**
     * The layout for car head units: big tabs along the bottom, a preset grid on the Library tab
     * (the tab it opens on), and always dark. Everything else is the app as on a phone.
     */
    carMode: Boolean = false,
    mainViewModel: MainViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
    recordingPlayerViewModel: RecordingPlayerViewModel = hiltViewModel()
) {
    val appPreferences by mainViewModel.appPreferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val hasActiveStation by playerViewModel.hasActiveStation.collectAsStateWithLifecycle()
    val hasActiveRecording by recordingPlayerViewModel.hasActiveRecording.collectAsStateWithLifecycle()
    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    // The car look is always dark, whatever the phone theme is.
    val themePreferences = if (carMode) appPreferences.copy(themeMode = AppTheme.DARK) else appPreferences

    if (carMode) {
        // Car mode always opens on the Library presets. Wait for the home screen's saved tab to
        // load first, or it would replace this choice.
        var hasOpenedLibrary by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (hasOpenedLibrary) return@LaunchedEffect
            homeViewModel.uiState.first { it.isPreferencesLoaded }
            homeViewModel.onTabSelected(CarHomeTabs.LIBRARY)
            hasOpenedLibrary = true
        }
        // A head unit is a display to glance at while driving: don't let it dim mid-route.
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }

    CompositionLocalProvider(
        LocalAppPreferences provides themePreferences,
        LocalShortcutController provides mainViewModel.shortcutController
    ) {
        InternetRadioTheme(appPreferences = themePreferences) {
        AppOverlays(
            mainViewModel = mainViewModel
        )

        val navController = rememberNavController()
        val scaffoldState = rememberBottomSheetScaffoldState(
            bottomSheetState = rememberStandardBottomSheetState(
                initialValue = SheetValue.Hidden,
                skipHiddenState = false
            )
        )

        val carIntentScope = rememberCoroutineScope()
        AppIntentHandler(
            intentFlow = intentFlow,
            navController = navController,
            scaffoldState = scaffoldState,
            playerViewModel = playerViewModel,
            recordingPlayerViewModel = recordingPlayerViewModel,
            homeViewModel = homeViewModel,
            onShowNowPlaying = if (carMode) {
                {
                    navController.popBackStack(AppDestination.Discover.route, inclusive = false)
                    homeViewModel.onTabSelected(CarHomeTabs.LIBRARY)
                    if (scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded) {
                        carIntentScope.launch { scaffoldState.bottomSheetState.partialExpand() }
                    }
                }
            } else {
                null
            }
        )

        val localContext = LocalContext.current
        val recordingSavedMessage = stringResource(R.string.player_recording_saved)
        LaunchedEffect(Unit) {
            playerViewModel.recordingSavedEvent.collect {
                Toast.makeText(localContext, recordingSavedMessage, Toast.LENGTH_SHORT).show()
            }
        }

        val shortcutStationMissingMessage = stringResource(R.string.shortcut_station_not_in_library)
        LaunchedEffect(Unit) {
            playerViewModel.shortcutStationMissingEvent.collect {
                Toast.makeText(localContext, shortcutStationMissingMessage, Toast.LENGTH_SHORT).show()
            }
        }

        LaunchedEffect(Unit) {
            playerViewModel.autoPlayRecentStationIfEnabled()
        }

        val onCheckUpdates = rememberManualUpdateChecker(mainViewModel)

        // In car mode the car's tab bar sits below everything and takes the navigation bar inset.
        val bottomInset = if (carMode) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val hasActiveMedia = hasActiveStation || hasActiveRecording
        val extraMiniHeight = if (hasActiveStation && hasActiveRecording) MINI_MODE_BAR_HEIGHT else 0.dp
        val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
        val isOnHome = currentRoute == null || currentRoute == AppDestination.Discover.route
        // The car Library page shows what's playing in its own header, so no mini player there.
        val isOnCarLibrary = carMode && isOnHome && homeUiState.selectedTab == CarHomeTabs.LIBRARY
        val sheetPeekHeight = if (hasActiveMedia && !isOnCarLibrary) 72.dp + extraMiniHeight + bottomInset else 0.dp
        val sheetScope = rememberCoroutineScope()
        val isExpanded = widthSizeClass == WindowWidthSizeClass.Expanded

        val progress by rememberPlayerSheetProgress(
            scaffoldState = scaffoldState,
            bottomInset = bottomInset,
            extraPeekHeight = extraMiniHeight
        )
        // While a player dialog or grid edit mode is active, the sheet can't be dragged.
        var isPlayerDialogOpen by remember { mutableStateOf(false) }
        var isPlayerEditMode by remember { mutableStateOf(false) }
        val cornerRadius = lerp(28.dp, 0.dp, progress)

        Column(modifier = Modifier.fillMaxSize()) {
        BottomSheetScaffold(
            modifier = if (carMode) {
                Modifier
                    .weight(1f)
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .imePadding()
            } else {
                Modifier.weight(1f).imePadding()
            },
            scaffoldState = scaffoldState,
            sheetPeekHeight = sheetPeekHeight,
            sheetMaxWidth = Dp.Unspecified,
            sheetDragHandle = null,
            sheetSwipeEnabled = !isPlayerDialogOpen && !isPlayerEditMode,
            sheetShape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius),
            sheetContent = {
                PlayerBottomSheet(
                    scaffoldState = scaffoldState,
                    progress = progress,
                    isWidescreen = isExpanded,
                    bottomInset = bottomInset,
                    keepScreenOn = appPreferences.keepScreenOn,
                    onDialogOpenChange = { isPlayerDialogOpen = it },
                    onEditModeChange = { isPlayerEditMode = it },
                    onEditStation = { station ->
                        navController.navigate(AppDestination.EditStation.createRoute(station.stationUuid))
                    },
                    onNavigateToRecording = { recording ->
                        navController.popBackStack(AppDestination.Discover.route, inclusive = false)
                        homeViewModel.onTabSelected(3)
                        homeViewModel.routeToRecording(recording.stationName, recording.uri.toString())
                    },
                    playerViewModel = playerViewModel,
                    recordingPlayerViewModel = recordingPlayerViewModel
                )
            }
        ) { innerPadding ->
            AppNavHost(
                navController = navController,
                // The car's own tab bar replaces the tab row, so keep the one-pane layout.
                widthSizeClass = if (carMode) WindowWidthSizeClass.Compact else widthSizeClass,
                contentPadding = innerPadding,
                modifier = Modifier.fillMaxSize(),
                onCheckUpdates = onCheckUpdates,
                showHomeTabs = !carMode,
                homeDecorator = if (carMode) {
                    { home ->
                        CarHome(
                            selectedTab = homeUiState.selectedTab,
                            playerViewModel = playerViewModel,
                            onOpenPlayer = { sheetScope.launch { scaffoldState.bottomSheetState.expand() } },
                            home = home
                        )
                    }
                } else {
                    null
                }
            )
        }

        if (carMode) {
            CarBottomBar(
                selectedTab = if (isOnHome) homeUiState.selectedTab else null,
                isSettingsOpen = !isOnHome,
                onTabSelect = { tab ->
                    navController.popBackStack(AppDestination.Discover.route, inclusive = false)
                    homeViewModel.onTabSelected(tab)
                    if (scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded) {
                        sheetScope.launch { scaffoldState.bottomSheetState.partialExpand() }
                    }
                },
                onSettingsClick = {
                    if (currentRoute != AppDestination.Settings.route) {
                        navController.popBackStack(AppDestination.Discover.route, inclusive = false)
                        navController.navigate(AppDestination.Settings.route)
                    }
                    if (scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded) {
                        sheetScope.launch { scaffoldState.bottomSheetState.partialExpand() }
                    }
                },
                modifier = Modifier.navigationBarsPadding()
            )
        }
        }
    }
}
}
