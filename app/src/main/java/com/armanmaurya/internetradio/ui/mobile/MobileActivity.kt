package com.armanmaurya.internetradio.ui.mobile

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.WidgetController
import com.armanmaurya.internetradio.domain.model.CarModeSettings
import com.armanmaurya.internetradio.domain.model.CarOrientation
import com.armanmaurya.internetradio.domain.repository.CarModeRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.armanmaurya.internetradio.service.PlaybackService
import com.armanmaurya.internetradio.ui.tv.TvActivity
import com.armanmaurya.internetradio.ui.widget.NowPlayingWidget
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MobileActivity : AppCompatActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var widgetController: WidgetController

    @Inject
    lateinit var carModeRepository: CarModeRepository

    // Null until the setting has loaded; the splash screen stays up until then.
    private var carModeEnabled by mutableStateOf<Boolean?>(null)

    private val _intentFlow = MutableSharedFlow<Intent>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent?.let { _intentFlow.tryEmit(it) }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        intent?.let { _intentFlow.tryEmit(it) }
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        if (uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            // Pass on "open the player" (media notification, TV now-playing card) so it isn't lost.
            startActivity(Intent(this, TvActivity::class.java).apply {
                if (TvActivity.wantsPlayer(intent)) putExtra(TvActivity.EXTRA_OPEN_PLAYER, true)
            })
            finish()
            return
        }

        initAppLocaleAndWidgets()
        enableEdgeToEdge()

        // Car mode sticks: once turned on, the app opens in the car layout until it's turned off.
        splashScreen.setKeepOnScreenCondition { carModeEnabled == null }
        lifecycleScope.launch {
            carModeRepository.settings
                .map { it.enabled }
                .distinctUntilChanged()
                .collect { carModeEnabled = it }
        }
        // The car layout can keep the screen one way round; outside it the screen turns freely.
        lifecycleScope.launch {
            carModeRepository.settings
                .map(::screenOrientationFor)
                .distinctUntilChanged()
                .collect { requestedOrientation = it }
        }

        setContent {
            val carMode = carModeEnabled ?: return@setContent
            val windowSizeClass = calculateWindowSizeClass(this)
            // A separate composition per layout, so switching starts each one fresh.
            key(carMode) {
                MobileApp(
                    intentFlow = _intentFlow,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    carMode = carMode
                )
            }
        }
    }

    companion object {
        /** The activity's requested orientation for [settings]. Either way up counts, for any mount. */
        fun screenOrientationFor(settings: CarModeSettings): Int = when {
            !settings.enabled -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            settings.orientation == CarOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            settings.orientation == CarOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun initAppLocaleAndWidgets() {
        val currentLocales = AppCompatDelegate.getApplicationLocales()
        val activeTag = if (currentLocales.isEmpty) "System" else currentLocales[0]?.toLanguageTag() ?: "System"
        lifecycleScope.launch {
            settingsRepository.setAppLanguage(activeTag)

            if (!PlaybackService.isRunning) {
                widgetController.updatePlayback(
                    title = getString(R.string.widget_nothing_playing),
                    artist = "",
                    artworkUrl = null,
                    isPlaying = false,
                    hasNext = false,
                    hasPrev = false
                )
            }
            NowPlayingWidget().updateAll(this@MobileActivity)
        }
    }
}