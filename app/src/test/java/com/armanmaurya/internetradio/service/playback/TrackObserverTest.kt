package com.armanmaurya.internetradio.service.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.TrackHistoryEntity
import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import com.armanmaurya.internetradio.domain.controller.WidgetController
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.TrackMetadata
import com.armanmaurya.internetradio.domain.model.WidgetPlaybackPayload
import com.armanmaurya.internetradio.domain.repository.CoverArtRepository
import com.armanmaurya.internetradio.domain.repository.RecentRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.ui.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class TrackObserverTest {

    private lateinit var context: Context
    private lateinit var settingsRepository: FakeSettingsRepository
    private lateinit var widgetController: FakeWidgetController
    private lateinit var widgetUpdater: WidgetUpdater
    private lateinit var coverArtRepository: FakeCoverArtRepository
    private lateinit var observer: TrackObserver
    private lateinit var fakePlayer: FakePlayerHandle

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = ApplicationProvider.getApplicationContext()
        settingsRepository = FakeSettingsRepository()
        widgetController = FakeWidgetController()
        widgetUpdater = WidgetUpdater(context, widgetController, NoopRecentRepository())
        coverArtRepository = FakeCoverArtRepository()
        observer = TrackObserver(
            context = context,
            trackHistoryRepository = NoopTrackHistoryRepository(),
            coverArtRepository = coverArtRepository,
            settingsRepository = settingsRepository,
            widgetUpdater = widgetUpdater,
            artworkFetchStatus = ArtworkFetchStatus()
        )
        fakePlayer = createFakePlayer(
            MediaItem.Builder()
                .setMediaId("station-1")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Virgin Radio")
                        .setAlbumTitle("Virgin Radio")
                        .setExtras(Bundle().apply {
                            putString("stationName", "Virgin Radio")
                        })
                        .build()
                )
                .build()
        )
        observer.attachPlayer(fakePlayer.player)
    }

    @After
    fun tearDown() {
        observer.detachPlayer()
        Dispatchers.resetMain()
    }

    @Test
    fun `onMetadata keeps plain title when toggle is off`() = runBlocking {
        coverArtRepository.result = TrackMetadata(
            coverArtUrl = "https://example.com/art.jpg",
            trackName = "Bohemian Rhapsody",
            artistName = "Queen"
        )

        observer.onMetadata(Metadata(IcyInfo(ByteArray(0), "Queen - Bohemian Rhapsody", null)))
        delay(50)

        val metadata = fakePlayer.currentItem.mediaMetadata
        assertEquals("Bohemian Rhapsody", metadata.title?.toString())
        assertEquals("Queen", metadata.artist?.toString())
        assertEquals("Bohemian Rhapsody", metadata.extras?.getString("clean_track_name"))
    }

    @Test
    fun `onMetadata appends station name when toggle is on while keeping clean title in extras`() = runBlocking {
        settingsRepository.setShowStationNameInMediaTitle(true)
        coverArtRepository.result = TrackMetadata(
            coverArtUrl = "https://example.com/art.jpg",
            trackName = "Bohemian Rhapsody",
            artistName = "Queen"
        )

        observer.onMetadata(Metadata(IcyInfo(ByteArray(0), "Queen - Bohemian Rhapsody", null)))
        delay(50)

        val metadata = fakePlayer.currentItem.mediaMetadata
        assertEquals("Bohemian Rhapsody • Virgin Radio", metadata.title?.toString())
        assertEquals("Queen", metadata.artist?.toString())
        assertEquals("Bohemian Rhapsody", metadata.extras?.getString("clean_track_name"))
    }

    @Test
    fun `toggling preference updates currently playing media title immediately`() = runBlocking {
        observer.onMetadata(Metadata(IcyInfo(ByteArray(0), "Queen - Bohemian Rhapsody", null)))
        delay(50)
        assertEquals("Bohemian Rhapsody", fakePlayer.currentItem.mediaMetadata.title?.toString())

        settingsRepository.setShowStationNameInMediaTitle(true)
        delay(50)
        assertEquals(
            "Bohemian Rhapsody • Virgin Radio",
            fakePlayer.currentItem.mediaMetadata.title?.toString()
        )
        assertEquals(
            "Bohemian Rhapsody",
            fakePlayer.currentItem.mediaMetadata.extras?.getString("clean_track_name")
        )

        settingsRepository.setShowStationNameInMediaTitle(false)
        delay(50)
        assertEquals("Bohemian Rhapsody", fakePlayer.currentItem.mediaMetadata.title?.toString())
    }

    @Test
    fun `does not duplicate station name when track title equals station name`() = runBlocking {
        settingsRepository.setShowStationNameInMediaTitle(true)

        observer.onMetadata(Metadata(IcyInfo(ByteArray(0), "virgin radio", null)))
        delay(50)

        assertEquals("virgin radio", fakePlayer.currentItem.mediaMetadata.title?.toString())
    }

    @Test
    fun `widget updater uses clean track name instead of suffixed media title`() = runBlocking {
        settingsRepository.setShowStationNameInMediaTitle(true)
        observer.onMetadata(Metadata(IcyInfo(ByteArray(0), "Queen - Bohemian Rhapsody", null)))
        delay(100)

        assertEquals("Bohemian Rhapsody", widgetController.latestTitle)
        assertEquals("Virgin Radio", widgetController.latestStationName)
    }

    private class FakeCoverArtRepository : CoverArtRepository {
        var result: TrackMetadata? = null
        override suspend fun getTrackMetadata(trackName: String): TrackMetadata? = result
    }

    private class FakeWidgetController : WidgetController {
        override val latestPayload: WidgetPlaybackPayload? = null
        var latestTitle: String? = null
        var latestStationName: String? = null

        override suspend fun updatePlayback(
            title: String,
            artist: String,
            artworkUrl: String?,
            isPlaying: Boolean,
            hasNext: Boolean,
            hasPrev: Boolean,
            stationName: String?,
            stationThumbnailUrl: String?,
            isCoverArtFetched: Boolean
        ) {
            latestTitle = title
            latestStationName = stationName
        }

        override suspend fun updateWidgetAlpha(alpha: Float) {}
        override suspend fun cleanStaleWidgetState(
            stationName: String?,
            favicon: String?,
            appWidgetIds: IntArray?
        ) {}
        override fun clearLatestPayload() {}
    }

    private class NoopTrackHistoryRepository : TrackHistoryRepository {
        override suspend fun logTrack(stationUuid: String, trackTitle: String, rawTrackTitle: String): Long? = 1L
        override suspend fun updateTrackMetadata(id: Long, newTrackTitle: String, coverArtUrl: String?) {}
        override suspend fun updateLyricsLocator(id: Long, lyricsLocator: String?) {}
        override suspend fun updateLyricsLocatorByTitle(stationUuid: String, trackTitle: String, lyricsLocator: String?) {}
        override fun getTrackHistory(stationUuid: String, limit: Int): Flow<List<TrackHistoryEntity>> = emptyFlow()
        override suspend fun updateCoverArt(stationUuid: String, trackTitle: String, coverArtUrl: String) {}
        override fun getStarredTracks(stationUuid: String): Flow<List<TrackHistoryEntity>> = emptyFlow()
        override suspend fun toggleTrackStarred(stationUuid: String, trackTitle: String, isStarred: Boolean) {}
        override suspend fun setTrackStarredById(id: Long, isStarred: Boolean) {}
        override suspend fun isTrackStarred(stationUuid: String, trackTitle: String): Boolean = false
        override suspend fun recordTrackListeningProgress(id: Long, endTimestamp: Long, addedDurationMs: Long) {}
        override suspend fun getAllTracksForStation(stationUuid: String): List<TrackHistoryEntity> = emptyList()
        override suspend fun getAllStarredTracksForStation(stationUuid: String): List<StarredTrackEntity> = emptyList()
        override suspend fun removeStarredTracksForStation(stationUuid: String) = Unit
        override suspend fun importTracks(stationUuid: String, tracks: List<TrackHistoryEntity>) {}
        override suspend fun importStarredTracks(stationUuid: String, tracks: List<StarredTrackEntity>) {}
        override suspend fun getTrackTimestamps(stationUuid: String): List<Long> = emptyList()
        override suspend fun countTracksPerStation(): Map<String, Int> = emptyMap()
        override suspend fun countStarredTracksPerStation(): Map<String, Int> = emptyMap()
    }

    private class NoopRecentRepository : RecentRepository {
        override fun getAllRecent(): Flow<List<RadioStation>> = emptyFlow()
        override suspend fun getStationById(stationUuid: String): RadioStation? = null
        override suspend fun addRecentStation(station: RadioStation) {}
        override suspend fun updateStationVolume(stationUuid: String, volumeLevel: Float) {}
        override suspend fun trimToLimit() {}
        override suspend fun removeRecent(stationUuid: String) {}
        override suspend fun clearAllRecent() {}
    }

    private class FakePlayerHandle(
        val items: MutableList<MediaItem>,
        val player: Player
    ) {
        val currentItem: MediaItem get() = items[0]
    }

    private fun createFakePlayer(initialItem: MediaItem): FakePlayerHandle {
        val items = mutableListOf(initialItem)
        val proxy = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItem" -> items.firstOrNull()
                "getCurrentMediaItemIndex" -> 0
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args!![0] as Int]
                "replaceMediaItem" -> {
                    val idx = args!![0] as Int
                    items[idx] = args[1] as MediaItem
                    Unit
                }
                "isPlaying" -> true
                "getPlayWhenReady" -> true
                "getPlaybackState" -> Player.STATE_READY
                "getCurrentPosition" -> 0L
                "hasNextMediaItem" -> false
                "hasPreviousMediaItem" -> false
                "addListener", "removeListener" -> Unit
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    Void.TYPE -> Unit
                    else -> null
                }
            }
        } as Player
        return FakePlayerHandle(items, proxy)
    }
}
