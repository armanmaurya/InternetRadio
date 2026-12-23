package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.model.AppPreferences
import com.armanmaurya.internetradio.domain.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.isSameVersionAs
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingSession
import com.armanmaurya.internetradio.domain.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.RecentRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.model.PlaybackSource
import com.armanmaurya.internetradio.domain.controller.PlayerController
import com.armanmaurya.internetradio.domain.controller.RecordingController
import kotlinx.coroutines.flow.first
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.OtherSourceStatus
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOverlayHost
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.history.HistorySessionGrouping
import com.armanmaurya.internetradio.domain.usecase.recording.GetActiveRecordingsUseCase
import com.armanmaurya.internetradio.domain.usecase.recording.StartRecordingUseCase
import com.armanmaurya.internetradio.domain.usecase.recording.StopRecordingUseCase
import com.armanmaurya.internetradio.domain.usecase.player.PlayStationUseCase
import com.armanmaurya.internetradio.domain.usecase.player.TogglePlayPauseUseCase
import com.armanmaurya.internetradio.domain.usecase.player.PlayNextStationUseCase
import com.armanmaurya.internetradio.domain.usecase.player.PlayPreviousStationUseCase
import com.armanmaurya.internetradio.domain.usecase.player.SetSleepTimerUseCase
import com.armanmaurya.internetradio.domain.usecase.player.SetPlayerVolumeUseCase
import com.armanmaurya.internetradio.domain.usecase.player.StopPlaybackUseCase
import com.armanmaurya.internetradio.core.provider.SvgProxyProvider
import com.armanmaurya.internetradio.service.playback.engine.RetryStateTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.armanmaurya.internetradio.domain.controller.CastController
import com.armanmaurya.internetradio.domain.model.CastDevice
import com.armanmaurya.internetradio.domain.model.CastPlaybackState
import com.armanmaurya.internetradio.domain.usecase.cast.ConnectCastDeviceUseCase
import com.armanmaurya.internetradio.domain.usecase.cast.DisconnectCastDeviceUseCase

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val libraryRemovalCoordinator: LibraryRemovalCoordinator,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val playerController: PlayerController,
    private val castController: CastController,
    private val connectCastDeviceUseCase: ConnectCastDeviceUseCase,
    private val disconnectCastDeviceUseCase: DisconnectCastDeviceUseCase,
    private val playStationUseCase: PlayStationUseCase,
    private val togglePlayPauseUseCase: TogglePlayPauseUseCase,
    private val playNextStationUseCase: PlayNextStationUseCase,
    private val playPreviousStationUseCase: PlayPreviousStationUseCase,
    private val setSleepTimerUseCase: SetSleepTimerUseCase,
    private val setPlayerVolumeUseCase: SetPlayerVolumeUseCase,
    private val stopPlaybackUseCase: StopPlaybackUseCase,
    private val recentRepository: RecentRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: com.armanmaurya.internetradio.domain.repository.SettingsRepository,
    private val stationRepository: com.armanmaurya.internetradio.domain.repository.StationRepository,
    private val trackHistoryRepository: TrackHistoryRepository,
    private val recordingController: RecordingController,
    private val getActiveRecordingsUseCase: GetActiveRecordingsUseCase,
    private val startRecordingUseCase: StartRecordingUseCase,
    private val stopRecordingUseCase: StopRecordingUseCase,
    private val recordingRepository: com.armanmaurya.internetradio.domain.repository.RecordingRepository,
    private val lyricsRepository: com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository,
    private val playerLayoutRepository: com.armanmaurya.internetradio.domain.repository.PlayerLayoutRepository,
    retryStateTracker: RetryStateTracker
) : ViewModel() {

    val retryCountdown = retryStateTracker.retryCountdown
    val retryToastEvent = retryStateTracker.retryToastEvent

    val playbackSession = playerController.playbackSession
    val playbackState: StateFlow<PlaybackSession> get() = playbackSession
    
    sealed interface LyricsUiState {
        data object Loading : LyricsUiState
        data object NotAvailable : LyricsUiState
        /** Lyrics couldn't be fetched right now (rate limit or network); they may still exist. */
        data object Error : LyricsUiState
        data class Success(
            val plainLyrics: String?,
            val syncedLyrics: List<Lyrics.Line>?,
            val lyrics: Lyrics? = null,
            val allCandidates: List<Lyrics> = emptyList(),
            val activeProviderId: String? = lyrics?.providerInfo?.id
        ) : LyricsUiState {
            constructor(lyrics: Lyrics, allCandidates: List<Lyrics> = emptyList()) : this(
                lyrics.plainLyrics?.takeIf { it.isNotBlank() } ?: lyrics.toPlainContent().takeIf { it.isNotBlank() },
                lyrics.syncedLyrics,
                lyrics,
                allCandidates,
                lyrics.providerInfo.id
            )
        }
    }

    private val customLyricsQuery = kotlinx.coroutines.flow.MutableStateFlow<LyricsQuery?>(null)
    private val selectedLyricsProviderId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    private data class TrackInfo(
        val track: String?,
        val cleanTrack: String?,
        val cleanArtist: String?
    )

    private data class LyricsRequestData(
        val track: String?,
        val cleanTrack: String?,
        val cleanArtist: String?,
        val isFetching: Boolean,
        val customQuery: LyricsQuery?,
        val selectedProviderId: String?
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val lyricsUiState: StateFlow<LyricsUiState> = combine(
        playbackSession.map {
            TrackInfo(it.currentTrack, it.cleanTrackName, it.cleanArtistName)
        }.distinctUntilChanged(),
        playerController.isFetchingArtwork,
        customLyricsQuery,
        selectedLyricsProviderId
    ) { trackInfo, isFetching, customQuery, selectedProviderId ->
        LyricsRequestData(trackInfo.track, trackInfo.cleanTrack, trackInfo.cleanArtist, isFetching, customQuery, selectedProviderId)
    }
        .flatMapLatest { data ->
            flow {
                val effectiveTrack = data.customQuery?.trackTitle ?: data.cleanTrack ?: data.track
                val effectiveArtist = if (data.customQuery != null) data.customQuery.artistName else data.cleanArtist

                if (effectiveTrack.isNullOrBlank()) {
                    emit(LyricsUiState.NotAvailable)
                } else if (data.isFetching && data.customQuery == null) {
                    emit(LyricsUiState.Loading)
                } else {
                    emit(LyricsUiState.Loading)
                    val query = LyricsQuery(effectiveTrack, effectiveArtist)
                    val searchResult = lyricsRepository.search(query)
                    if (searchResult is LyricsSearchResult.Unavailable) {
                        emit(LyricsUiState.Error)
                        return@flow
                    }

                    val candidates = (searchResult as? LyricsSearchResult.Found)?.candidates.orEmpty()
                    val chosenLyrics = if (data.selectedProviderId != null) {
                        val matching = candidates.firstOrNull { it.providerInfo.id.equals(data.selectedProviderId, ignoreCase = true) }
                        matching ?: lyricsRepository.getFromProvider(data.selectedProviderId, query)
                    } else {
                        (searchResult as? LyricsSearchResult.Found)?.selected
                    }

                    if (chosenLyrics != null) {
                        val stationUuid = playbackSession.value.currentStation?.stationUuid
                        val currentTitle = effectiveTrack
                        if (stationUuid != null && currentTitle != null && chosenLyrics.locator != null) {
                            trackHistoryRepository.updateLyricsLocatorByTitle(stationUuid, currentTitle, chosenLyrics.locator)
                        }
                        val allCandidates = if (candidates.none { it.providerInfo.id.equals(chosenLyrics.providerInfo.id, ignoreCase = true) }) {
                            candidates + chosenLyrics
                        } else {
                            candidates
                        }
                        emit(LyricsUiState.Success(chosenLyrics, allCandidates))
                    } else {
                        emit(LyricsUiState.NotAvailable)
                    }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LyricsUiState.Loading
        )

    val lyricsState: StateFlow<LyricsUiState> get() = lyricsUiState

    suspend fun getLyricsForHistoryTrack(track: TrackHistoryEntity): Lyrics? {
        val locator = track.lyricsLocator
        if (!locator.isNullOrBlank()) {
            val byLocator = lyricsRepository.getByLocator(locator)
            if (byLocator != null) return byLocator
        }
        val result = lyricsRepository.search(LyricsQuery(track.trackTitle, track.artist))
        return (result as? LyricsSearchResult.Found)?.selected
    }

    fun searchLyrics(trackTitle: String, artistName: String?) {
        val trimmedTitle = trackTitle.trim()
        val trimmedArtist = artistName?.trim()?.takeIf { it.isNotBlank() }
        if (trimmedTitle.isNotBlank()) {
            customLyricsQuery.value = LyricsQuery(trimmedTitle, trimmedArtist)
        }
    }

    fun selectLyricsProvider(providerId: String?) {
        selectedLyricsProviderId.value = if (providerId.isNullOrBlank() || providerId.equals("auto", ignoreCase = true)) {
            null
        } else {
            providerId
        }
    }

    fun resetLyricsQuery() {
        customLyricsQuery.value = null
        selectedLyricsProviderId.value = null
    }

    fun getAllLyricsProviders(): List<com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo> {
        return lyricsRepository.getProviders()
    }

    val activeSessions = getActiveRecordingsUseCase()

    val isCurrentStationRecording = combine(playbackSession.map { it.currentStation }, activeSessions) { station, sessions ->
        station != null && sessions.containsKey(station.stationUuid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentRecordingDuration = combine(playbackSession.map { it.currentStation }, activeSessions) { station, sessions ->
        if (station != null) sessions[station.stationUuid] else null
    }.flatMapLatest { session ->
        session?.durationSeconds ?: kotlinx.coroutines.flow.flowOf(0L)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val amplitude = playerController.amplitude
    val audioFrame = playerController.audioFrame
    val recordingSavedEvent = recordingController.recordingSavedEvent

    val discoveredCastDevices = castController.discoveredDevices
    val connectedCastDevice = castController.connectedDevice
    val castPlaybackState = castController.playbackState
    val castVolume = castController.volume

    val currentPosition: Long
        get() = playerController.currentPosition

    @OptIn(ExperimentalCoroutinesApi::class)
    val isFavorite = playbackSession
        .map { it.currentStation?.stationUuid }
        .distinctUntilChanged()
        .flatMapLatest { uuid ->
            if (uuid == null) flowOf(false)
            else libraryRepository.isStationInLibrary(uuid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** One query result: the rows loaded with a window of [window] rows. */
    private data class HistoryPage(
        val rows: List<com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity>,
        val window: Int
    ) {
        // A full window means older rows may exist, so the oldest loaded session may be cut off.
        val mayHaveMore: Boolean get() = rows.size >= window
    }

    // Number of history rows currently loaded; grows by HISTORY_PAGE_SIZE as the list is scrolled
    // and resets when the station changes, so we never load a station's whole history at once.
    private val historyWindow = kotlinx.coroutines.flow.MutableStateFlow(HISTORY_PAGE_SIZE)
    private var lastHistoryPage: HistoryPage? = null
    // Visible row count when a load-more started; null when no load-more is in progress.
    private var loadMoreFromVisibleCount: Int? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val trackHistory = playbackSession
        .map { it.currentStation?.stationUuid }
        .distinctUntilChanged()
        .flatMapLatest { uuid ->
            historyWindow.value = HISTORY_PAGE_SIZE
            loadMoreFromVisibleCount = null
            if (uuid == null) flowOf(HistoryPage(emptyList(), HISTORY_PAGE_SIZE))
            else historyWindow.flatMapLatest { window ->
                trackHistoryRepository.getTrackHistory(uuid, window).map { HistoryPage(it, window) }
            }
        }
        .map { page ->
            lastHistoryPage = page
            // Hide the oldest session while it may still continue beyond the loaded rows, so its
            // header never shows partial track counts and durations.
            val visible = if (page.mayHaveMore) {
                HistorySessionGrouping.dropTrailingSession(page.rows)
            } else {
                page.rows
            }
            continueLoadMoreIfNeeded(page, visible.size)
            visible
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Loads older track history. Keeps loading until a new complete session becomes visible. */
    fun loadMoreHistory() {
        if (loadMoreFromVisibleCount != null) return
        val page = lastHistoryPage ?: return
        if (!page.mayHaveMore || page.window != historyWindow.value) return
        loadMoreFromVisibleCount = trackHistory.value.size
        historyWindow.value = page.window + HISTORY_PAGE_SIZE
    }

    private fun continueLoadMoreIfNeeded(page: HistoryPage, visibleCount: Int) {
        val from = loadMoreFromVisibleCount ?: return
        if (page.window != historyWindow.value) return // stale result from a smaller window
        if (visibleCount > from || !page.mayHaveMore) {
            loadMoreFromVisibleCount = null
        } else {
            // The new rows all belong to the still-hidden trailing session; fetch another page.
            historyWindow.value = page.window + HISTORY_PAGE_SIZE
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val savedTracks = playbackSession
        .map { it.currentStation?.stationUuid }
        .distinctUntilChanged()
        .flatMapLatest { uuid ->
            if (uuid == null) flowOf(emptyList())
            else trackHistoryRepository.getStarredTracks(uuid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val stationRecordings = kotlinx.coroutines.flow.combine(
        playbackSession.map { it.currentStation?.name }.distinctUntilChanged(),
        recordingRepository.recordingsChangedEvent.onStart { emit(Unit) }
    ) { stationName, _ -> 
        stationName
    }.flatMapLatest { stationName ->
        if (stationName == null) flowOf(emptyList())
        else flowOf(recordingRepository.getRecordingsForStation(stationName))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private data class BasePlayerState(
        val session: PlaybackSession,
        val isBuffering: Boolean,
        val isError: Boolean,
        val isFetchingArtwork: Boolean,
        val amplitude: Float
    )

    private data class CastState(
        val connectedDevice: CastDevice?,
        val playbackState: CastPlaybackState,
        val volume: Float
    )

    private data class RecordingState(
        val isRecording: Boolean,
        val duration: Long,
        val activeSessions: Map<String, RecordingSession>
    )

    private data class HistoryUiState(
        val history: List<com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity>,
        val saved: List<com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity>
    )

    private val historyUiFlow = combine(
        trackHistory,
        savedTracks
    ) { history, saved ->
        HistoryUiState(history, saved)
    }

    private data class ExtraUiState(
        val retry: Int?,
        val lyrics: LyricsUiState,
        val historyUi: HistoryUiState,
        val recordings: List<RecordingFile>?,
        val selectedProviderId: String?,
        val customQuery: LyricsQuery?
    )

    private val basePlayerFlow = combine(
        playbackSession,
        playerController.isBuffering,
        playerController.isError,
        playerController.isFetchingArtwork,
        playerController.amplitude
    ) { session, isBuffering, isError, isFetchingArtwork, amplitude ->
        BasePlayerState(session, isBuffering, isError, isFetchingArtwork, amplitude)
    }

    private val castStateFlow = combine(
        connectedCastDevice,
        castPlaybackState,
        castVolume
    ) { device, playbackState, volume ->
        CastState(device, playbackState, volume.toFloat())
    }

    private val recordingStateFlow = combine(
        isCurrentStationRecording,
        currentRecordingDuration,
        activeSessions
    ) { isRec, duration, sessions ->
        RecordingState(isRec, duration, sessions)
    }

    private data class LyricsOptionsState(
        val lyrics: LyricsUiState,
        val selectedProviderId: String?,
        val customQuery: LyricsQuery?
    )

    private val lyricsAndOptionsFlow = combine(
        lyricsUiState,
        selectedLyricsProviderId,
        customLyricsQuery
    ) { lyrics, providerId, customQuery ->
        LyricsOptionsState(lyrics, providerId, customQuery)
    }

    private val extraUiFlow = combine(
        retryCountdown,
        lyricsAndOptionsFlow,
        historyUiFlow,
        stationRecordings
    ) { retry, lyricsOptions, historyUi, recordings ->
        ExtraUiState(
            retry = retry,
            lyrics = lyricsOptions.lyrics,
            historyUi = historyUi,
            recordings = recordings,
            selectedProviderId = lyricsOptions.selectedProviderId,
            customQuery = lyricsOptions.customQuery
        )
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        basePlayerFlow,
        castStateFlow,
        recordingStateFlow,
        isFavorite,
        extraUiFlow
    ) { base, cast, rec, fav, extra ->
        val session = base.session
        val isCasting = cast.connectedDevice != null
        val effectiveIsPlaying = if (isCasting) cast.playbackState.isPlaying else session.isPlaying
        val effectiveIsLoading = if (isCasting) cast.playbackState.isBuffering else base.isBuffering
        val hasNext = session.currentPlaylist.size > 1
        val hasPrevious = session.currentPlaylist.size > 1

        val isCurrentTrackStarred = extra.historyUi.saved.any { saved ->
            val trackName = session.displayTrackName
            !trackName.isNullOrBlank() && (
                saved.trackTitle.trim().equals(trackName.trim(), ignoreCase = true) ||
                (saved.rawTrackTitle.isNotBlank() && session.rawTrackName != null && saved.rawTrackTitle.trim().equals(session.rawTrackName.trim(), ignoreCase = true))
            )
        }

        PlayerUiState(
            currentStation = session.currentStation,
            currentPlaylist = session.currentPlaylist,
            currentPlaylistIndex = session.currentPlaylistIndex,
            currentTrack = session.currentTrack,
            cleanTrackName = session.cleanTrackName,
            cleanArtistName = session.cleanArtistName,
            rawTrackName = session.rawTrackName,
            trackStartTime = session.trackStartTime,
            trackCoverArtUri = session.trackCoverArtUri,
            isFetchingArtwork = base.isFetchingArtwork,
            isPlaying = effectiveIsPlaying,
            isLoading = effectiveIsLoading,
            isError = base.isError,
            hasNext = hasNext,
            hasPrevious = hasPrevious,
            volume = session.volume,
            sleepTimerEndTime = session.sleepTimerEndTime?.takeIf { it > System.currentTimeMillis() },
            sleepTimerTotalDuration = if (session.sleepTimerEndTime != null && session.sleepTimerEndTime > System.currentTimeMillis()) session.sleepTimerTotalDuration else 0L,
            lyricsSyncOffsetMs = session.lyricsSyncOffsetMs,
            streamCodec = session.streamCodec,
            streamBitrate = session.streamBitrate,
            isFavorite = fav,
            isRecording = rec.isRecording,
            recordingDuration = rec.duration,
            activeSessions = rec.activeSessions,
            connectedCastDevice = cast.connectedDevice,
            isCasting = isCasting,
            castVolume = cast.volume,
            amplitude = base.amplitude,
            retryCountdown = extra.retry,
            lyricsUiState = extra.lyrics,
            trackHistory = extra.historyUi.history,
            savedTracks = extra.historyUi.saved,
            isCurrentTrackStarred = isCurrentTrackStarred,
            stationRecordings = extra.recordings,
            sessionActiveDurationMs = session.sessionActiveDurationMs,
            sessionResumeTimeMs = session.sessionResumeTimeMs,
            playbackSource = session.playbackSource,
            selectedLyricsProviderId = extra.selectedProviderId,
            customLyricsQueryTitle = extra.customQuery?.trackTitle,
            customLyricsQueryArtist = extra.customQuery?.artistName
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlayerUiState()
    )

    init {
        playbackSession
            .map { Triple(it.currentStation?.stationUuid, it.currentTrack, it.cleanTrackName) }
            .distinctUntilChanged()
            .onEach {
                customLyricsQuery.value = null
                selectedLyricsProviderId.value = null
            }
            .launchIn(viewModelScope)
        kotlinx.coroutines.flow.combine(
            playbackSession.map { it.currentStation }.distinctUntilChanged { old, new -> old?.stationUuid == new?.stationUuid },
            connectedCastDevice
        ) { station, device ->
            if (station != null && device != null) {
                val proxyFavicon = if (station.favicon.endsWith(".svg", true)) {
                    SvgProxyProvider.createProxyUri(context, station.favicon)
                } else {
                    station.favicon
                }
                castController.load(
                    url = station.urlResolved,
                    contentType = "audio/mpeg",
                    title = station.name,
                    thumbnailUrl = proxyFavicon
                )
            }
        }.launchIn(viewModelScope)
        
        var wasCasting = false
        connectedCastDevice
            .onEach { device ->
                val isCasting = device != null
                if (isCasting) playerController.setVolume(0f)
                if (wasCasting && !isCasting) {
                    val station = playbackSession.value.currentStation
                    playerController.setVolume(station?.volumeLevel ?: 1f)
                    if (station != null) {
                        playerController.play(listOf(station), 0, playWhenReady = true)
                    }
                }
                wasCasting = isCasting
            }
            .launchIn(viewModelScope)
    }

    fun deleteRecording(recording: com.armanmaurya.internetradio.domain.model.RecordingFile) {
        viewModelScope.launch {
            recordingRepository.deleteRecording(recording)
        }
    }

    fun toggleFavorite() {
        val session = playbackSession.value
        val station = session.currentStation ?: return
        viewModelScope.launch {
            if (isFavorite.value) {
                libraryRemovalCoordinator.requestRemoval(station.stationUuid)
            } else {
                val codecToSave = session.streamCodec ?: station.codec
                val bitrateToSave = session.streamBitrate ?: station.bitrate
                val currentVolume = if (connectedCastDevice.value == null) session.volume else 1.0f
                val stationToSave = station.copy(
                    codec = codecToSave,
                    bitrate = bitrateToSave,
                    volumeLevel = station.volumeLevel ?: currentVolume
                )
                libraryRepository.addStationToLibrary(stationToSave)
                playerController.updateCurrentStation(stationToSave)
            }
        }
    }

    private val _permissionRequestEvent = kotlinx.coroutines.flow.MutableSharedFlow<RadioStation>()
    val permissionRequestEvent = _permissionRequestEvent.asSharedFlow()
    
    var pendingRecordingStation: RadioStation? = null

    fun stopRecording(uuid: String) {
        stopRecordingUseCase(uuid)
    }

    fun proceedWithRecording() {
        pendingRecordingStation?.let {
            startRecordingUseCase(it)
            pendingRecordingStation = null
        }
    }

    fun toggleRecording(station: RadioStation? = playbackSession.value.currentStation) {
        val st = station ?: return
        if (activeSessions.value.containsKey(st.stationUuid)) {
            stopRecordingUseCase(st.stationUuid)
        } else {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val permissionStatus = androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS
                )
                if (permissionStatus == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    startRecordingUseCase(st)
                } else {
                    pendingRecordingStation = st
                    viewModelScope.launch {
                        _permissionRequestEvent.emit(st)
                    }
                }
            } else {
                startRecordingUseCase(st)
            }
        }
    }

    fun play(stations: List<RadioStation>, startIndex: Int, source: PlaybackSource = PlaybackSource.None) {
        val station = stations.getOrNull(startIndex) ?: return
        
        if (station.isSameVersionAs(playbackSession.value.currentStation)) {
            togglePlayPause()
            return
        }

        viewModelScope.launch {
            playStationUseCase(
                stations = stations,
                startIndex = startIndex,
                source = source,
                playWhenReady = true
            )
        }
    }

    @Volatile
    private var isShortcutPlaybackActive = false

    fun markShortcutPlaybackInitiated() {
        isShortcutPlaybackActive = true
    }

    private val _shortcutStationMissingEvent = kotlinx.coroutines.flow.MutableSharedFlow<Unit>()
    val shortcutStationMissingEvent = _shortcutStationMissingEvent.asSharedFlow()

    // Shortcuts only play library stations; one left behind by a removed station (on launchers that
    // ignore disabled shortcuts) reports it instead
    fun playFromShortcut(stationUuid: String) {
        markShortcutPlaybackInitiated()
        // play() pauses/resumes when this library version is already playing

        viewModelScope.launch {
            val prefs = settingsRepository.appPreferencesFlow.first()
            val libraryStations = getFilteredLibraryStations(prefs)
            val libraryIndex = libraryStations.indexOfFirst { it.stationUuid == stationUuid }

            if (libraryIndex != -1) {
                play(
                    stations = libraryStations,
                    startIndex = libraryIndex,
                    source = PlaybackSource.Library
                )
                return@launch
            }

            // In the library but hidden by the active filters
            val libraryStation = libraryRepository.getLibraryStationById(stationUuid)
            if (libraryStation != null) {
                play(
                    stations = listOf(libraryStation),
                    startIndex = 0,
                    source = PlaybackSource.None
                )
            } else {
                _shortcutStationMissingEvent.emit(Unit)
            }
        }
    }

    fun playIndex(index: Int) {
        playerController.playIndex(index)
    }

    fun next() {
        playNextStationUseCase()
    }

    fun previous() {
        playPreviousStationUseCase()
    }

    fun setLyricsSyncOffset(offsetMs: Long) {
        playerController.setLyricsSyncOffset(offsetMs)
    }

    fun togglePlayPause() {
        if (connectedCastDevice.value != null) {
            val state = castPlaybackState.value
            if (state.isPlaying || state.isBuffering) {
                castController.pause()
                playerController.pause()
            } else {
                castController.play()
                val station = playbackSession.value.currentStation
                if (station != null) {
                    playerController.play(listOf(station), 0, playWhenReady = true)
                }
            }
        } else {
            togglePlayPauseUseCase()
        }
    }

    fun stop() {
        if (connectedCastDevice.value != null) {
            castController.stop()
        }
        stopPlaybackUseCase()
    }

    fun setSleepTimer(durationMillis: Long) {
        setSleepTimerUseCase(durationMillis)
    }

    fun cancelSleepTimer() {
        setSleepTimerUseCase.cancel()
    }

    fun connectToCastDevice(device: CastDevice) {
        connectCastDeviceUseCase(device)
        playerController.setVolume(0f)
    }

    fun disconnectCastDevice() {
        disconnectCastDeviceUseCase()
        val station = playbackSession.value.currentStation
        playerController.setVolume(station?.volumeLevel ?: 1f)
        if (station != null) {
            playerController.play(listOf(station), 0)
        }
    }

    fun setCastVolume(volume: Float) {
        castController.setVolume(volume.toDouble())
    }

    fun setVolume(volume: Float) {
        if (connectedCastDevice.value != null) {
            setCastVolume(volume.coerceIn(0f, 1f))
        } else {
            setPlayerVolumeUseCase(volume)
        }
    }

    // Survives configuration changes (e.g. a language switch), so auto-play runs once per launch.
    private var hasCheckedAutoPlay = false

    fun autoPlayRecentStationIfEnabled() {
        if (hasCheckedAutoPlay) return
        hasCheckedAutoPlay = true
        viewModelScope.launch {
            delay(100)
            if (isShortcutPlaybackActive) return@launch
            val prefs = settingsRepository.appPreferencesFlow.first()
            if (!prefs.autoPlayOnStart) return@launch
            if (playbackSession.value.isPlaying || playbackSession.value.currentStation != null) return@launch

            val station = recentRepository.getAllRecent().first().firstOrNull() ?: return@launch
            val libraryStations = getFilteredLibraryStations(prefs)
            val libraryIndex = libraryStations.indexOfFirst { it.stationUuid == station.stationUuid }

            if (libraryIndex != -1) {
                play(libraryStations, libraryIndex, PlaybackSource.Library)
            } else {
                val recentStations = recentRepository.getAllRecent().first()
                val recentIndex = recentStations.indexOfFirst { it.stationUuid == station.stationUuid }.coerceAtLeast(0)
                play(recentStations, recentIndex, PlaybackSource.Recent)
            }
        }
    }

    private suspend fun getFilteredLibraryStations(prefs: AppPreferences): List<RadioStation> {
        val stations = when (prefs.librarySortOption) {
            LibrarySortOption.NAME_A_Z -> libraryRepository.getStationsByName().first()
            LibrarySortOption.NAME_Z_A -> libraryRepository.getStationsByNameDescending().first()
            LibrarySortOption.RECENTLY_PLAYED -> libraryRepository.getStationsByRecentlyPlayed().first()
            LibrarySortOption.LEAST_RECENTLY_PLAYED -> libraryRepository.getStationsByLeastRecentlyPlayed().first()
            LibrarySortOption.CUSTOM -> libraryRepository.getStationsByCustomOrder().first()
            LibrarySortOption.RECENTLY_ADDED -> libraryRepository.getAllStations().first()
            LibrarySortOption.OLDEST_ADDED -> libraryRepository.getStationsByOldestAdded().first()
        }

        return if (prefs.useFilterOnFavorites) {
            val hasCountryFilter = !prefs.selectedCountryCode.isNullOrBlank()
            val hasLanguageFilter = !prefs.selectedLanguage.isNullOrBlank()
            val hasTagFilter = prefs.selectedTags.isNotEmpty()

            if (!hasCountryFilter && !hasLanguageFilter && !hasTagFilter) {
                stations
            } else {
                stations.filter { s ->
                    val countryMatch = !hasCountryFilter || s.countryCode == prefs.selectedCountryCode
                    val languageMatch = !hasLanguageFilter || s.language == prefs.selectedLanguage
                    val tagsMatch = !hasTagFilter || prefs.selectedTags.any { it in s.tags }
                    countryMatch && languageMatch && tagsMatch
                }
            }
        } else {
            stations
        }
    }

    private companion object {
        const val HISTORY_PAGE_SIZE = 100
    }

    fun toggleTrackStarred(track: com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity) {
        viewModelScope.launch {
            trackHistoryRepository.toggleTrackStarred(track.stationUuid, track.trackTitle, !track.isStarred)
        }
    }

    fun toggleTrackStarred(trackTitle: String, isStarred: Boolean) {
        val stationUuid = playbackSession.value.currentStation?.stationUuid ?: return
        viewModelScope.launch {
            trackHistoryRepository.toggleTrackStarred(stationUuid, trackTitle, isStarred)
        }
    }

    val gridLayoutManager: PlayerLayoutManager<StationWidgetType> = PlayerLayoutManager(
        mode = com.armanmaurya.internetradio.domain.model.PlayerLayoutMode.STATION,
        scope = viewModelScope,
        repository = playerLayoutRepository,
        layoutsFlow = playerLayoutRepository.observeStationLayouts(),
        saveActive = playerLayoutRepository::saveStationLayout,
        createNew = { orientation, name, layout, authoredSpec ->
            playerLayoutRepository.createStationLayout(orientation, name, layout, authoredSpec, activate = true)
        },
        builtinPresets = PlayerGridPresets.stationPresets,
        createWithId = { orientation, id, name, layout, authoredSpec ->
            playerLayoutRepository.createStationLayout(orientation, name, layout, authoredSpec, activate = true, id = id)
        }
    )

    val customGridLayouts: StateFlow<Map<PlayerOrientation, PlayerGridLayout<StationWidgetType>>> =
        gridLayoutManager.customGridLayouts

    fun updateGridLayout(orientation: PlayerOrientation, layout: PlayerGridLayout<StationWidgetType>, authoredSpec: GridSpec) {
        gridLayoutManager.updateGridLayout(orientation, layout, authoredSpec)
    }

    /** Shared by the station and recording players. */
    fun setPlayerLayoutLocked(locked: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPlayerLayoutLocked(locked)
        }
    }

    fun resetGridLayout(orientation: PlayerOrientation) {
        gridLayoutManager.resetGridLayout(orientation)
    }

    val hasActiveStation: StateFlow<Boolean> = playbackSession
        .map { it.currentStation != null }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = playbackSession.value.currentStation != null
        )

    val otherStationStatus: StateFlow<OtherSourceStatus?> = combine(
        playbackSession.map { it.currentStation?.name to it.isPlaying }.distinctUntilChanged(),
        connectedCastDevice.map { it != null }.distinctUntilChanged(),
        castPlaybackState.map { it.isPlaying }.distinctUntilChanged()
    ) { (name, localPlaying), isCasting, castPlaying ->
        name?.let { OtherSourceStatus(name = it, isPlaying = if (isCasting) castPlaying else localPlaying) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    private val castVolumeFloat: StateFlow<Float> = castController.volume
        .map { it.toFloat() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = castController.volume.value.toFloat()
        )

    fun createStationData(
        overlayHost: PlayerOverlayHost,
        isEditMode: StateFlow<Boolean>,
        otherRecording: StateFlow<OtherSourceStatus?>,
        onCollapse: () -> Unit,
        onEditStation: (RadioStation) -> Unit,
        onSwitchToRecording: (() -> Unit)?
    ): StationPlayerData = StationPlayerData(
        session = playbackSession,
        isLoading = playerController.isBuffering,
        isFetchingArtwork = playerController.isFetchingArtwork,
        audioFrame = audioFrame,
        retryCountdown = retryCountdown,
        isFavorite = isFavorite,
        isRecording = isCurrentStationRecording,
        recordingDuration = currentRecordingDuration,
        connectedCastDevice = connectedCastDevice,
        discoveredCastDevices = discoveredCastDevices,
        castPlaybackState = castPlaybackState,
        castVolume = castVolumeFloat,
        stationRecordings = stationRecordings,
        otherRecording = otherRecording,
        isEditMode = isEditMode,
        getCurrentPosition = { currentPosition },
        lyricsRepository = lyricsRepository,
        trackHistoryRepository = trackHistoryRepository,
        overlayHost = overlayHost,
        onCollapse = onCollapse,
        onTogglePlayPause = ::togglePlayPause,
        onNext = ::next,
        onPrevious = ::previous,
        onPlayIndex = ::playIndex,
        onToggleFavorite = ::toggleFavorite,
        onEditStation = onEditStation,
        onToggleRecording = { toggleRecording() },
        onSetSleepTimer = ::setSleepTimer,
        onCancelSleepTimer = ::cancelSleepTimer,
        onVolumeChange = ::setVolume,
        onSyncOffsetChange = ::setLyricsSyncOffset,
        onConnectCastDevice = ::connectToCastDevice,
        onDisconnectCastDevice = ::disconnectCastDevice,
        onSwitchToRecording = onSwitchToRecording
    )
}
