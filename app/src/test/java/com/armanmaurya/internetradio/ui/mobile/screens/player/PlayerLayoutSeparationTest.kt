package com.armanmaurya.internetradio.ui.mobile.screens.player

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.domain.controller.ActivePlaybackMode
import com.armanmaurya.internetradio.domain.model.AudioSampleFrame
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import com.armanmaurya.internetradio.domain.model.PlaybackSession
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MINI_MODE_BAR_HEIGHT
import com.armanmaurya.internetradio.ui.mobile.screens.player.components.MiniModeSwitcherBar
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.OtherSourceStatus
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridContainer
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOverlayHost
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetRegistry
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationPlayerData
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetRegistry
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.WidgetCategory
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.rememberPlayerOverlayHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class PlayerLayoutSeparationTest {

    @get:Rule
    val compose = createComposeRule()

    private fun testStation() = RadioStation(
        changeUuid = "c1",
        stationUuid = "s1",
        name = "Indie Radio",
        url = "https://example.com/stream",
        urlResolved = "https://example.com/stream",
        homepage = "https://example.com",
        favicon = "",
        tags = listOf("indie"),
        country = "US",
        countryCode = "US",
        state = "",
        iso3166_2 = null,
        language = "English",
        languageCodes = listOf("eng"),
        votes = 10,
        lastChangeTime = "",
        codec = "MP3",
        bitrate = 128,
        lastCheckOk = true,
        lastCheckTime = "",
        lastCheckOkTime = "",
        lastLocalCheckTime = "",
        clickTimestamp = "",
        clickCount = 1,
        clickTrend = 0,
        sslError = false,
        geoLat = null,
        geoLong = null,
        geoDistance = null,
        hasExtendedInfo = false
    )

    private fun testRecording() = RecordingFile(
        fileName = "midnight_mix.mp3",
        file = File("/tmp/midnight_mix.mp3"),
        uri = Uri.parse("content://recordings/midnight_mix.mp3"),
        lastModified = 1_000L,
        sizeBytes = 2048L,
        durationMs = 60_000L,
        stationName = "Jazz FM"
    )

    @Test
    fun `station player renders expanded station controls independently`() {
        val station = testStation()
        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                currentTrack = "Artist - Song",
                                isPlaying = true
                            )
                        ),
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {}
                )
            }
        }

        compose.onNodeWithText("Indie Radio").assertIsDisplayed()
        compose.onNodeWithContentDescription("Record").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cast").assertIsDisplayed()
        compose.onAllNodesWithText("01:00").assertCountEquals(0)
    }

    @Test
    fun `recording player renders expanded recording controls independently`() {
        val recording = testRecording()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(recording, overlayHost) {
                    RecordingPlayerData(
                        currentRecording = MutableStateFlow(recording),
                        playlist = MutableStateFlow(listOf(recording)),
                        currentIndex = MutableStateFlow(0),
                        isPlaying = MutableStateFlow(true),
                        currentPositionMs = MutableStateFlow(15_000L),
                        durationMs = MutableStateFlow(60_000L),
                        overlayHost = overlayHost
                    )
                }
                RecordingPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {}
                )
            }
        }

        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("midnight_mix.mp3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Rewind 5 seconds").assertIsDisplayed()
        compose.onNodeWithContentDescription("Forward 5 seconds").assertIsDisplayed()
        compose.onNodeWithContentDescription("Enable infinite loop").assertIsDisplayed()
        compose.onAllNodesWithText("Indie Radio").assertCountEquals(0)
    }

    @Test
    fun `toggling between station and recording keeps local UI state isolated`() {
        val station = testStation()
        val recording = testRecording()
        var activeMode by mutableStateOf(ActivePlaybackMode.STATION)

        compose.setContent {
            MaterialTheme {
                val stateHolder = rememberSaveableStateHolder()
                AnimatedContent(
                    targetState = activeMode,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "testModeToggle",
                    modifier = Modifier.fillMaxSize()
                ) { mode ->
                    stateHolder.SaveableStateProvider(mode) {
                        if (mode == ActivePlaybackMode.STATION) {
                            val overlayHost = rememberPlayerOverlayHost()
                            val data = remember(station, overlayHost) {
                                StationPlayerData(
                                    session = MutableStateFlow(
                                        PlaybackSession(
                                            currentStation = station,
                                            currentPlaylist = listOf(station),
                                            currentPlaylistIndex = 0
                                        )
                                    ),
                                    overlayHost = overlayHost
                                )
                            }
                            StationPlayerContent(
                                isWidescreen = false,
                                data = data,
                                progress = { 1f },
                                onExpand = {}
                            )
                        } else {
                            val overlayHost = rememberPlayerOverlayHost()
                            val data = remember(recording, overlayHost) {
                                RecordingPlayerData(
                                    currentRecording = MutableStateFlow(recording),
                                    playlist = MutableStateFlow(listOf(recording)),
                                    currentIndex = MutableStateFlow(0),
                                    durationMs = MutableStateFlow(60_000L),
                                    overlayHost = overlayHost
                                )
                            }
                            RecordingPlayerContent(
                                isWidescreen = false,
                                data = data,
                                progress = { 1f },
                                onExpand = {}
                            )
                        }
                    }
                }
            }
        }

        // Open Sleep Timer dialog on Station
        compose.onNodeWithContentDescription("Sleep Timer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("15 min").assertIsDisplayed()

        // Toggle to Recording — Station's dialog is unmounted and Recording stays independent
        activeMode = ActivePlaybackMode.RECORDING
        compose.waitForIdle()
        compose.onNodeWithText("midnight_mix.mp3").assertIsDisplayed()
        compose.onAllNodesWithText("15 min").assertCountEquals(0)

        // Toggle back to Station — Station's Sleep Timer dialog state remains preserved
        activeMode = ActivePlaybackMode.STATION
        compose.waitForIdle()
        compose.onNodeWithText("15 min").assertIsDisplayed()
    }

    @Test
    fun `bottom mode switcher bar acts as toggle between station and recording`() {
        var activeMode by mutableStateOf(ActivePlaybackMode.STATION)

        compose.setContent {
            MaterialTheme {
                MiniModeSwitcherBar(
                    activeMode = activeMode,
                    stationName = "Indie Radio",
                    recordingName = "midnight_mix.mp3",
                    isStationPlaying = false,
                    isRecordingPlaying = false,
                    enabled = true,
                    onSelectMode = { activeMode = it }
                )
            }
        }

        compose.onNodeWithText("Indie Radio").assertIsDisplayed()
        compose.onNodeWithText("Indie Radio").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.RECORDING, activeMode)

        compose.onNodeWithText("midnight_mix.mp3").assertIsDisplayed()
        compose.onNodeWithText("midnight_mix.mp3").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.STATION, activeMode)
    }

    @Test
    fun `grid container enters edit mode on empty area long press and adds page`() {
        var layout by mutableStateOf(PlayerGridDefaults.defaultStationLayout(isWidescreen = false))
        val initialPages = layout.pageCount
        var isEditMode by mutableStateOf(false)

        compose.setContent {
            MaterialTheme {
                PlayerGridContainer(
                    layout = layout,
                    spec = PlayerGridDefaults.compactSpec(),
                    catalog = PlayerGridDefaults.stationCatalog,
                    isEditMode = isEditMode,
                    onEnterEditMode = { isEditMode = true },
                    onExitEditMode = { isEditMode = false },
                    onLayoutChange = { layout = it },
                    onResetLayout = { layout = PlayerGridDefaults.defaultStationLayout(isWidescreen = false) },
                    pagerUserScrollEnabled = true,
                    modifier = Modifier.fillMaxSize()
                ) { widget ->
                    androidx.compose.material3.Text(widget.type.name)
                }
            }
        }

        // Empty cell (col 1, row 0) is empty in defaultStationLayout (Collapse at 0,0; Timer at 2..3,0)
        compose.onRoot().performTouchInput {
            longClick(androidx.compose.ui.geometry.Offset(width * 0.25f, height * 0.04f))
        }
        compose.waitForIdle()

        compose.onNodeWithText("Customize Layout").assertIsDisplayed()
        compose.onNodeWithText("Add Widget").assertIsDisplayed()
        compose.onNodeWithText("Add Page").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(initialPages + 1, layout.pageCount)
        // Automatically navigated to the newly added empty page (which shows Remove Page action)
        compose.onNodeWithContentDescription("Remove Page").assertIsDisplayed()

        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Customize Layout").assertCountEquals(0)
    }

    @Test
    fun `holding and dragging grid widget moves it cleanly to target cell`() {
        var layout by mutableStateOf(PlayerGridDefaults.defaultStationLayout(isWidescreen = false))
        var isEditMode by mutableStateOf(false)

        compose.setContent {
            MaterialTheme {
                PlayerGridContainer(
                    layout = layout,
                    spec = PlayerGridDefaults.compactSpec(),
                    catalog = PlayerGridDefaults.stationCatalog,
                    isEditMode = isEditMode,
                    onEnterEditMode = { isEditMode = true },
                    onExitEditMode = { isEditMode = false },
                    onLayoutChange = { layout = it },
                    onResetLayout = { layout = PlayerGridDefaults.defaultStationLayout(isWidescreen = false) },
                    pagerUserScrollEnabled = true,
                    modifier = Modifier.fillMaxSize()
                ) { widget ->
                    androidx.compose.material3.Text(
                        text = widget.type.name,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Hold COLLAPSE (col 0, row 0) past long-press timeout, then drag right into empty (col 1, row 0)
        compose.onNodeWithText("COLLAPSE").performTouchInput {
            down(center)
            advanceEventTime(650L)
            moveBy(androidx.compose.ui.geometry.Offset(width * 1.2f, 0f))
            up()
        }
        compose.waitForIdle()

        org.junit.Assert.assertTrue(isEditMode)
        val movedCollapse = layout.items.first { it.id == "st_collapse" }
        org.junit.Assert.assertEquals(1, movedCollapse.col)
        org.junit.Assert.assertEquals(0, movedCollapse.row)
    }

    @Test
    fun `station lyrics, history, saved tracks, info and tall volume widgets render inside grid`() {
        val station = testStation()
        val saved = TrackHistoryEntity(
            id = 1L,
            stationUuid = station.stationUuid,
            trackTitle = "Saved Song Title",
            rawTrackTitle = "Saved Song Title",
            timestamp = 1_700_000_000_000L,
            isStarred = true
        )
        val history = TrackHistoryEntity(
            id = 2L,
            stationUuid = station.stationUuid,
            trackTitle = "Recent Played Track",
            rawTrackTitle = "Recent Played Track",
            timestamp = 1_700_000_010_000L,
            isStarred = false
        )
        val customLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("vol", StationWidgetType.VOLUME, page = 0, col = 0, row = 0, colSpan = 1, rowSpan = 3),
                PlacedWidget("saved", StationWidgetType.SAVED_TRACKS, page = 0, col = 1, row = 0, colSpan = 5, rowSpan = 3),
                PlacedWidget("lyrics", StationWidgetType.LYRICS, page = 0, col = 0, row = 3, colSpan = 6, rowSpan = 4),
                PlacedWidget("hist", StationWidgetType.TRACK_HISTORY, page = 0, col = 0, row = 7, colSpan = 6, rowSpan = 3),
                PlacedWidget("info", StationWidgetType.INFO, page = 0, col = 0, row = 10, colSpan = 6, rowSpan = 4)
            )
        )

        val fakeLyricsRepo = object : LyricsRepository {
            private val lyrics = Lyrics(
                plainLyrics = "Line one lyric",
                syncedLyrics = null,
                providerInfo = LyricsProviderInfo("lrclib", "LRCLIB", "https://lrclib.net"),
                trackTitle = "Track",
                artistName = "Artist"
            )

            override suspend fun search(query: LyricsQuery): LyricsSearchResult =
                LyricsSearchResult.Found(lyrics, listOf(lyrics))

            override suspend fun getFromProvider(providerId: String, query: LyricsQuery): Lyrics? = null

            override suspend fun getByLocator(locator: String): Lyrics? = null

            override fun getProviders(): List<LyricsProviderInfo> = emptyList()
        }
        val fakeHistoryRepo = object : TrackHistoryRepository {
            override suspend fun logTrack(stationUuid: String, trackTitle: String, rawTrackTitle: String): Long? = null
            override suspend fun updateTrackMetadata(id: Long, newTrackTitle: String, coverArtUrl: String?) = Unit
            override suspend fun updateLyricsLocator(id: Long, lyricsLocator: String?) = Unit
            override suspend fun updateLyricsLocatorByTitle(stationUuid: String, trackTitle: String, lyricsLocator: String?) = Unit
            override fun getTrackHistory(stationUuid: String, limit: Int): Flow<List<TrackHistoryEntity>> = flowOf(listOf(history))
            override suspend fun updateCoverArt(stationUuid: String, trackTitle: String, coverArtUrl: String) = Unit
            override fun getStarredTracks(stationUuid: String): Flow<List<TrackHistoryEntity>> = flowOf(listOf(saved))
            override suspend fun toggleTrackStarred(stationUuid: String, trackTitle: String, isStarred: Boolean) = Unit
            override suspend fun setTrackStarredById(id: Long, isStarred: Boolean) = Unit
            override suspend fun isTrackStarred(stationUuid: String, trackTitle: String): Boolean = false
            override suspend fun recordTrackListeningProgress(id: Long, endTimestamp: Long, addedDurationMs: Long) = Unit
            override suspend fun getAllTracksForStation(stationUuid: String): List<TrackHistoryEntity> = listOf(history)
            override suspend fun getAllStarredTracksForStation(stationUuid: String): List<StarredTrackEntity> = emptyList()
            override suspend fun removeStarredTracksForStation(stationUuid: String) = Unit
            override suspend fun importTracks(stationUuid: String, tracks: List<TrackHistoryEntity>) = Unit
            override suspend fun importStarredTracks(stationUuid: String, tracks: List<StarredTrackEntity>) = Unit
            override suspend fun getTrackTimestamps(stationUuid: String): List<Long> = emptyList()
            override suspend fun countTracksPerStation(): Map<String, Int> = emptyMap()
            override suspend fun countStarredTracksPerStation(): Map<String, Int> = emptyMap()
        }

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station.copy(tags = listOf("indie", "rock")),
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                currentTrack = "Artist - Track",
                                cleanTrackName = "Track",
                                cleanArtistName = "Artist",
                                volume = 0.65f
                            )
                        ),
                        lyricsRepository = fakeLyricsRepo,
                        trackHistoryRepository = fakeHistoryRepo,
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = customLayout
                )
            }
        }

        compose.waitForIdle()
        compose.onNodeWithText("65%").assertIsDisplayed()
        compose.onNodeWithText("Saved Song Title").assertIsDisplayed()
        compose.onNodeWithText("Line one lyric").assertIsDisplayed()
        compose.onNodeWithText("Recent Played Track").assertIsDisplayed()
    }

    @Test
    fun `recording adaptive note widget morphs from icon to inline pill and card`() {
        val recording = testRecording().copy(note = "Custom recording memo")
        var noteLayout by mutableStateOf(
            PlayerGridLayout(
                pageCount = 1,
                items = listOf(
                    PlacedWidget("note", RecordingWidgetType.NOTE, page = 0, col = 0, row = 0, colSpan = 4, rowSpan = 1)
                )
            )
        )

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(recording, overlayHost) {
                    RecordingPlayerData(
                        currentRecording = MutableStateFlow(recording),
                        playlist = MutableStateFlow(listOf(recording)),
                        currentIndex = MutableStateFlow(0),
                        durationMs = MutableStateFlow(60_000L),
                        isPlaying = MutableStateFlow(false),
                        overlayHost = overlayHost
                    )
                }
                RecordingPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = noteLayout
                )
            }
        }

        // 4x1 wide single-row displays note preview inline
        compose.waitForIdle()
        compose.onNodeWithText("Custom recording memo").assertIsDisplayed()

        // Resized to 4x3 card displays both "Note" header and note text
        noteLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("note", RecordingWidgetType.NOTE, page = 0, col = 0, row = 0, colSpan = 4, rowSpan = 3)
            )
        )
        compose.waitForIdle()
        compose.onNodeWithText("Note").assertIsDisplayed()
        compose.onNodeWithText("Custom recording memo").assertIsDisplayed()
    }

    @Test
    fun `waveform widget renders inside grid layout`() {
        val station = testStation()
        val waveLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("wave", StationWidgetType.WAVEFORM, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 2)
            )
        )

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                isPlaying = false
                            )
                        ),
                        audioFrame = MutableStateFlow(
                            AudioSampleFrame(
                                samples = floatArrayOf(0.35f, -0.35f),
                                sampleRate = 44_100,
                                channelCount = 2,
                                sequence = 1L
                            )
                        ),
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = waveLayout
                )
            }
        }

        compose.waitForIdle()
        org.junit.Assert.assertTrue(PlayerGridDefaults.stationCatalog.containsKey(StationWidgetType.WAVEFORM))
        org.junit.Assert.assertTrue(PlayerGridDefaults.recordingCatalog.containsKey(RecordingWidgetType.WAVEFORM))
    }

    @Test
    fun `bar visualizer widget renders inside grid layout`() {
        val station = testStation()
        val barLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("bar", StationWidgetType.BAR_VISUALIZER, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 2)
            )
        )
        val samples = FloatArray(1024) { i ->
            kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / 44_100.0).toFloat() * 0.6f
        }

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                isPlaying = true
                            )
                        ),
                        audioFrame = MutableStateFlow(
                            AudioSampleFrame(
                                samples = samples,
                                sampleRate = 44_100,
                                channelCount = 2,
                                sequence = 1L
                            )
                        ),
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = barLayout
                )
            }
        }

        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        org.junit.Assert.assertTrue(PlayerGridDefaults.stationCatalog.containsKey(StationWidgetType.BAR_VISUALIZER))
        org.junit.Assert.assertTrue(PlayerGridDefaults.recordingCatalog.containsKey(RecordingWidgetType.BAR_VISUALIZER))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `swiping away dual mode mini player closes sheet stops both and reappears on replay`() {
        var hasStation by mutableStateOf(false)
        var hasRecording by mutableStateOf(false)
        var stationStops = 0
        var recordingStops = 0
        lateinit var scaffoldState: BottomSheetScaffoldState

        compose.setContent {
            MaterialTheme {
                scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberStandardBottomSheetState(
                        initialValue = SheetValue.Hidden,
                        skipHiddenState = false
                    )
                )
                val peekHeight = if (hasStation || hasRecording) 72.dp else 0.dp
                val progress by rememberPlayerSheetProgress(scaffoldState, 0.dp)

                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = peekHeight,
                    sheetDragHandle = null,
                    sheetContent = {
                        PlayerSheetDismissContainer(
                            scaffoldState = scaffoldState,
                            progress = { progress },
                            hasStation = hasStation,
                            hasRecording = hasRecording,
                            effectiveMode = ActivePlaybackMode.RECORDING,
                            bottomInset = 0.dp,
                            extraMiniHeight = 0.dp,
                            onStopStation = {
                                stationStops++
                                hasStation = false
                            },
                            onStopRecording = {
                                recordingStops++
                                hasRecording = false
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                                    .testTag("mini_player_body")
                            ) {
                                Text("Active Player Content")
                            }
                        }
                    }
                ) {
                    Text("Home Content")
                }
            }
        }

        // Play both station and recording -> sheet opens
        hasStation = true
        hasRecording = true
        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.PartiallyExpanded, scaffoldState.bottomSheetState.currentValue)
        compose.onNodeWithText("Active Player Content").assertIsDisplayed()

        // Swipe horizontally to dismiss -> sheet closes and BOTH stop
        compose.onNodeWithTag("mini_player_body").performTouchInput { swipeRight() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.Hidden, scaffoldState.bottomSheetState.currentValue)
        org.junit.Assert.assertFalse(hasStation)
        org.junit.Assert.assertFalse(hasRecording)
        org.junit.Assert.assertEquals(1, stationStops)
        org.junit.Assert.assertEquals(1, recordingStops)

        // Play station again -> sheet reappears cleanly
        hasStation = true
        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.PartiallyExpanded, scaffoldState.bottomSheetState.currentValue)
        compose.onNodeWithText("Active Player Content").assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `hiding dual mode sheet stops both sources so replaying reopens sheet`() {
        var hasStation by mutableStateOf(true)
        var hasRecording by mutableStateOf(true)
        var stationStops = 0
        var recordingStops = 0
        lateinit var scaffoldState: BottomSheetScaffoldState
        lateinit var scope: CoroutineScope

        compose.setContent {
            MaterialTheme {
                scope = rememberCoroutineScope()
                scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberStandardBottomSheetState(
                        initialValue = SheetValue.PartiallyExpanded,
                        skipHiddenState = false
                    )
                )
                val peekHeight = if (hasStation || hasRecording) 72.dp else 0.dp
                val progress by rememberPlayerSheetProgress(scaffoldState, 0.dp)

                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = peekHeight,
                    sheetDragHandle = null,
                    sheetContent = {
                        PlayerSheetDismissContainer(
                            scaffoldState = scaffoldState,
                            progress = { progress },
                            hasStation = hasStation,
                            hasRecording = hasRecording,
                            effectiveMode = ActivePlaybackMode.STATION,
                            bottomInset = 0.dp,
                            extraMiniHeight = 0.dp,
                            onStopStation = {
                                stationStops++
                                hasStation = false
                            },
                            onStopRecording = {
                                recordingStops++
                                hasRecording = false
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                            ) {
                                Text("Active Player Content")
                            }
                        }
                    }
                ) {
                    Text("Home Content")
                }
            }
        }

        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.PartiallyExpanded, scaffoldState.bottomSheetState.currentValue)

        // Simulate vertical drag-to-hide when both sources are active
        scope.launch { scaffoldState.bottomSheetState.hide() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.Hidden, scaffoldState.bottomSheetState.currentValue)
        org.junit.Assert.assertFalse(hasStation)
        org.junit.Assert.assertFalse(hasRecording)
        org.junit.Assert.assertEquals(1, stationStops)
        org.junit.Assert.assertEquals(1, recordingStops)

        // Replay recording -> sheet reappears
        hasRecording = true
        compose.waitForIdle()
        org.junit.Assert.assertEquals(SheetValue.PartiallyExpanded, scaffoldState.bottomSheetState.currentValue)
        compose.onNodeWithText("Active Player Content").assertIsDisplayed()
    }

    @Test
    fun `pager indicator is always shown even on single page and has reserved space below grid`() {
        val spec = PlayerGridDefaults.compactSpec()
        var layout by mutableStateOf(
            PlayerGridLayout(
                pageCount = 1,
                items = listOf(
                    PlacedWidget(
                        id = "bottom_widget",
                        type = StationWidgetType.PLAY_PAUSE,
                        page = 0,
                        col = 0,
                        row = spec.rows - 1,
                        colSpan = 2,
                        rowSpan = 1
                    )
                )
            )
        )

        compose.setContent {
            MaterialTheme {
                PlayerGridContainer(
                    layout = layout,
                    spec = spec,
                    catalog = PlayerGridDefaults.stationCatalog,
                    isEditMode = false,
                    onEnterEditMode = {},
                    onExitEditMode = {},
                    onLayoutChange = { layout = it },
                    onResetLayout = {},
                    pagerUserScrollEnabled = true,
                    modifier = Modifier.fillMaxSize()
                ) { widget ->
                    Text(
                        text = widget.id,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("player_grid_page_indicator").assertIsDisplayed()
        val indicatorBoundsSingle = compose.onNodeWithTag("player_grid_page_indicator").getUnclippedBoundsInRoot()
        val widgetBoundsSingle = compose.onNodeWithText("bottom_widget").getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue(
            "Bottom widget (${widgetBoundsSingle.bottom}) should sit above indicator (${indicatorBoundsSingle.top})",
            widgetBoundsSingle.bottom <= indicatorBoundsSingle.top
        )

        // Adding a second page keeps the bottom widget's height and position stable
        layout = layout.copy(pageCount = 2)
        compose.waitForIdle()
        val indicatorBoundsMulti = compose.onNodeWithTag("player_grid_page_indicator").getUnclippedBoundsInRoot()
        val widgetBoundsMulti = compose.onNodeWithText("bottom_widget").getUnclippedBoundsInRoot()
        org.junit.Assert.assertEquals(widgetBoundsSingle.top, widgetBoundsMulti.top)
        org.junit.Assert.assertEquals(widgetBoundsSingle.bottom, widgetBoundsMulti.bottom)
        org.junit.Assert.assertTrue(widgetBoundsMulti.bottom <= indicatorBoundsMulti.top)
    }

    @Test
    fun `fluid grid adapts cell count so widgets never squash on short screens or over-stretch on large tablets`() {
        val singleCellLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("short_cell", StationWidgetType.COLLAPSE, page = 0, col = 0, row = 0, colSpan = 1, rowSpan = 1)
            )
        )
        var containerHeightDp by mutableStateOf(300.dp)
        var containerWidthDp by mutableStateOf(360.dp)

        compose.setContent {
            MaterialTheme {
                Box(modifier = Modifier.requiredSize(width = containerWidthDp, height = containerHeightDp)) {
                    val fluidSpec = PlayerGridDefaults.gridSpecFor(containerWidthDp, containerHeightDp)
                    PlayerGridContainer(
                        layout = singleCellLayout,
                        spec = fluidSpec,
                        catalog = PlayerGridDefaults.stationCatalog,
                        isEditMode = false,
                        onEnterEditMode = {},
                        onExitEditMode = {},
                        onLayoutChange = {},
                        onResetLayout = {},
                        pagerUserScrollEnabled = true,
                        modifier = Modifier.fillMaxSize()
                    ) { widget ->
                        Text(widget.id, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }

        compose.waitForIdle()
        val shortBounds = compose.onNodeWithText("short_cell").getUnclippedBoundsInRoot()
        val shortCellH = shortBounds.bottom - shortBounds.top
        org.junit.Assert.assertTrue(
            "Expected un-squashed widget height >= 48dp on 300dp short screen, got $shortCellH",
            shortCellH >= 48.dp
        )

        // Switch to tablet landscape bounds: fluid columns/rows keep 1x1 cell near ~55-64dp instead of ballooning
        containerWidthDp = 1280.dp
        containerHeightDp = 800.dp
        compose.waitForIdle()
        val tabletBounds = compose.onNodeWithText("short_cell").getUnclippedBoundsInRoot()
        val tabletCellW = tabletBounds.right - tabletBounds.left
        val tabletCellH = tabletBounds.bottom - tabletBounds.top
        org.junit.Assert.assertTrue("Expected tablet 1x1 width <= 64dp, got $tabletCellW", tabletCellW <= 64.dp)
        org.junit.Assert.assertTrue("Expected tablet 1x1 height <= 64dp, got $tabletCellH", tabletCellH <= 64.dp)
    }

    @Test
    fun `optional mode switcher grid widget toggles between station and recording when both exist`() {
        val station = testStation()
        val recording = testRecording()
        var activeMode by mutableStateOf(ActivePlaybackMode.STATION)
        val otherRecordingFlow = MutableStateFlow<OtherSourceStatus?>(null)

        val stationModeLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("mode", StationWidgetType.MODE_SWITCHER, page = 0, col = 0, row = 0, colSpan = 2, rowSpan = 1)
            )
        )
        val recordingModeLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("mode", RecordingWidgetType.MODE_SWITCHER, page = 0, col = 0, row = 0, colSpan = 2, rowSpan = 1)
            )
        )

        compose.setContent {
            MaterialTheme {
                if (activeMode == ActivePlaybackMode.STATION) {
                    val overlayHost = rememberPlayerOverlayHost()
                    val data = remember(station, overlayHost) {
                        StationPlayerData(
                            session = MutableStateFlow(
                                PlaybackSession(
                                    currentStation = station,
                                    currentPlaylist = listOf(station),
                                    currentPlaylistIndex = 0
                                )
                            ),
                            otherRecording = otherRecordingFlow,
                            overlayHost = overlayHost,
                            onSwitchToRecording = { activeMode = ActivePlaybackMode.RECORDING }
                        )
                    }
                    StationPlayerContent(
                        isWidescreen = false,
                        data = data,
                        progress = { 1f },
                        onExpand = {},
                        gridLayout = stationModeLayout
                    )
                } else {
                    val overlayHost = rememberPlayerOverlayHost()
                    val data = remember(recording, station, overlayHost) {
                        RecordingPlayerData(
                            currentRecording = MutableStateFlow(recording),
                            playlist = MutableStateFlow(listOf(recording)),
                            currentIndex = MutableStateFlow(0),
                            durationMs = MutableStateFlow(60_000L),
                            otherStation = MutableStateFlow(OtherSourceStatus(station.name, isPlaying = false)),
                            overlayHost = overlayHost,
                            onSwitchToStation = { activeMode = ActivePlaybackMode.STATION }
                        )
                    }
                    RecordingPlayerContent(
                        isWidescreen = false,
                        data = data,
                        progress = { 1f },
                        onExpand = {},
                        gridLayout = recordingModeLayout
                    )
                }
            }
        }

        // Disabled when only station is active -> clicking Recording does not switch
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Recording").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.STATION, activeMode)

        // When recording becomes active, clicking Recording switches mode and Recording's widget switches back
        otherRecordingFlow.value = OtherSourceStatus(name = recording.fileName, isPlaying = false)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Recording").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.RECORDING, activeMode)

        compose.onNodeWithContentDescription("Radio").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.STATION, activeMode)
    }

    @Test
    fun `edit mode shows layout selector and backup menu inside player sheet`() {
        val spec = PlayerGridDefaults.compactSpec()
        val defaultLayout = PlayerGridDefaults.defaultStationLayout(spec)
        val savedList = listOf(
            com.armanmaurya.internetradio.domain.model.SavedPlayerLayout(
                id = "preset-a",
                name = "Studio",
                mode = com.armanmaurya.internetradio.domain.model.PlayerLayoutMode.STATION,
                portrait = defaultLayout,
                landscape = defaultLayout,
                updatedAt = 100L
            )
        )
        var selectedId by mutableStateOf<String?>("preset-a")
        var importedCalled = false
        var exportAllCalled = false
        var duplicated: Pair<String?, String>? = null

        val controller = com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerLayoutUiController(
            savedLayouts = savedList,
            activeLayoutId = selectedId,
            onSelectLayout = { selectedId = it },
            onRenameLayout = { _, _ -> },
            onDuplicateLayout = { id, name -> duplicated = id to name },
            onCreateLayout = {},
            onDeleteLayout = {},
            onExportAllLayouts = { exportAllCalled = true },
            onExportSavedLayout = {},
            onImportLayouts = { importedCalled = true },
            builtinPresets = listOf(
                com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinPresetUiItem(
                    entityId = "preset:STATION:minimal",
                    presetId = "minimal",
                    title = "Minimal",
                    description = "Artwork, track, and essential playback controls"
                )
            )
        )

        compose.setContent {
            MaterialTheme {
                PlayerGridContainer(
                    layout = defaultLayout,
                    spec = spec,
                    catalog = PlayerGridDefaults.stationCatalog,
                    isEditMode = true,
                    onEnterEditMode = {},
                    onExitEditMode = {},
                    onLayoutChange = {},
                    onResetLayout = {},
                    pagerUserScrollEnabled = true,
                    layoutController = controller,
                    widgetPreview = { StationWidgetRegistry.RenderPreview(it) },
                    modifier = Modifier.fillMaxSize()
                ) { widget ->
                    androidx.compose.material3.Text(widget.type.name)
                }
            }
        }

        // Top bar no longer exposes backup or reset buttons
        compose.onAllNodesWithText("Reset").assertCountEquals(0)
        org.junit.Assert.assertTrue(
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("player_grid_backup_button"))
                .fetchSemanticsNodes().isEmpty()
        )

        // Multiple layout selection button opens Saved Layouts sheet, supports Export/Import, Built-in Minimal preset, and Default
        compose.onNodeWithTag("player_grid_layouts_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Saved Layouts").assertIsDisplayed()
        compose.onAllNodesWithText("Save As").assertCountEquals(0)
        compose.onNodeWithText("Export All Layouts").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertTrue(exportAllCalled)

        compose.onNodeWithTag("player_grid_layouts_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Import").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertTrue(importedCalled)

        compose.onNodeWithTag("player_grid_layouts_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Minimal").assertIsDisplayed().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("preset:STATION:minimal", selectedId)

        compose.onNodeWithTag("player_grid_layouts_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Default").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertNull(selectedId)

        // Built-ins can be duplicated
        compose.onNodeWithTag("player_grid_layouts_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("builtin_layout_menu_Default").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Duplicate").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(null to "Default (Copy)", duplicated)

        compose.onNodeWithText("Minimal").performClick()
        compose.waitForIdle()

        // Add Widget sheet renders visual preview cards without category group headers
        compose.onNodeWithText("Add Widget").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Playback Controls").assertCountEquals(0)
        compose.onAllNodesWithText("Media & Info").assertCountEquals(0)
        compose.onAllNodesWithText("Panels").assertCountEquals(0)
        compose.onNodeWithTag("add_widget_card_COLLAPSE").assertIsDisplayed()
        compose.onNodeWithTag("add_widget_preview_COLLAPSE", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("add_widget_preview_TIMER_INFO", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `widget registries cover all enum types categories and overlay dialog flags`() {
        org.junit.Assert.assertEquals(StationWidgetType.entries.toSet(), StationWidgetRegistry.catalog.keys)
        org.junit.Assert.assertEquals(RecordingWidgetType.entries.toSet(), RecordingWidgetRegistry.catalog.keys)
        org.junit.Assert.assertEquals(WidgetCategory.entries.toSet(), StationWidgetRegistry.categories.values.toSet())
        org.junit.Assert.assertEquals(WidgetCategory.entries.toSet(), RecordingWidgetRegistry.categories.values.toSet())

        val station = testStation()
        var isDialogOpenReported = false

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0
                            )
                        ),
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    onDialogOpenChange = { isDialogOpenReported = it }
                )
            }
        }

        compose.waitForIdle()
        org.junit.Assert.assertFalse(isDialogOpenReported)
        compose.onNodeWithContentDescription("Sleep Timer").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertTrue(isDialogOpenReported)
    }

    @Test
    fun `track pill prefers cleanTrackName and expanded state survives sheet collapse`() {
        val station = testStation()
        var sheetProgress by mutableStateOf(1f)

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                currentTrack = "RAW_ICY_STRING",
                                cleanTrackName = "Cleaned Song Name",
                                cleanArtistName = "Cleaned Artist",
                                rawTrackName = "RAW_ICY_STRING"
                            )
                        ),
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { sheetProgress },
                    onExpand = {}
                )
            }
        }

        compose.waitForIdle()
        compose.onAllNodesWithText("RAW_ICY_STRING").assertCountEquals(0)
        val cleanTrackNodes = compose.onAllNodesWithText("Cleaned Song Name - Cleaned Artist")
        cleanTrackNodes.assertCountEquals(2)
        cleanTrackNodes[1].assertIsDisplayed()

        // Open Sleep Timer dialog -> collapse sheet (expanded grid falls asleep) -> re-expand -> dialog state persists
        compose.onNodeWithContentDescription("Sleep Timer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("15 min").assertIsDisplayed()

        sheetProgress = 0f
        compose.waitForIdle()
        sheetProgress = 1f
        compose.waitForIdle()

        compose.onNodeWithText("15 min").assertIsDisplayed()
    }

    @Test
    fun `mini player shows slim horizontal switcher bar only when both station and recording exist`() {
        val station = testStation()
        val recording = testRecording()
        var activeMode by mutableStateOf(ActivePlaybackMode.STATION)
        val otherRecordingFlow = MutableStateFlow<OtherSourceStatus?>(null)

        compose.setContent {
            MaterialTheme {
                if (activeMode == ActivePlaybackMode.STATION) {
                    val overlayHost = rememberPlayerOverlayHost()
                    val data = remember(station, overlayHost) {
                        StationPlayerData(
                            session = MutableStateFlow(
                                PlaybackSession(
                                    currentStation = station,
                                    currentPlaylist = listOf(station),
                                    currentPlaylistIndex = 0
                                )
                            ),
                            otherRecording = otherRecordingFlow,
                            overlayHost = overlayHost,
                            onSwitchToRecording = { activeMode = ActivePlaybackMode.RECORDING }
                        )
                    }
                    StationPlayerContent(
                        isWidescreen = false,
                        data = data,
                        progress = { 0f },
                        onExpand = {}
                    )
                } else {
                    val overlayHost = rememberPlayerOverlayHost()
                    val data = remember(recording, station, overlayHost) {
                        RecordingPlayerData(
                            currentRecording = MutableStateFlow(recording),
                            playlist = MutableStateFlow(listOf(recording)),
                            currentIndex = MutableStateFlow(0),
                            durationMs = MutableStateFlow(60_000L),
                            otherStation = MutableStateFlow(OtherSourceStatus(station.name, isPlaying = false)),
                            overlayHost = overlayHost,
                            onSwitchToStation = { activeMode = ActivePlaybackMode.STATION }
                        )
                    }
                    RecordingPlayerContent(
                        isWidescreen = false,
                        data = data,
                        progress = { 0f },
                        onExpand = {}
                    )
                }
            }
        }

        // Single source: switcher bar is absent
        compose.waitForIdle()
        compose.onAllNodesWithText("• midnight_mix.mp3").assertCountEquals(0)

        // Second source starts: slim horizontal bar appears and switches back and forth
        otherRecordingFlow.value = OtherSourceStatus(name = recording.fileName, isPlaying = false)
        compose.waitForIdle()
        compose.onNodeWithText("• midnight_mix.mp3").assertIsDisplayed().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.RECORDING, activeMode)

        compose.onNodeWithText("• Indie Radio").assertIsDisplayed().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ActivePlaybackMode.STATION, activeMode)
    }

    @Test
    fun `recording timer is isolated to record widget and adapts across button sizes`() {
        val station = testStation()
        val isRecordingFlow = MutableStateFlow(false)
        val recordingDurationFlow = MutableStateFlow(75L)
        var gridLayout by mutableStateOf(
            PlayerGridLayout(
                pageCount = 1,
                items = listOf(
                    PlacedWidget("wave", StationWidgetType.WAVEFORM, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 1),
                    PlacedWidget("rec", StationWidgetType.RECORD, page = 0, col = 0, row = 1, colSpan = 1, rowSpan = 1)
                )
            )
        )

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(station, overlayHost) {
                    StationPlayerData(
                        session = MutableStateFlow(
                            PlaybackSession(
                                currentStation = station,
                                currentPlaylist = listOf(station),
                                currentPlaylistIndex = 0,
                                isPlaying = true
                            )
                        ),
                        isRecording = isRecordingFlow,
                        recordingDuration = recordingDurationFlow,
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = gridLayout
                )
            }
        }

        // Idle 1x1: no timer displayed
        compose.waitForIdle()
        compose.onAllNodesWithText("01:15").assertCountEquals(0)

        // Recording 1x1 (Option A): timer appears inside record widget only (single occurrence, not in waveform)
        isRecordingFlow.value = true
        compose.waitForIdle()
        compose.onAllNodesWithText("01:15").assertCountEquals(1)
        compose.onNodeWithText("01:15").assertIsDisplayed()

        // Hour-long formatting on 1x1
        recordingDurationFlow.value = 3665L
        compose.waitForIdle()
        compose.onNodeWithText("1:01:05").assertIsDisplayed()

        // 2x1 wide
        recordingDurationFlow.value = 75L
        gridLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("wave", StationWidgetType.WAVEFORM, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 1),
                PlacedWidget("rec", StationWidgetType.RECORD, page = 0, col = 0, row = 1, colSpan = 2, rowSpan = 1)
            )
        )
        compose.waitForIdle()
        compose.onNodeWithText("01:15").assertIsDisplayed()

        // 3x1 idle shows "Record" label, recording shows timer
        isRecordingFlow.value = false
        gridLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("rec", StationWidgetType.RECORD, page = 0, col = 0, row = 1, colSpan = 3, rowSpan = 1)
            )
        )
        compose.waitForIdle()
        compose.onNodeWithText("Record").assertIsDisplayed()

        // 1x2 tall
        isRecordingFlow.value = true
        gridLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("rec", StationWidgetType.RECORD, page = 0, col = 0, row = 1, colSpan = 1, rowSpan = 2)
            )
        )
        compose.waitForIdle()
        compose.onNodeWithText("01:15").assertIsDisplayed()

        // 2x2 large: idle shows "Record", recording shows timer
        isRecordingFlow.value = false
        gridLayout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("rec", StationWidgetType.RECORD, page = 0, col = 0, row = 1, colSpan = 2, rowSpan = 2)
            )
        )
        compose.waitForIdle()
        compose.onNodeWithText("Record").assertIsDisplayed()

        isRecordingFlow.value = true
        compose.waitForIdle()
        compose.onNodeWithText("01:15").assertIsDisplayed()
    }

    @Test
    fun `page indicator animates smoothly instead of snapping when toggling edit mode`() {
        val spec = PlayerGridDefaults.compactSpec()
        val layout = PlayerGridLayout(
            pageCount = 2,
            items = listOf(
                PlacedWidget("w1", StationWidgetType.ARTWORK, page = 0, col = 0, row = 0, colSpan = 2, rowSpan = 2)
            )
        )
        var isEditMode by mutableStateOf(false)

        compose.setContent {
            MaterialTheme {
                Box(modifier = Modifier.requiredSize(width = 360.dp, height = 640.dp)) {
                    PlayerGridContainer(
                        layout = layout,
                        spec = spec,
                        catalog = PlayerGridDefaults.stationCatalog,
                        isEditMode = isEditMode,
                        onEnterEditMode = { isEditMode = true },
                        onExitEditMode = { isEditMode = false },
                        onLayoutChange = {},
                        onResetLayout = {},
                        pagerUserScrollEnabled = true,
                        modifier = Modifier.fillMaxSize()
                    ) { widget ->
                        Text(text = widget.id, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }

        compose.waitForIdle()
        val initialTop = compose.onNodeWithTag("player_grid_page_indicator").getUnclippedBoundsInRoot().top

        compose.mainClock.autoAdvance = false
        try {
            isEditMode = true
            compose.waitForIdle()
            repeat(10) {
                compose.mainClock.advanceTimeByFrame()
            }
            val midTop = compose.onNodeWithTag("player_grid_page_indicator").getUnclippedBoundsInRoot().top

            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            val finalTop = compose.onNodeWithTag("player_grid_page_indicator").getUnclippedBoundsInRoot().top

            org.junit.Assert.assertTrue(
                "Indicator should move upward in edit mode ($finalTop < $initialTop)",
                finalTop < initialTop
            )
            org.junit.Assert.assertTrue(
                "Indicator should be mid-transition rather than snapping ($finalTop < $midTop < $initialTop)",
                midTop > finalTop && midTop < initialTop
            )
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `station track pill shows artist without search icons and dialog keeps search icons`() {
        val station = testStation()
        val sessionFlow = MutableStateFlow(
            com.armanmaurya.internetradio.domain.model.PlaybackSession(
                currentStation = station,
                currentTrack = "Blinding Lights - The Weeknd",
                cleanTrackName = "Blinding Lights",
                cleanArtistName = "The Weeknd",
                isPlaying = true
            )
        )
        val layout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget("track", StationWidgetType.TRACK_PILL, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 1)
            )
        )

        compose.setContent {
            MaterialTheme {
                val overlayHost = rememberPlayerOverlayHost()
                val data = remember(overlayHost) {
                    StationPlayerData(
                        session = sessionFlow,
                        overlayHost = overlayHost
                    )
                }
                StationPlayerContent(
                    isWidescreen = false,
                    data = data,
                    progress = { 1f },
                    onExpand = {},
                    gridLayout = layout
                )
            }
        }

        compose.waitForIdle()
        // Pill shows both track and artist (index 0 is invisible placeholder, index 1 is visible pill)
        val pillNodes = compose.onAllNodesWithText("Blinding Lights - The Weeknd")
        pillNodes.assertCountEquals(2)
        pillNodes[1].assertIsDisplayed()
        // Search icons are not present in the pill
        compose.onAllNodesWithContentDescription("Search on YouTube").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Search on Spotify").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Search on Google").assertCountEquals(0)

        // Opening the dialog shows title + artist separately and keeps the 3 search buttons
        pillNodes[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Blinding Lights").assertIsDisplayed()
        compose.onNodeWithText("The Weeknd").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search on YouTube").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search on Spotify").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search on Google").assertIsDisplayed()
    }
}
