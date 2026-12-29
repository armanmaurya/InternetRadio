package com.armanmaurya.internetradio.ui.tv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.armanmaurya.internetradio.R
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.hilt.navigation.compose.hiltViewModel
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import com.armanmaurya.internetradio.ui.mobile.screens.home.HomeViewModel

import com.armanmaurya.internetradio.ui.shared.viewmodels.BrowseViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.LibraryViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecentViewModel
import com.armanmaurya.internetradio.ui.tv.screens.library.LibraryScreen
import com.armanmaurya.internetradio.ui.tv.screens.browse.BrowseScreen
import com.armanmaurya.internetradio.ui.tv.screens.countries.CountrySelectScreen
import com.armanmaurya.internetradio.ui.tv.screens.languages.LanguageSelectScreen
import com.armanmaurya.internetradio.ui.tv.screens.player.PlayerScreen
import com.armanmaurya.internetradio.ui.tv.screens.recent.RecentScreen
import com.armanmaurya.internetradio.ui.tv.screens.about.AboutScreen
import com.armanmaurya.internetradio.ui.tv.screens.settings.SettingsScreen
import com.armanmaurya.internetradio.ui.tv.screens.settings.AppLanguageScreen
import com.armanmaurya.internetradio.ui.tv.screens.settings.TvSyncReviewScreen
import com.armanmaurya.internetradio.ui.shared.viewmodels.SettingsViewModel
import com.armanmaurya.internetradio.ui.tv.screens.tags.TagSelectScreen
import com.armanmaurya.internetradio.ui.tv.screens.edit.AddEditStationScreen
import androidx.navigation.navArgument
import androidx.navigation.NavType

@Composable
fun AppNavHost(
    navController: NavHostController,
    browseViewModel: BrowseViewModel,
    recentViewModel: RecentViewModel,
    libraryViewModel: LibraryViewModel,
    playerViewModel: PlayerViewModel,
    homeViewModel: HomeViewModel,
    startDestination: String = AppDestination.Browse.route,
    isVolumeBoostEnabled: Boolean = false,
    isLyricsOpen: Boolean = false,
    onLyricsOpenChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val playingStationUuid = playerUiState.currentStation?.stationUuid
    val isPlaybackActive = playerUiState.isPlaying

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier
    ) {
        composable(AppDestination.Browse.route) {
            BrowseScreen(
                viewModel = browseViewModel,
                playingStationUuid = playingStationUuid,
                isPlaybackActive = isPlaybackActive,
                onStationClick = { stations, index, _ -> playerViewModel.play(stations, index, PlaybackSource.None) }
            )
        }
        composable(AppDestination.Recent.route) {
            RecentScreen(
                viewModel = recentViewModel,
                playingStationUuid = playingStationUuid,
                isPlaybackActive = isPlaybackActive,
                onStationClick = { stations, index, _ -> playerViewModel.play(stations, index, PlaybackSource.Recent) }
            )
        }
        composable(AppDestination.Library.route) {
            LibraryScreen(
                viewModel = libraryViewModel,
                playingStationUuid = playingStationUuid,
                isPlaybackActive = isPlaybackActive,
                onStationClick = { stations, index, _ -> playerViewModel.play(stations, index, PlaybackSource.Library) },
                onAddStation = { navController.navigate(AppDestination.AddEditStation.createRoute(null)) },
                onEditStation = { uuid -> navController.navigate(AppDestination.AddEditStation.createRoute(uuid)) },
                onReviewSync = { navController.navigate(AppDestination.SyncReview.route) { launchSingleTop = true } }
            )
        }
        composable(AppDestination.SyncReview.route) {
            TvSyncReviewScreen(
                viewModel = hiltViewModel(),
                onClose = { navController.popBackStack(AppDestination.SyncReview.route, inclusive = true) }
            )
        }
        composable(AppDestination.Settings.route) {
            SettingsScreen(
                onReviewSync = { navController.navigate(AppDestination.SyncReview.route) { launchSingleTop = true } },
                onAboutClick = { navController.navigate(AppDestination.About.route) },
                onAppLanguageClick = { navController.navigate(AppDestination.AppLanguage.route) },
                onPlayStation = { station -> playerViewModel.play(listOf(station), 0, PlaybackSource.None) },
                playingStationUuid = playerUiState.currentStation?.stationUuid,
                isPlaybackActive = playerUiState.isPlaying
            )
        }
        composable(AppDestination.AppLanguage.route) {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            AppLanguageScreen(
                onLanguageSelected = { tag ->
                    navController.popBackStack()
                    settingsViewModel.setAppLanguage(tag)
                }
            )
        }
        composable(AppDestination.About.route) {
            AboutScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable(AppDestination.Player.route) {
            PlayerScreen(
                playerViewModel = playerViewModel,
                libraryViewModel = libraryViewModel,
                isVolumeBoostEnabled = isVolumeBoostEnabled,
                isLyricsOpen = isLyricsOpen,
                onLyricsOpenChange = onLyricsOpenChange,
                onEditStation = { uuid -> navController.navigate(AppDestination.AddEditStation.createRoute(uuid)) }
            )
        }
        composable(AppDestination.Tags.route) {
            TagSelectScreen(
                initialTags = homeUiState.selectedTags,
                onTagsSelected = {
                    homeViewModel.updateTags(it)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() }
            )
        }
        composable(AppDestination.Language.route) {
            val context = androidx.compose.ui.platform.LocalContext.current
            LanguageSelectScreen(
                selectedLanguage = homeUiState.selectedLanguage,
                onLanguageSelected = { language ->
                    val languageCode = if (language.isoCode.isNullOrEmpty()) "" else language.isoCode
                    homeViewModel.updateLanguage(languageCode)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() }
            )
        }
        composable(AppDestination.Country.route) {
            CountrySelectScreen(
                selectedCountryCode = homeUiState.selectedCountryCode,
                selectedStateCode = homeUiState.selectedStateCode,
                onCountrySelected = { country, stateCode ->
                    homeViewModel.updateCountry(country.isoCode, stateCode)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() }
            )
        }
        composable(
            route = AppDestination.AddEditStation.route,
            arguments = listOf(navArgument("stationUuid") { 
                type = NavType.StringType 
                nullable = true
                defaultValue = null
            })
        ) { backStackEntry ->
            val stationUuid = backStackEntry.arguments?.getString("stationUuid")
            AddEditStationScreen(
                stationUuid = stationUuid,
                viewModel = libraryViewModel,
                onNavigateBack = { navController.navigateUp() },
                onPlayStation = { station ->
                    playerViewModel.play(listOf(station), 0, PlaybackSource.None)
                }
            )
        }
    }
}
