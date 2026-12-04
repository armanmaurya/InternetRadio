package com.armanmaurya.internetradio.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.service.playback.toRadioStation
import com.armanmaurya.internetradio.ui.widget.WidgetUpdater
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.service.playback.AudioDeviceObserver
import com.armanmaurya.internetradio.service.playback.AudioEffectsManager
import com.armanmaurya.internetradio.service.playback.PlaybackQueueManager
import com.armanmaurya.internetradio.service.playback.PlaybackSessionCallback
import com.armanmaurya.internetradio.service.playback.TrackObserver
import com.armanmaurya.internetradio.service.playback.VolumeFadeController
import com.armanmaurya.internetradio.service.playback.createStationMediaItem
import com.armanmaurya.internetradio.service.playback.engine.AudioAmplitudeManager
import com.armanmaurya.internetradio.service.playback.engine.AudioSampleProcessor
import com.armanmaurya.internetradio.service.playback.engine.CoilBitmapLoader
import com.armanmaurya.internetradio.service.playback.engine.EqualizerAudioProcessor
import com.armanmaurya.internetradio.service.playback.engine.ExponentialBackoffLoadErrorHandlingPolicy
import com.armanmaurya.internetradio.service.playback.engine.RetryStateTracker
import com.armanmaurya.internetradio.ui.mobile.MobileActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.player.RadioPlayer
import com.armanmaurya.internetradio.domain.repository.EqualizerRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import kotlinx.coroutines.Job
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject
    lateinit var audioAttributes: AudioAttributes

    @Inject
    lateinit var sessionCallback: PlaybackSessionCallback

    @Inject
    lateinit var trackObserver: TrackObserver

    @Inject
    lateinit var audioEffectsManager: AudioEffectsManager

    @Inject
    lateinit var audioDeviceObserver: AudioDeviceObserver

    @Inject
    lateinit var volumeFadeController: VolumeFadeController

    @Inject
    lateinit var queueManager: PlaybackQueueManager

    @Inject
    lateinit var audioAmplitudeManager: AudioAmplitudeManager

    @Inject
    lateinit var retryStateTracker: RetryStateTracker

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var equalizerRepository: EqualizerRepository

    @Inject
    lateinit var widgetUpdater: WidgetUpdater

    @Inject
    lateinit var okHttpClient: okhttp3.OkHttpClient

    @Inject
    lateinit var stationBannerOverlay: com.armanmaurya.internetradio.service.overlay.StationBannerOverlay

    private var player: Player? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var loadErrorHandlingPolicy: ExponentialBackoffLoadErrorHandlingPolicy

    private var showStationThumbnails: Boolean = true
    private var alarmFadeInSeconds: Int = 0
    private var autoSwitchOnStreamEnd: Boolean = false
    private var eofRetryJob: Job? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        var isRunning = false
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        isRunning = true

        loadErrorHandlingPolicy = ExponentialBackoffLoadErrorHandlingPolicy(retryStateTracker)

        serviceScope.launch {
            settingsRepository.appPreferencesFlow.collect { prefs ->
                loadErrorHandlingPolicy.maxRetryDurationMs = prefs.maxRetryDuration
                showStationThumbnails = prefs.showStationThumbnails
                autoSwitchOnStreamEnd = prefs.autoSwitchOnStreamEnd
                alarmFadeInSeconds =
                    if (prefs.isAlarmVolumeTransitionEnabled) prefs.alarmVolumeTransitionSeconds else 0
            }
        }

        var retryToast: android.widget.Toast? = null
        serviceScope.launch(Dispatchers.Main) {
            retryStateTracker.retryToastEvent.collect {
                retryToast?.cancel()
                retryToast = android.widget.Toast.makeText(
                    this@PlaybackService,
                    getString(R.string.player_retrying_connection),
                    android.widget.Toast.LENGTH_SHORT
                )
                retryToast?.show()
            }
        }

        val streamingOkHttpClient = okHttpClient.newBuilder()
            // Outermost, so it also sees manifests reached through playlist redirects below.
            .addInterceptor(com.armanmaurya.internetradio.core.media.player.HlsManifestSanitizerInterceptor())
            .addInterceptor { chain ->
                var request = chain.request()
                val initialUrl = request.url.toString()
                if (com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.isPlaylistUrl(initialUrl)) {
                    val resolved = com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.resolveBlocking(initialUrl, okHttpClient)
                    if (resolved != null && resolved.streamUrl.isNotBlank() && resolved.streamUrl != initialUrl) {
                        request = request.newBuilder().url(resolved.streamUrl).build()
                    }
                }
                val response = chain.proceed(request)
                val contentType = response.header("Content-Type", "") ?: ""
                if (response.isSuccessful && com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.isPlaylistContentType(contentType)) {
                    val bodyStr = try {
                        response.peekBody(65536).string()
                    } catch (_: Exception) {
                        null
                    }
                    if (!bodyStr.isNullOrBlank()) {
                        val resolved = com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.parsePlaylistContent(
                            bodyStr,
                            response.request.url.toString(),
                            okHttpClient
                        )
                        if (resolved != null && resolved.streamUrl.isNotBlank() && resolved.streamUrl != response.request.url.toString()) {
                            response.close()
                            val newRequest = request.newBuilder().url(resolved.streamUrl).build()
                            return@addInterceptor chain.proceed(newRequest)
                        }
                    }
                }
                response
            }
            .addNetworkInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Icy-MetaData", "1")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android) InternetRadio/1.0")
                    .build()
                chain.proceed(request)
            }
            .build()

        val okHttpDataSourceFactory =
            androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(streamingOkHttpClient)

        val dataSourceFactory = androidx.media3.datasource.ResolvingDataSource.Factory(
            okHttpDataSourceFactory
        ) { dataSpec ->
            val uriStr = dataSpec.uri.toString()
            if (com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.isPlaylistUrl(uriStr)) {
                val resolved = com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver.resolveBlocking(uriStr, okHttpClient)
                if (resolved != null && resolved.streamUrl.isNotBlank()) {
                    return@Factory dataSpec.withUri(resolved.streamUrl.toUri())
                }
            }
            dataSpec
        }

        val mediaSourceFactory =
            DefaultMediaSourceFactory(this).setDataSourceFactory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)

        val equalizerProcessor = EqualizerAudioProcessor()
        serviceScope.launch {
            equalizerRepository.equalizerConfig.collect { config ->
                equalizerProcessor.updateConfig(config)
            }
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            @OptIn(UnstableApi::class)
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink? {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(
                        arrayOf(
                            equalizerProcessor,
                            AudioSampleProcessor(
                                isSampleCaptureActive = audioAmplitudeManager::hasFrameSubscribers,
                                onFrameCaptured = audioAmplitudeManager::updateAudioFrame
                            )
                        )
                    )
                    .build()
            }
        }

        val exoPlayer = ExoPlayer.Builder(this).setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory).setAudioAttributes(audioAttributes, true)
            .setDeviceVolumeControlEnabled(true).build()

        audioEffectsManager.attachToPlayer(exoPlayer)

        exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
        exoPlayer.setWakeMode(C.WAKE_MODE_NETWORK)

        var currentMediaIndex = 0
        var consecutiveEofRetryCount = 0
        var lastEofRetryTimestamp = 0L

        fun retryCurrentStation(targetIndex: Int) {
            if (exoPlayer.mediaItemCount <= 0 || targetIndex !in 0 until exoPlayer.mediaItemCount) return
            val now = System.currentTimeMillis()
            if (now - lastEofRetryTimestamp > 15_000L) {
                consecutiveEofRetryCount = 0
            }
            lastEofRetryTimestamp = now
            consecutiveEofRetryCount++

            if (consecutiveEofRetryCount > 10) {
                retryStateTracker.reset()
                exoPlayer.pause()
            } else {
                val delayMs = if (consecutiveEofRetryCount == 1) 500L else (1L shl (consecutiveEofRetryCount - 1)).coerceAtMost(10L) * 1000L
                retryStateTracker.startRetryCountdown(delayMs)
                eofRetryJob?.cancel()
                eofRetryJob = serviceScope.launch {
                    kotlinx.coroutines.delay(delayMs)
                    if (targetIndex in 0 until exoPlayer.mediaItemCount) {
                        exoPlayer.seekToDefaultPosition(targetIndex)
                        exoPlayer.prepare()
                        exoPlayer.play()
                    }
                }
            }
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !autoSwitchOnStreamEnd) {
                    val targetIndex = currentMediaIndex
                    retryCurrentStation(targetIndex)
                    return
                }
                currentMediaIndex = exoPlayer.currentMediaItemIndex
                stationBannerOverlay.onStationChanged(mediaItem?.toRadioStation())
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    consecutiveEofRetryCount = 0
                    eofRetryJob?.cancel()
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && exoPlayer.playWhenReady) {
                    if (!autoSwitchOnStreamEnd || exoPlayer.mediaItemCount <= 1) {
                        val targetIndex = exoPlayer.currentMediaItemIndex
                        retryCurrentStation(targetIndex)
                    }
                } else if (state == Player.STATE_READY) {
                    if (System.currentTimeMillis() - lastEofRetryTimestamp > 15_000L) {
                        consecutiveEofRetryCount = 0
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) {
                    eofRetryJob?.cancel()
                    retryStateTracker.reset()
                    consecutiveEofRetryCount = 0
                }
            }
        })

        val radioPlayer = RadioPlayer(exoPlayer, retryStateTracker)
        player = radioPlayer

        audioDeviceObserver.attachPlayer(radioPlayer)
        widgetUpdater.attachPlayer(radioPlayer)
        trackObserver.attachPlayer(radioPlayer)
        queueManager.attachPlayer(radioPlayer, sessionCallback)

        val intent = Intent(this, MobileActivity::class.java).apply {
            action = "com.armanmaurya.internetradio.ACTION_OPEN_PLAYER"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_player_sheet", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaLibrarySession = MediaLibrarySession.Builder(this, radioPlayer, sessionCallback)
            .setId("RadioPlaybackSession")
            .setSessionActivity(pendingIntent)
            .setBitmapLoader(CoilBitmapLoader(this))
            .build()

        sessionCallback.activeSession = mediaLibrarySession
        sessionCallback.onVolumeBoostChanged = audioEffectsManager::setVolumeBoost
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onDestroy() {
        android.util.Log.w("BlankSheetDebug", "service DESTROYED")
        isRunning = false
        stationBannerOverlay.reset()
        trackObserver.detachPlayer()
        widgetUpdater.detachPlayer()
        widgetUpdater.pushStoppedWidgetUpdate()
        queueManager.detachPlayer()
        audioDeviceObserver.detachPlayer()
        eofRetryJob?.cancel()
        volumeFadeController.release()
        audioEffectsManager.release()
        serviceScope.cancel()

        sessionCallback.activeSession = null
        sessionCallback.onVolumeBoostChanged = null

        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        player = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = player
        val isActivelyPlaying =
            player != null && player.mediaItemCount > 0 && (player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING))

        if (isActivelyPlaying) {
            widgetUpdater.updateWidget()
        } else {
            widgetUpdater.pushStoppedWidgetUpdate()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        android.util.Log.d("BlankSheetDebug", "service start action=$action items=${player?.mediaItemCount}")
        if (action == "com.armanmaurya.internetradio.ACTION_PLAY_STATION") {
            val stationUuid = intent.getStringExtra("STATION_UUID")
            val stationUrl = intent.getStringExtra("STATION_URL")
            val stationName = intent.getStringExtra("STATION_NAME") ?: ""
            val stationFavicon = intent.getStringExtra("STATION_FAVICON") ?: ""
            val stationJson = intent.getStringExtra("STATION_JSON")
            val volumeLevel = intent.getFloatExtra("VOLUME_LEVEL", -1f)
            val transitionSeconds =
                intent.getIntExtra("ALARM_TRANSITION_SECONDS", alarmFadeInSeconds)

            if (stationUuid != null && !stationUrl.isNullOrBlank()) {
                startStationPlayback(
                    stationUuid,
                    stationUrl,
                    stationName,
                    stationFavicon,
                    stationJson,
                    volumeLevel,
                    transitionSeconds
                )
            }
        } else if (action == "com.armanmaurya.internetradio.ACTION_STOP_PLAYBACK") {
            volumeFadeController.cancelFade(player)
            player?.stop()
        } else if (action != null && widgetUpdater.handleWidgetAction(action) { restoreLastStationOrStop() }) {
            // Handled by WidgetUpdater
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun startStationPlayback(
        stationUuid: String,
        stationUrl: String,
        stationName: String,
        stationFavicon: String,
        stationJson: String?,
        volumeLevel: Float,
        transitionSeconds: Int
    ) {
        val mediaItem = createStationMediaItem(
            context = this,
            stationUuid = stationUuid,
            stationUrl = stationUrl,
            stationName = stationName,
            stationFavicon = stationFavicon,
            stationJson = stationJson,
            showThumbnails = showStationThumbnails
        )

        val isSameStation = player?.currentMediaItem?.mediaId == stationUuid

        player?.let { p ->
            volumeFadeController.startAlarmVolumeTransition(
                player = p,
                volumeLevel = volumeLevel,
                transitionSeconds = transitionSeconds,
                isSameStation = isSameStation,
                onSetVolumeZero = audioDeviceObserver::ignoreNextVolumeZero
            )

            p.playWhenReady = true
            if (!isSameStation) {
                p.setMediaItem(mediaItem)
                p.prepare()
            } else if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                p.prepare()
            }
        }
    }

    private fun restoreLastStationOrStop() {
        val p = player ?: return
        serviceScope.launch {
            val restored = queueManager.restoreAndPlayLastStation(p)
            if (!restored) {
                widgetUpdater.pushStoppedWidgetUpdate()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    stopForeground(true)
                }
                stopSelf()
            }
        }
    }
}
