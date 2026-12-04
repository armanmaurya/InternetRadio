package com.armanmaurya.internetradio.service.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil3.compose.AsyncImage
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.core.system.AppForegroundTracker
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.repository.CarModeRepository
import com.armanmaurya.internetradio.domain.model.AppPreferences
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import com.armanmaurya.internetradio.ui.shared.theme.AppTheme
import com.armanmaurya.internetradio.ui.shared.theme.InternetRadioTheme
import androidx.compose.material3.MaterialTheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Car mode: when the station changes while another app is in front (Waze, maps), slides a banner
 * with the station's logo and name in from the top of the screen for a few seconds.
 *
 * Fed by the playback service, so it also reacts to steering-wheel and media-button skips.
 * Shows nothing unless car mode and its banner setting are on and the app may draw over other
 * apps. The banner never takes touches, so it can't get in the way of the app underneath.
 */
@Singleton
class StationBannerOverlay @Inject constructor(
    @ApplicationContext private val context: Context,
    private val carModeRepository: CarModeRepository,
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager = context.getSystemService(WindowManager::class.java)

    private var lastStationUuid: String? = null
    private var showJob: Job? = null
    private var hideJob: Job? = null

    private var bannerView: ComposeView? = null
    private var owner: OverlayOwner? = null
    // A fresh one for every window, so a banner taken down mid-animation still slides in next time.
    private var visibleState = MutableTransitionState(false)
    private var banner by mutableStateOf<BannerContent?>(null)
    // The banner wears the app's colours, dark like the car layout.
    private var theme by mutableStateOf(AppPreferences(themeMode = AppTheme.DARK))

    /**
     * Called on the main thread whenever the player moves to another item. The first station
     * after the service starts (restored session, or a tap in the app) doesn't count as a change.
     */
    fun onStationChanged(station: RadioStation?) {
        station ?: return
        val previous = lastStationUuid
        lastStationUuid = station.stationUuid
        if (previous == null || previous == station.stationUuid) return

        showJob?.cancel()
        showJob = scope.launch {
            val settings = carModeRepository.settings.first()
            if (!settings.enabled || !settings.stationBannerEnabled) return@launch
            if (AppForegroundTracker.isInForeground) return@launch
            if (!Settings.canDrawOverlays(context)) return@launch
            theme = settingsRepository.appPreferencesFlow.first().copy(themeMode = AppTheme.DARK)
            show(BannerContent(name = station.name, logoUrl = station.favicon.ifBlank { null }))
        }
    }

    /** The playback service is going away: forget the station and take the banner down. */
    fun reset() {
        lastStationUuid = null
        showJob?.cancel()
        hideJob?.cancel()
        removeView()
    }

    private fun show(content: BannerContent) {
        banner = content
        if (!attachView()) return
        visibleState.targetState = true

        hideJob?.cancel()
        hideJob = scope.launch {
            delay(DISPLAY_MILLIS)
            visibleState.targetState = false
            delay(FADE_OUT_MILLIS.toLong() + 100L)
            removeView()
        }
    }

    private fun attachView(): Boolean {
        if (bannerView != null) return true
        val transitionState = MutableTransitionState(false).also { visibleState = it }
        val overlayOwner = OverlayOwner().also { it.start() }
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(overlayOwner)
            setViewTreeSavedStateRegistryOwner(overlayOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                AnimatedVisibility(
                    visibleState = transitionState,
                    enter = slideInVertically(tween(ANIMATION_MILLIS)) { -it } + fadeIn(tween(ANIMATION_MILLIS)),
                    exit = fadeOut(tween(FADE_OUT_MILLIS))
                ) {
                    InternetRadioTheme(appPreferences = theme) {
                        banner?.let { StationBannerContent(name = it.name, logoUrl = it.logoUrl) }
                    }
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            title = "StationBanner"
            // The banner animates itself. Without this, some head units play their own window
            // animation on top when it's taken down (sliding it off to the side).
            windowAnimations = 0
        }
        return try {
            windowManager.addView(view, params)
            bannerView = view
            owner = overlayOwner
            true
        } catch (e: Exception) {
            // Permission taken away in the meantime, or a head unit that refuses overlays.
            Log.w(TAG, "Couldn't show the station banner", e)
            overlayOwner.destroy()
            false
        }
    }

    private fun removeView() {
        val view = bannerView ?: return
        bannerView = null
        visibleState.targetState = false
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Exception) {
        }
        owner?.destroy()
        owner = null
    }

    private data class BannerContent(val name: String, val logoUrl: String?)

    /** The bare lifecycle a ComposeView needs when it lives in a window of its own. */
    private class OverlayOwner : SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun start() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
    }

    companion object {
        private const val TAG = "StationBannerOverlay"
        private const val DISPLAY_MILLIS = 4_000L
        private const val ANIMATION_MILLIS = 300
        private const val FADE_OUT_MILLIS = 600
    }
}

@Composable
internal fun StationBannerContent(name: String, logoUrl: String?) {
    val shape = RoundedCornerShape(20.dp)
    var logoFailed by remember(logoUrl) { mutableStateOf(logoUrl == null) }
    Row(
        modifier = Modifier
            .padding(top = 20.dp, start = 16.dp, end = 16.dp, bottom = 24.dp)
            .shadow(elevation = 16.dp, shape = shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), shape)
            .widthIn(min = 320.dp, max = 640.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            if (!logoFailed) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.padding(6.dp),
                    onError = { logoFailed = true }
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    contentScale = ContentScale.Fit
                )
            }
        }
        Spacer(Modifier.width(18.dp))
        Column {
            Text(
                text = stringResource(R.string.car_banner_now_playing),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.5.sp
            )
            Text(
                text = name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start
            )
        }
    }
}
