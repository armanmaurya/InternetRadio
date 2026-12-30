package com.armanmaurya.internetradio.ui.mobile.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.armanmaurya.internetradio.ui.mobile.screens.home.HomeScreen
import com.armanmaurya.internetradio.ui.mobile.screens.countries.CountrySelectScreen
import com.armanmaurya.internetradio.ui.mobile.screens.languages.LanguageSelectScreen
import com.armanmaurya.internetradio.ui.mobile.screens.tags.TagSelectScreen
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.hilt.navigation.compose.hiltViewModel
import com.armanmaurya.internetradio.ui.mobile.screens.home.HomeViewModel
import com.armanmaurya.internetradio.ui.mobile.screens.settings.AppLanguageScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.EqualizerScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.ExportScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.ImportScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.LyricsProvidersScreen
import com.armanmaurya.internetradio.ui.mobile.screens.settings.SettingsScreen
import com.armanmaurya.internetradio.ui.shared.viewmodels.ExportViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.ImportViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.SettingsViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.ui.mobile.screens.edit.EditStationScreen
import com.armanmaurya.internetradio.ui.mobile.screens.account.AccountScreen
import com.armanmaurya.internetradio.ui.mobile.screens.account.LinkTvScreen
import com.armanmaurya.internetradio.ui.shared.viewmodels.LinkTvViewModel
import com.armanmaurya.internetradio.ui.mobile.screens.account.SignInScreen
import com.armanmaurya.internetradio.ui.mobile.screens.account.SyncReviewScreen
import com.armanmaurya.internetradio.ui.mobile.screens.account.VerifyCodeScreen
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.ui.shared.viewmodels.AccountViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.StationSyncViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import androidx.navigation.navArgument
import androidx.navigation.NavType

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppNavHost(
    navController: NavHostController,
    widthSizeClass: WindowWidthSizeClass,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onCheckUpdates: () -> Unit = {}
) = SharedTransitionLayout(modifier) {
    val sharedTransition = this
    // Track actual route transitions synchronously so Settings only pushes for Account,
    // never on stale flags when navigating back to Home or from Home to Settings.
    var previousRoute by remember { mutableStateOf<String?>(null) }
    var currentRoute by remember { mutableStateOf(navController.currentDestination?.route) }
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            val next = destination.route
            if (next != currentRoute) {
                previousRoute = currentRoute
                currentRoute = next
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    val accountRoute = AppDestination.Account.route
    // Shown until the Account screen has read the login itself, so the card has a screen to grow into.
    var openedAccount by remember { mutableStateOf<Account?>(null) }
    val discoverViewModel: HomeViewModel = hiltViewModel()
    val playerViewModel: PlayerViewModel = hiltViewModel()

    // Material's shared-axis slide distance is a fixed 30dp regardless of screen width.
    val sharedAxisSlidePx = with(androidx.compose.ui.platform.LocalDensity.current) { 30.dp.roundToPx() }

    NavHost(
        navController = navController,
        startDestination = AppDestination.Discover.route,
        modifier = Modifier.fillMaxSize(),
        // Material shared axis X: short slide + fade-through, mirrored for back navigation.
        enterTransition = { MaterialSharedAxis.enter(sharedAxisSlidePx, forward = true) },
        exitTransition = { MaterialSharedAxis.exit(sharedAxisSlidePx, forward = true) },
        popEnterTransition = { MaterialSharedAxis.enter(sharedAxisSlidePx, forward = false) },
        popExitTransition = { MaterialSharedAxis.exit(sharedAxisSlidePx, forward = false) }
    ) {
        composable(AppDestination.Discover.route) {
            HomeScreen(
                widthSizeClass = widthSizeClass,
                viewModel = discoverViewModel,
                onSettingsClick = { navController.navigate(AppDestination.Settings.route) },
                onCountryClick = { 
                    val currentCode = discoverViewModel.uiState.value.selectedCountryCode
                    navController.navigate(AppDestination.CountrySelect.createRoute(currentCode))
                },
                onLanguageClick = {
                    val currentLanguage = discoverViewModel.uiState.value.selectedLanguage
                    navController.navigate(AppDestination.LanguageSelect.createRoute(currentLanguage))
                },
                onTagClick = {
                    val currentTags = discoverViewModel.uiState.value.selectedTags
                    navController.navigate(AppDestination.TagSelect.createRoute(currentTags))
                },
                onEditSchedule = { scheduleId -> navController.navigate(AppDestination.EditSchedule.createRoute(scheduleId)) },
                onEditStation = { stationUuid -> navController.navigate(AppDestination.EditStation.createRoute(stationUuid)) },
                onReviewSync = { navController.navigate(AppDestination.SyncReview.route) { launchSingleTop = true } },
                contentPadding = contentPadding,
                playerViewModel = playerViewModel
            )
        }
        composable(
            route = AppDestination.Settings.route,
            // Its parts move on their own for the Account screen. Null keeps the transitions above.
            exitTransition = { if (targetState.isAccount()) ExitTransition.None else null },
            popEnterTransition = { if (initialState.isAccount()) EnterTransition.None else null }
        ) {
            SettingsScreen(
                accountTransition = AccountTransition.forSettings(
                    shared = sharedTransition,
                    visibility = this,
                    pushOnEnter = previousRoute == accountRoute,
                    pushOnExit = currentRoute == accountRoute
                ),
                onBackClick = { navController.popBackStack() },
                onCheckUpdatesClick = onCheckUpdates,
                onLanguageClick = { navController.navigate(AppDestination.AppLanguage.route) },
                onSignInClick = { navController.navigate(AppDestination.SignIn.route) { launchSingleTop = true } },
                onAccountClick = { account ->
                    openedAccount = account
                    navController.navigate(AppDestination.Account.route) { launchSingleTop = true }
                },
                onEqualizerClick = { navController.navigate(AppDestination.Equalizer.route) },
                onLyricsProvidersClick = { navController.navigate(AppDestination.LyricsProviders.route) },
                onImportClick = { navController.navigate(AppDestination.ImportStations.route) },
                onExportClick = { navController.navigate(AppDestination.ExportStations.route) },
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.SignIn.route) {
            val accountViewModel: AccountViewModel = hiltViewModel()
            val signInState by accountViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(accountViewModel) {
                accountViewModel.codeSent.collect {
                    navController.navigate(AppDestination.VerifyCode.route) { launchSingleTop = true }
                }
            }
            LeaveSignInWhenSignedIn(accountViewModel, navController)
            SignInScreen(
                uiState = signInState,
                onEmailChange = accountViewModel::setEmail,
                onSendCode = accountViewModel::sendCode,
                onBackClick = { navController.popBackStack(AppDestination.SignIn.route, inclusive = true) },
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.VerifyCode.route) {
            // Shares the email step's ViewModel, which holds the address the code was sent to.
            val signInEntry = remember(it) { navController.getBackStackEntry(AppDestination.SignIn.route) }
            val accountViewModel: AccountViewModel = hiltViewModel(signInEntry)
            val signInState by accountViewModel.uiState.collectAsStateWithLifecycle()
            LeaveSignInWhenSignedIn(accountViewModel, navController)
            VerifyCodeScreen(
                uiState = signInState,
                onCodeChange = accountViewModel::setCode,
                onVerify = accountViewModel::verifyCode,
                onResend = accountViewModel::resendCode,
                onBackClick = { navController.popBackStack(AppDestination.VerifyCode.route, inclusive = true) },
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.Equalizer.route) {
            EqualizerScreen(
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.Account.route,
            // Only seen when there is no card to grow from or shrink into.
            enterTransition = { if (initialState.isSettings()) fadeIn() else null },
            popExitTransition = { if (targetState.isSettings()) fadeOut() else null }
        ) {
            val accountViewModel: AccountViewModel = hiltViewModel()
            val accountState by accountViewModel.accountState.collectAsStateWithLifecycle()
            val deleteState by accountViewModel.deleteState.collectAsStateWithLifecycle()
            val syncViewModel: StationSyncViewModel = hiltViewModel()
            val syncState by syncViewModel.state.collectAsStateWithLifecycle()
            fun openReview() = navController.navigate(AppDestination.SyncReview.route) { launchSingleTop = true }
            // The user has just signed in, turned sync on or asked for a sync, so they are asked right away.
            LaunchedEffect(syncViewModel) { syncViewModel.reviewNow.collect { openReview() } }
            // Signed out, deleted or expired; null only means it isn't known yet
            LaunchedEffect(accountState) {
                if (accountState != null && accountState !is AccountState.SignedIn) {
                    navController.popBackStack(AppDestination.Account.route, inclusive = true)
                }
            }
            // Stays while the screen closes after signing out, so it can shrink back into the card.
            var shownAccount by remember { mutableStateOf(openedAccount) }
            LaunchedEffect(Unit) {
                openedAccount = null
            }
            (accountState as? AccountState.SignedIn)?.let { shownAccount = it.account }
            shownAccount?.let { account ->
                AccountScreen(
                    email = account.email,
                    transition = AccountTransition.forAccount(sharedTransition, this),
                    signedIn = accountState == null || accountState is AccountState.SignedIn,
                    deleteState = deleteState,
                    syncState = syncState,
                    onSyncEnabledChange = syncViewModel::setEnabled,
                    onSyncNow = syncViewModel::syncNow,
                    onFixIds = syncViewModel::fixIds,
                    onReviewSync = ::openReview,
                    onLinkTv = { navController.navigate(AppDestination.LinkTv.createRoute()) { launchSingleTop = true } },
                    onSignOut = accountViewModel::signOut,
                    onDeleteAccount = accountViewModel::deleteAccount,
                    onDeleteErrorShown = accountViewModel::clearDeleteError,
                    onBackClick = { navController.popBackStack(AppDestination.Account.route, inclusive = true) },
                    contentPadding = contentPadding
                )
            }
        }
        composable(AppDestination.SyncReview.route) {
            val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            SyncReviewScreen(
                viewModel = hiltViewModel(),
                onClose = { navController.popBackStack(AppDestination.SyncReview.route, inclusive = true) },
                onPlayStation = { station -> playerViewModel.play(listOf(station), 0, PlaybackSource.None) },
                playingStationUuid = playerUiState.currentStation?.stationUuid,
                isPlaybackActive = playerUiState.isPlaying,
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.LinkTv.route,
            arguments = listOf(navArgument(LinkTvViewModel.ARG_CODE) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            })
        ) {
            val linkTvViewModel: LinkTvViewModel = hiltViewModel()
            val accountState by linkTvViewModel.accountState.collectAsStateWithLifecycle()
            val linkState by linkTvViewModel.uiState.collectAsStateWithLifecycle()
            LinkTvScreen(
                accountState = accountState,
                uiState = linkState,
                onCodeChange = linkTvViewModel::setCode,
                onLookUp = linkTvViewModel::lookUp,
                onLink = linkTvViewModel::link,
                onDeny = linkTvViewModel::deny,
                onEditCode = linkTvViewModel::editCode,
                onSignIn = { navController.navigate(AppDestination.SignIn.route) { launchSingleTop = true } },
                onClose = { navController.popBackStack(AppDestination.LinkTv.route, inclusive = true) },
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.LyricsProviders.route) {
            val settingsEntry = remember(it) { navController.getBackStackEntry(AppDestination.Settings.route) }
            val settingsViewModel: SettingsViewModel = hiltViewModel(settingsEntry)
            val preferences by settingsViewModel.uiState.collectAsStateWithLifecycle()
            LyricsProvidersScreen(
                providerOrder = preferences.lyricsProviderOrder,
                enabledProviders = preferences.enabledLyricsProviders,
                onOrderChanged = { settingsViewModel.setLyricsProviderOrder(it) },
                onProviderToggled = { id, enabled -> settingsViewModel.setLyricsProviderEnabled(id, enabled) },
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.ImportStations.route) {
            // Settings loads the picked files into its ImportViewModel before opening this page.
            val settingsEntry = remember(it) { navController.getBackStackEntry(AppDestination.Settings.route) }
            val importViewModel: ImportViewModel = hiltViewModel(settingsEntry)
            val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            ImportScreen(
                viewModel = importViewModel,
                onClose = { navController.popBackStack() },
                onPlayStation = { station -> playerViewModel.play(listOf(station), 0, PlaybackSource.None) },
                playingStationUuid = playerUiState.currentStation?.stationUuid,
                isPlaybackActive = playerUiState.isPlaying,
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.ExportStations.route) {
            // Settings loads the library into its ExportViewModel before opening this page.
            val settingsEntry = remember(it) { navController.getBackStackEntry(AppDestination.Settings.route) }
            val exportViewModel: ExportViewModel = hiltViewModel(settingsEntry)
            val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            ExportScreen(
                viewModel = exportViewModel,
                onClose = { navController.popBackStack() },
                onPlayStation = { station -> playerViewModel.play(listOf(station), 0, PlaybackSource.None) },
                playingStationUuid = playerUiState.currentStation?.stationUuid,
                isPlaybackActive = playerUiState.isPlaying,
                contentPadding = contentPadding
            )
        }
        composable(AppDestination.AppLanguage.route) {
            // Use the Settings screen's ViewModel: it outlives this page, so saving the language
            // isn't cancelled when we pop back (applying a locale also recreates the activity).
            val settingsEntry = remember(it) { navController.getBackStackEntry(AppDestination.Settings.route) }
            val settingsViewModel: SettingsViewModel = hiltViewModel(settingsEntry)
            AppLanguageScreen(
                onLanguageSelected = { tag ->
                    navController.popBackStack()
                    settingsViewModel.setAppLanguage(tag)
                },
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.CountrySelect.route,
            arguments = listOf(
                navArgument("selectedCode") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val selectedCode = backStackEntry.arguments?.getString("selectedCode")
            val homeState by discoverViewModel.uiState.collectAsStateWithLifecycle()
            CountrySelectScreen(
                selectedCountryCode = selectedCode,
                selectedStateCode = homeState.selectedStateCode,
                onCountrySelected = { country, stateCode ->
                    discoverViewModel.updateCountry(country.isoCode, stateCode)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.LanguageSelect.route,
            arguments = listOf(
                navArgument("selectedLanguage") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val selectedLanguage = backStackEntry.arguments?.getString("selectedLanguage")
            val context = androidx.compose.ui.platform.LocalContext.current
            LanguageSelectScreen(
                selectedLanguage = selectedLanguage,
                onLanguageSelected = { language ->
                    val languageCode = if (language.isoCode.isNullOrEmpty()) "" else language.isoCode
                    discoverViewModel.updateLanguage(languageCode)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.TagSelect.route,
            arguments = listOf(
                navArgument("selectedTags") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val selectedTagsStr = backStackEntry.arguments?.getString("selectedTags")
            val initialTags = selectedTagsStr?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
            TagSelectScreen(
                initialTags = initialTags,
                onTagsSelected = { tags ->
                    discoverViewModel.updateTags(tags)
                    navController.popBackStack()
                },
                onBackClick = { navController.popBackStack() },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.EditStation.route,
            arguments = listOf(navArgument("stationUuid") { 
                type = NavType.StringType 
                nullable = true
                defaultValue = null
            })
        ) { backStackEntry ->
            val stationUuid = backStackEntry.arguments?.getString("stationUuid")
            EditStationScreen(
                stationUuid = stationUuid,
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.navigateUp() },
                onPlayStation = { station ->
                    playerViewModel.play(listOf(station), 0, PlaybackSource.None)
                },
                contentPadding = contentPadding
            )
        }
        composable(
            route = AppDestination.EditSchedule.route,
            arguments = listOf(
                navArgument("scheduleId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val scheduleIdStr = backStackEntry.arguments?.getString("scheduleId")
            val scheduleId = scheduleIdStr?.toIntOrNull()
            com.armanmaurya.internetradio.ui.mobile.screens.schedule.EditScheduleScreen(
                scheduleId = scheduleId,
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.navigateUp() },
                contentPadding = contentPadding
            )
        }
    }
}

private fun NavBackStackEntry.isAccount() = destination.route == AppDestination.Account.route

private fun NavBackStackEntry.isSettings() = destination.route == AppDestination.Settings.route

/**
 * Opens the Account screen when sign-in completes, closing every sign-in step at once, so Back
 * returns to where sign-in started. Sign-in that "Link a TV" asked for goes back there instead.
 */
@Composable
private fun LeaveSignInWhenSignedIn(accountViewModel: AccountViewModel, navController: NavHostController) {
    val accountState by accountViewModel.accountState.collectAsStateWithLifecycle()
    LaunchedEffect(accountState) {
        if (accountState is AccountState.SignedIn) {
            // "Link a TV" is only left for sign-in while signed out, so it is under it.
            val fromLinkTv = runCatching { navController.getBackStackEntry(AppDestination.LinkTv.route) }.isSuccess
            if (fromLinkTv) {
                navController.popBackStack(AppDestination.SignIn.route, inclusive = true)
                return@LaunchedEffect
            }
            navController.navigate(AppDestination.Account.route) {
                popUpTo(AppDestination.SignIn.route) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
}
