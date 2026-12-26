package com.armanmaurya.internetradio.data.sync

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.FakeSyncServer
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncQuestion
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.model.Schedule
import com.armanmaurya.internetradio.domain.model.ScheduleType
import com.armanmaurya.internetradio.data.local.entity.toEntity
import com.armanmaurya.internetradio.data.repository.ScheduleRepositoryImpl
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeScheduleController
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

/** The real sync, database and JSON on two phones, against a server that follows the real rules. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StationSyncRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val rules = FakeSyncServer()
    private val server = MockWebServer()
    private val requests = mutableListOf<String>()

    /** The number of the request (counting from 1) whose answer is lost after the server applies it. */
    private var loseAnswerTo: Int? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phones = mutableListOf<Phone>()

    private inner class Phone(name: String, accountId: String = ACCOUNT) {
        val db: RadioDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), RadioDatabase::class.java
        ).allowMainThreadQueries().build()
        val store = SessionStore(
            PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
        )
        val alarms = FakeScheduleController()
        val sync = StationSyncRepositoryImpl(
            CloudClient(server.url("/").toString(), OkHttpClient(), store), store, db,
            ScheduleRepositoryImpl(db.scheduleDao), alarms
        )

        init {
            runBlocking {
                store.save(accountId, "me@example.com", "token-$name")
                store.setStationSync(true)
            }
            phones += this
        }

        fun add(n: Int, name: String = "S$n", position: String = Positions.spread(20)[n]) = runBlocking {
            db.stationDao.insertStation(
                StationEntity(id(n), name, "http://$n", isFavorite = true, addedAt = 1_000L + n, position = position)
            )
        }

        fun station(n: Int) = runBlocking { db.stationDao.getStationById(id(n)) }

        fun order() = runBlocking {
            db.stationDao.getAllFavoriteEntities().sortedWith(compareBy({ it.position }, { it.stationUuid }))
                .map { it.stationUuid }
        }

        fun sync() = runBlocking { sync.sync() }
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body!!.utf8()
                requests += body
                val response = rules.sync(SyncJson.sinceOf(body), SyncJson.changesOf(body))
                if (requests.size == loseAnswerTo) return MockResponse.Builder().code(502).build()
                return MockResponse.Builder().code(200).body(encode(response)).build()
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        phones.forEach { it.db.close() }
        scope.cancel()
        server.close()
    }

    @Test
    fun `turning sync on uploads the library and another phone gets it in order`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.add(3, position = "1")
        assertEquals(StationSyncResult.Synced, a.sync())

        val b = Phone("b")
        assertEquals(StationSyncResult.Synced, b.sync())
        assertEquals(listOf(id(3), id(1), id(2)), b.order())
        assertEquals(a.order(), b.order())
        assertEquals("S1", b.station(1)?.name)
    }

    @Test
    fun `an edit, a move and a remove reach the other phone, which keeps its own volume`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()
        val b = Phone("b")
        b.sync()
        runBlocking { b.db.stationDao.updateStationVolume(id(1), 0.3f) }

        runBlocking {
            a.db.stationDao.updatePosition(id(1), "z")
            a.db.stationDao.updateSynced(a.station(1)!!.let { SyncUpdate(it, name = "Renamed") })
            a.db.stationDao.deleteStationById(id(2))
        }
        a.sync()
        b.sync()

        assertEquals("Renamed", b.station(1)?.name)
        assertEquals(0.3f, b.station(1)?.volumeLevel)
        assertNull(b.station(2))
        assertEquals(listOf(id(1)), b.order())
    }

    @Test
    fun `when both rename a station the phone that syncs last wins everywhere`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()

        runBlocking { a.db.stationDao.updateSynced(SyncUpdate(a.station(1)!!, name = "From A")) }
        runBlocking { b.db.stationDao.updateSynced(SyncUpdate(b.station(1)!!, name = "From B")) }
        a.sync()
        b.sync()
        a.sync()

        assertEquals("From B", a.station(1)?.name)
        assertEquals("From B", b.station(1)?.name)
        assertEquals("From B", rules.library.single().station.name)
    }

    @Test
    fun `the first sync asks when both sides have stations, and adding keeps the account's version`() {
        val a = Phone("a")
        a.add(1, name = "Account's")
        a.sync()

        val b = Phone("b")
        b.add(1, name = "Phone's")
        b.add(5)
        val result = b.sync()
        assertEquals(StationSyncResult.NeedsChoice(FirstSyncQuestion(1, 2, 0)), result)
        assertEquals("Phone's", b.station(1)?.name) // nothing changes before the answer

        assertEquals(StationSyncResult.Synced, runBlocking { b.sync.choose(FirstSyncChoice.ADD) })
        assertEquals("Account's", b.station(1)?.name)
        assertEquals(listOf(id(1), id(5)), b.order())
        a.sync()
        assertEquals(listOf(id(1), id(5)), a.order())
    }

    @Test
    fun `replacing takes the account's library and sends nothing`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.add(7)
        b.sync()

        runBlocking { b.sync.choose(FirstSyncChoice.REPLACE) }
        assertEquals(listOf(id(1)), b.order())
        assertEquals(listOf(id(1)), rules.library.map { it.id })
    }

    @Test
    fun `an answer that never arrives is sent again unchanged`() {
        val a = Phone("a")
        a.add(1)
        // The first request only fetches; the second carries the add and loses its answer.
        loseAnswerTo = 2
        assertEquals(StationSyncResult.Failed(CloudError.Server), a.sync())
        val lost = requests.last()
        assertNotNull(runBlocking { a.db.syncDao.getState(STATION_KIND)?.pendingRequest })

        runBlocking { a.db.stationDao.updateSynced(SyncUpdate(a.station(1)!!, name = "Changed meanwhile")) }
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(2, requests.count { it == lost })
        assertEquals("Changed meanwhile", rules.library.single().station.name)
        assertNull(runBlocking { a.db.syncDao.getState(STATION_KIND)?.pendingRequest })
    }

    @Test
    fun `stations deleted while signed out stay on the account, and signing in brings them back`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()

        // Signing out, as the account screen does.
        runBlocking {
            a.store.clear()
            a.sync.disconnect()
            a.db.stationDao.deleteStationById(id(1))
            a.db.stationDao.deleteStationById(id(2))
        }
        assertEquals(StationSyncResult.Off, a.sync())

        runBlocking {
            a.store.save(ACCOUNT, "me@example.com", "token-again")
            a.store.setStationSync(true)
        }
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(listOf(id(1), id(2)), rules.library.map { it.id })
        assertEquals(listOf(id(1), id(2)), a.order())
    }

    @Test
    fun `a request left before signing in again after an expired login is numbered for the new login`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        a.add(2)
        loseAnswerTo = requests.size + 1
        a.sync()
        val lost = requests.last()
        assertEquals(2L, SyncJson.batchOf(lost))
        runBlocking { a.store.save(ACCOUNT, "me@example.com", "token-new") }

        a.sync()
        val resent = requests[requests.indexOf(lost) + 1]
        assertEquals(1L, SyncJson.batchOf(resent))
        assertEquals(SyncJson.sinceOf(lost), SyncJson.sinceOf(resent))
        assertEquals(SyncJson.changesOf(lost), SyncJson.changesOf(resent))
    }

    @Test
    fun `another account starts again and never gets the old request`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        runBlocking {
            a.store.save("other-account", "you@example.com", "token-other")
            a.store.setStationSync(true)
        }
        // The fake server has one account, so the other sees the same library: the phone has it too.
        val result = a.sync()
        assertEquals(StationSyncResult.NeedsChoice(FirstSyncQuestion(1, 1, 0)), result)
        assertEquals(null, runBlocking { a.db.syncDao.getState(STATION_KIND) })
    }

    @Test
    fun `a station removed on another phone loses its schedules here too`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        val scheduleId = runBlocking {
            b.db.scheduleDao.insertSchedule(
                Schedule(stationUuid = id(1), stationName = "S1", type = ScheduleType.entries.first()).toEntity()
            ).toInt()
        }

        runBlocking { a.db.stationDao.deleteStationById(id(1)) }
        a.sync()
        b.sync()

        assertNull(b.station(1))
        assertEquals(listOf(scheduleId), b.alarms.cancelledIds)
        assertEquals(emptyList<Any>(), runBlocking { b.db.scheduleDao.getSchedulesForStation(id(1)) })
    }

    @Test
    fun `stations without a date get one before they upload`() {
        val a = Phone("a")
        runBlocking { a.db.stationDao.insertStation(StationEntity(id(1), "Old", "http://1", isFavorite = true, position = "V")) }
        a.sync.now = { 42_000L }
        a.sync()
        assertEquals(42_000L, rules.library.single().addedAt)
        assertEquals(42_000L, a.station(1)?.addedAt)
    }

    @Test
    fun `stations with old IDs stay here until fixed, then sync with their history and schedules`() {
        val a = Phone("a")
        runBlocking {
            a.db.stationDao.insertStation(StationEntity("old-station", "Old", "http://o", isFavorite = true, position = "V"))
            a.db.scheduleDao.insertSchedule(
                Schedule(stationUuid = "old-station", stationName = "Old", type = ScheduleType.entries.first()).toEntity()
            )
        }
        a.sync()
        assertTrue(rules.library.isEmpty())
        val on = runBlocking { a.sync.state.first() } as StationSyncState.On
        assertEquals(1, on.unsyncable)

        assertEquals(StationSyncResult.Synced, runBlocking { a.sync.fixIds() })
        val newId = rules.library.single().id
        assertNull(runBlocking { a.db.stationDao.getStationById("old-station") })
        assertEquals("Old", runBlocking { a.db.stationDao.getStationById(newId) }?.name)
        assertEquals(1, runBlocking { a.db.scheduleDao.getSchedulesForStation(newId) }.size)
    }

    @Test
    fun `a station kept on this device only leaves the account and is never touched by sync`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()
        val b = Phone("b")
        b.sync()

        runBlocking { a.sync.setDeviceOnly(id(1), true) }
        assertEquals(listOf(id(2)), rules.library.map { it.id })
        assertEquals("S1", a.station(1)?.name)

        // Renaming it here sends nothing.
        runBlocking { a.db.stationDao.insertStation(a.station(1)!!.copy(name = "Mine")) }
        a.sync()
        assertEquals(listOf(id(2)), rules.library.map { it.id })

        // Another phone adding the same station again neither changes it here nor gets it removed.
        b.sync()
        assertNull(b.station(1))
        b.add(1, name = "Theirs")
        b.sync()
        a.sync()
        a.sync()
        assertEquals("Mine", a.station(1)?.name)
        assertEquals("Theirs", rules.library.single { it.id == id(1) }.station.name)

        val statuses = runBlocking { a.sync.stationStatuses.first() }
        assertEquals(StationSyncStatus.DEVICE_ONLY, statuses[id(1)])
        assertEquals(StationSyncStatus.SYNCED, statuses[id(2)])
    }

    @Test
    fun `syncing a station again sends it as this device has it`() {
        val a = Phone("a")
        a.add(1)
        runBlocking { a.sync.setDeviceOnly(id(1), true) }
        a.sync()
        assertTrue(rules.library.isEmpty())

        runBlocking { a.sync.setDeviceOnly(id(1), false) }
        assertEquals(listOf(id(1)), rules.library.map { it.id })
        assertEquals(StationSyncStatus.SYNCED, runBlocking { a.sync.stationStatuses.first() }[id(1)])
    }

    @Test
    fun `a station changed here waits until it is sent`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        runBlocking { a.db.stationDao.insertStation(a.station(1)!!.copy(name = "New name")) }
        assertEquals(StationSyncStatus.WAITING, runBlocking { a.sync.stationStatuses.first() }[id(1)])
        a.sync()
        assertEquals(StationSyncStatus.SYNCED, runBlocking { a.sync.stationStatuses.first() }[id(1)])
    }

    @Test
    fun `changes made while sync is off are never sent, and turning it on is a first sync`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()

        runBlocking {
            a.sync.setEnabled(false)
            a.db.stationDao.deleteStationById(id(1))
            a.db.stationDao.deleteStationById(id(2))
        }
        assertEquals(emptyMap<String, StationSyncStatus>(), runBlocking { a.sync.stationStatuses.first() })

        runBlocking { a.sync.setEnabled(true) }
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(listOf(id(1), id(2)), rules.library.map { it.id })
        assertEquals(listOf(id(1), id(2)), a.order())
    }

    @Test
    fun `replacing the library keeps stations kept on this device only`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.add(2)
        b.add(3)
        runBlocking { b.sync.setDeviceOnly(id(3), true) }
        assertTrue(b.sync() is StationSyncResult.NeedsChoice)
        runBlocking { b.sync.choose(FirstSyncChoice.REPLACE) }
        assertEquals(listOf(id(1), id(3)), b.order())
        assertEquals(listOf(id(1)), rules.library.map { it.id })
    }

    @Test
    fun `sync does nothing when it is off`() {
        val a = Phone("a")
        runBlocking { a.store.setStationSync(false) }
        assertEquals(StationSyncResult.Off, a.sync())
        assertEquals(0, requests.size)
    }

    private fun encode(response: SyncResponse): String {
        val json = JsonObject()
        json.addProperty("version", response.version)
        json.addProperty("full", response.full)
        json.add("stations", JsonArray().apply {
            response.stations.forEach { item ->
                add(JsonObject().apply {
                    addProperty("id", item.id)
                    add("station", SyncJson.station(item.station))
                    addProperty("position", item.position)
                    addProperty("added_at", Instant.ofEpochMilli(item.addedAt).toString())
                })
            }
        })
        json.add("removed", JsonArray().apply { response.removed.forEach(::add) })
        json.add("conflicts", JsonArray())
        json.add("refused", JsonArray().apply {
            response.refused.forEach { refusal ->
                add(JsonObject().apply {
                    addProperty("index", refusal.index)
                    addProperty("id", refusal.id)
                    addProperty("reason", refusal.reason)
                })
            }
        })
        return Gson().toJson(json)
    }

    private companion object {
        const val ACCOUNT = "account-1"
        fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

        fun SyncUpdate(entity: StationEntity, name: String) =
            entity.toSyncItem().let { it.copy(station = it.station.copy(name = name)) }.toSyncUpdate()
    }
}
