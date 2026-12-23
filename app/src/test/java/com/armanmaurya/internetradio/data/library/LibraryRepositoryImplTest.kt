package com.armanmaurya.internetradio.data.library

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.domain.library.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibraryRepositoryImplTest {
    private lateinit var db: RadioDatabase
    private lateinit var repository: LibraryRepositoryImpl
    private var whileResolving: suspend () -> Unit = {}

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RadioDatabase::class.java)
            .allowMainThreadQueries().build()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            runBlocking { whileResolving() }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("#EXTM3U\nhttp://new.example/stream\n".toResponseBody(null)).build()
        }.build()
        repository = LibraryRepositoryImpl(db.stationDao, db.recentStationDao, client)
        runBlocking { db.stationDao.insertStation(StationEntity("a", "Old", "http://old", isFavorite = true)) }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun edit() =
        repository.edit("a", StationDetails(name = "New", url = "http://x/list.m3u", codec = "MP3", bitrate = 128))

    @Test
    fun `an edit does not bring back a station removed meanwhile`() = runBlocking {
        whileResolving = { db.stationDao.deleteStationById("a") }
        edit()
        assertNull(db.stationDao.getStationById("a"))
    }

    @Test
    fun `an edit keeps a volume change made meanwhile`() = runBlocking {
        whileResolving = { db.stationDao.updateStationVolume("a", 0.3f) }
        edit()
        val saved = db.stationDao.getStationById("a")!!
        assertEquals("New", saved.name)
        assertEquals("http://new.example/stream", saved.urlResolved)
        assertEquals(0.3f, saved.volumeLevel)
    }

    private suspend fun order() = repository.getStations(LibrarySortOption.CUSTOM).first().map { it.stationUuid }

    private suspend fun addStations(vararg ids: String) = ids.forEach { id ->
        repository.add(repository.getStation("a")!!.copy(stationUuid = id, name = id))
    }

    @Test
    fun `added stations go last and adding again changes nothing`() = runBlocking {
        addStations("b", "c")
        repository.reorder(listOf("c", "b", "a"))
        repository.add(repository.getStation("a")!!.copy(name = "Changed"))
        assertEquals(listOf("c", "b", "a"), order())
        assertEquals("Old", repository.getStation("a")?.name)
    }

    @Test
    fun `stations added at the same time get different places`() = runBlocking {
        (1..10).map { async { repository.addCustom(StationDetails(name = "S$it", url = "http://$it")) } }.awaitAll()
        val indexes = db.stationDao.getAllFavoriteEntities().map { it.orderIndex }
        assertEquals((0..10).toList(), indexes.sorted())
    }

    @Test
    fun `reordering a filtered list leaves hidden stations in place`() = runBlocking {
        addStations("b", "c", "d")
        repository.reorder(listOf("d", "gone", "b"))
        assertEquals(listOf("a", "d", "c", "b"), order())
    }

    @Test
    fun `importing keeps the place of a known station and puts a new one last`() = runBlocking {
        addStations("b")
        val station = repository.getLibraryStation("a")!!
        repository.import(station.copy(details = station.details.copy(name = "Imported")))
        repository.import(station.copy(id = "new"))
        assertEquals(listOf("a", "b", "new"), order())
        assertEquals("Imported", repository.getStation("a")?.name)
    }

    @Test
    fun `an edit saves every detail`() = runBlocking {
        val details = StationDetails(
            name = "N", url = "http://n", homepage = "h", favicon = "f", tags = listOf("t1", "t2"), countryCode = "IT",
            subdivision = "IT-25", languageCodes = listOf("ita"), codec = "AAC", bitrate = 48
        )
        repository.edit("a", details)
        assertEquals(details, repository.getLibraryStation("a")?.details)
        assertEquals("http://n", repository.getLibraryStation("a")?.urlResolved)
    }
}
