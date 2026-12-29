package com.armanmaurya.internetradio.data.sync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.data.account.AccountRepositoryImpl
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.data.library.LibraryRepositoryImpl
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toEntity
import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import com.armanmaurya.internetradio.data.repository.ScheduleRepositoryImpl
import com.armanmaurya.internetradio.data.repository.TrackHistoryRepositoryImpl
import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.library.usecase.RemoveStationFromLibraryUseCase
import com.armanmaurya.internetradio.domain.model.Schedule
import com.armanmaurya.internetradio.domain.model.ScheduleType
import com.armanmaurya.internetradio.domain.sync.FakeSyncServer
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeScheduleController
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

/** Phones with the real sync, database and JSON, and one account on a server that follows the real rules. */
class SyncPhones : ExternalResource() {
    val rules = FakeSyncServer()
    val requests = mutableListOf<String>()

    /** The number of the request (counting from 1) whose answer is lost after the server applies it. */
    var loseAnswerTo: Int? = null

    /** The numbers of requests the server turns down, each with the seconds it asks to wait. */
    val waitAt = mutableMapOf<Int, Int>()

    private val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phones = mutableListOf<Phone>()
    private var logins = 0

    override fun before() {
        folder.create()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath != "/v1/me/sync") return MockResponse.Builder().code(204).build()
                val body = request.body!!.utf8()
                requests += body
                waitAt[requests.size]?.let { return MockResponse.Builder().code(429).addHeader("Retry-After", it).build() }
                val login = request.headers["Authorization"].orEmpty()
                val response = rules.sync(SyncJson.sinceOf(body), SyncJson.changesOf(body), login, SyncJson.batchOf(body))
                if (requests.size == loseAnswerTo) return MockResponse.Builder().code(502).build()
                return MockResponse.Builder().code(200).body(encode(response)).build()
            }
        }
        server.start()
    }

    override fun after() {
        phones.forEach { it.db.close() }
        scope.cancel()
        server.close()
        folder.delete()
    }

    fun phone(name: String, signedIn: Boolean = true) = Phone(name, signedIn).also { phones += it }

    inner class Phone(name: String, signedIn: Boolean = true) {
        val db: RadioDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), RadioDatabase::class.java
        ).allowMainThreadQueries().build()
        private val preferences = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
        val store = SessionStore(preferences)
        internal val alarms = FakeScheduleController()
        private val cloud = CloudClient(server.url("/").toString(), OkHttpClient(), store)
        val sync = StationSyncRepositoryImpl(cloud, store, db, ScheduleRepositoryImpl(db.scheduleDao), alarms)
        private val account = AccountRepositoryImpl(cloud, store, sync)

        private val removeStation = RemoveStationFromLibraryUseCase(
            LibraryRepositoryImpl(db.stationDao, db.recentStationDao, OkHttpClient()),
            TrackHistoryRepositoryImpl(db.trackHistoryDao, db.starredTrackDao, FakeSettingsRepository()),
            ScheduleRepositoryImpl(db.scheduleDao), alarms, sync
        )

        init {
            if (signedIn) signIn()
        }

        /** Signs in and turns sync on. */
        fun signIn() = runBlocking {
            store.save(ACCOUNT, "me@example.com", "token-${logins++}")
            store.setStationSync(true)
        }

        fun signOut() = runBlocking { account.signOut() }

        fun add(n: Int, name: String = "S$n", position: String = Positions.spread(20)[n]) = runBlocking {
            db.stationDao.insertStation(
                StationEntity(id(n), name, "http://$n", isFavorite = true, addedAt = 1_000L + n, position = position)
            )
        }

        fun station(n: Int) = runBlocking { db.stationDao.getStationById(id(n)) }

        fun rename(n: Int, name: String) = runBlocking {
            val item = station(n)!!.toSyncItem()
            db.stationDao.updateSynced(item.copy(station = item.station.copy(name = name)).toSyncUpdate())
        }

        fun move(n: Int, position: String) = runBlocking { db.stationDao.updatePosition(id(n), position) }

        /** Removes station [n] as the app does. */
        fun remove(n: Int) = runBlocking { removeStation(id(n)) }

        /** Schedules station [n], and returns the schedule's ID. */
        fun schedule(n: Int) = runBlocking {
            val schedule = Schedule(stationUuid = id(n), stationName = "S$n", type = ScheduleType.entries.first())
            db.scheduleDao.insertSchedule(schedule.toEntity()).toInt()
        }

        fun order() = runBlocking {
            db.stationDao.getAllFavoriteEntities().sortedWith(compareBy({ it.position }, { it.stationUuid }))
                .map { it.stationUuid }
        }

        /** Saves a song of station [n], as the app does. */
        fun star(n: Int, title: String, raw: String = title, at: Long = 1_000, stationId: String = id(n)) = runBlocking {
            db.starredTrackDao.insert(
                StarredTrackEntity(stationUuid = stationId, trackTitle = title, rawTrackTitle = raw, starredAt = at)
            )
        }

        /** Corrects a title as the app does: if another song has it already, this one goes. */
        fun correct(song: StarredTrackEntity, title: String) = runBlocking {
            val same = db.starredTrackDao.findStarredTrack(song.stationUuid, title)
            if (same != null && same.id != song.id) db.starredTrackDao.deleteStarredTrackById(song.id)
            else db.starredTrackDao.update(song.copy(trackTitle = title))
        }

        fun unstar(n: Int, title: String) = runBlocking { db.starredTrackDao.deleteStarredTrack(id(n), title) }

        fun songs(n: Int) = runBlocking { db.starredTrackDao.getStarredTracksForStationSync(id(n)) }

        fun titles(n: Int) = songs(n).map { it.trackTitle }

        fun sync() = runBlocking { sync.sync() }

        fun state() = runBlocking { sync.state.first() } as StationSyncState.On

        /** What the review screen shows. */
        fun conflicts() = runBlocking { sync.conflicts.first() }

        /** Makes the same choice for every open conflict, as the review screen does. */
        fun choose(account: Boolean) = choose(conflicts().associateWith { account })

        fun choose(choices: Map<SyncConflict, Boolean>) = runBlocking {
            sync.resolve(choices.map { (conflict, account) ->
                when (conflict) {
                    is SyncConflict.Changed -> ConflictChoice(conflict, if (account) conflict.fields.toSet() else emptySet())
                    is SyncConflict.Removed -> ConflictChoice(conflict, remove = account)
                }
            })
        }

        /** Everything the app keeps on this phone: each row of each table, and what the login file holds. */
        fun stored(): Map<String, List<String>> {
            fun rows(sql: String) = db.openHelper.readableDatabase.query(sql).use { rows ->
                buildList { while (rows.moveToNext()) add((0 until rows.columnCount).joinToString("|") { rows.getString(it).orEmpty() }) }
            }
            val tables = rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")
            return tables.associateWith { rows("SELECT * FROM $it") } +
                ("login" to runBlocking { preferences.data.first() }.asMap().map { it.toString() })
        }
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
        json.add("refused", JsonArray().apply {
            response.refused.forEach { refusal ->
                add(JsonObject().apply {
                    addProperty("index", refusal.index)
                    addProperty("id", refusal.id)
                    addProperty("reason", refusal.reason)
                })
            }
        })
        json.add("tracks", JsonArray().apply {
            response.tracks.forEach { song ->
                add(JsonObject().apply {
                    addProperty("id", song.id)
                    add("track", JsonObject().apply {
                        addProperty("station_id", song.track.stationId)
                        addProperty("title", song.track.title)
                        addProperty("raw_title", song.track.rawTitle)
                        addProperty("artist", song.track.artist)
                        addProperty("cover_url", song.track.coverUrl)
                    })
                    addProperty("starred_at", Instant.ofEpochMilli(song.starredAt).toString())
                })
            }
        })
        json.add("removed_tracks", JsonArray().apply { response.removedTracks.forEach(::add) })
        return Gson().toJson(json)
    }

    companion object {
        const val ACCOUNT = "account-1"
    }
}

internal fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)
