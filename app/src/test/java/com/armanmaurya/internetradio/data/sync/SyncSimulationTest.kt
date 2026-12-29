package com.armanmaurya.internetradio.data.sync

import android.app.Application
import com.armanmaurya.internetradio.data.sync.SyncPhones.Phone
import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.TrackSyncId
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Three phones change stations and songs at random, sync and answer conflicts now and then, and lose answers. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SyncSimulationTest(seed: Int) {

    @get:Rule
    val phones = SyncPhones()

    private data class Station(val id: String, val name: String, val position: String)
    private data class Song(val stationId: String, val rawTitle: String, val title: String) {
        val id get() = TrackSyncId.of(stationId, rawTitle, title)!!
    }

    private val random = Random(seed)
    private var time = 1_000L
    private val all by lazy { listOf(phones.phone("a"), phones.phone("b"), phones.phone("c")) }

    private fun Phone.stations() = runBlocking { db.stationDao.getAllFavoriteEntities() }
        .map { Station(it.stationUuid, it.name, it.position) }.toSet()

    private fun Phone.savedSongs() = (1..STATIONS).flatMap { songs(it) }
        .map { Song(it.stationUuid, it.rawTrackTitle, it.trackTitle) }.toSet()

    /** Few names and titles, so that phones often choose the same ones, and go back to an earlier one. */
    private fun Phone.change(n: Int, position: String) {
        val here = station(n) != null
        when (random.nextInt(9)) {
            0, 1 -> if (!here) {
                add(n, name = "Name ${random.nextInt(3)}", position = position)
                added.getOrPut(this, ::HashSet) += id(n)
            }
            2 -> if (here) rename(n, "Name ${random.nextInt(3)}")
            3 -> if (here) move(n, position)
            4 -> if (here) remove(n)
            5, 6 -> { // Also for stations outside the library
                val raw = "raw ${random.nextInt(4)}"
                if (songs(n).none { it.rawTrackTitle == raw }) {
                    star(n, "Song ${random.nextInt(4)}", raw, at = time++)
                    added.getOrPut(this, ::HashSet) += Song(id(n), raw, "").id
                }
            }
            7 -> songs(n).randomOrNull(random)?.let { correct(it, "Song ${random.nextInt(4)}") }
            else -> songs(n).randomOrNull(random)?.let { unstar(n, it.trackTitle) }
        }
    }

    /** IDs of the stations and songs the user added on each phone since its last sync. */
    private val added = HashMap<Phone, MutableSet<String>>()

    /** Whatever appears on the account has to be something the user added on this phone, or had when signing in. */
    private fun Phone.syncAndCheck(): StationSyncResult {
        val signingIn = runBlocking { db.syncDao.getState(STATION_KIND) } == null
        if (signingIn) added.getOrPut(this, ::HashSet) += stations().map { it.id } + savedSongs().map { it.id }
        // Songs that waited for the user go out too if another phone adds their station again.
        val undecided = conflicts().filterIsInstance<SyncConflict.Removed>().map { it.id }
        added.getOrPut(this, ::HashSet) += savedSongs().filter { it.stationId in undecided }.map { it.id }
        val before = onAccount()
        val unsent = unsent()
        val waiting = conflicts().isNotEmpty()
        val requests = phones.requests.size
        val result = sync()
        if (waiting && result == StationSyncResult.NeedsReview) {
            assertTrue("sent during a review", phones.requests.drop(requests).all { SyncJson.changesOf(it).isEmpty() })
        }
        assertEquals("says so if it waits", conflicts().isNotEmpty() && result !is StationSyncResult.Failed, result == StationSyncResult.NeedsReview)
        assertTrue("lost a change", stations().map { it.id to it.name }.containsAll(unsent))
        val own = added[this].orEmpty()
        assertTrue("came back by itself", (onAccount() - before).all { it in own })
        if (result == StationSyncResult.Synced) added -= this
        return result
    }

    /** The stations whose name the account hasn't got from this phone yet. */
    private fun Phone.unsent(): List<Pair<String, String>> = runBlocking {
        val copy = db.syncDao.getCopy(STATION_KIND).associate { it.id to it.toSyncItem()?.station?.name }
        stations().filter { copy[it.id] != it.name }.map { it.id to it.name }
    }

    /** Chooses at random. A station kept although it was removed elsewhere counts as added here again. */
    private fun Phone.chooseAtRandom() {
        val choices = conflicts().associateWith { random.nextBoolean() }
        val kept = choices.filter { (conflict, account) -> conflict is SyncConflict.Removed && !account }.keys.map { it.id }
        added.getOrPut(this, ::HashSet) += kept + savedSongs().filter { it.stationId in kept }.map { it.id }
        choose(choices)
    }

    private fun onAccount() = (phones.rules.library.map { it.id } + phones.rules.tracks.map { it.id }).toSet()

    private fun Phone.syncSometimes() {
        when (random.nextInt(6)) {
            0 -> {
                phones.loseAnswerTo = phones.requests.size + random.nextInt(1, 3)
                syncAndCheck()
            }
            1, 2 -> syncAndCheck()
            3 -> chooseAtRandom()
        }
    }

    private fun syncAll() {
        phones.loseAnswerTo = null
        repeat(3) {
            all.forEach {
                it.syncAndCheck()
                it.chooseAtRandom()
                assertEquals(StationSyncResult.Synced, it.syncAndCheck())
            }
        }
        all.forEach { assertEquals(0, it.state().conflicts) }
    }

    @Test
    fun `phones that change the same things end up with what the account has`() {
        repeat(60) {
            val phone = all.random(random)
            repeat(random.nextInt(1, 4)) {
                phone.change(random.nextInt(1, STATIONS + 1), position = Positions.spread(5).random(random))
            }
            when (random.nextInt(8)) {
                0 -> phone.signOut()
                1 -> phone.signIn()
                else -> phone.syncSometimes()
            }
        }
        all.forEach { it.signIn() }
        syncAll()

        val account = phones.rules
        for (phone in all) {
            assertEquals(account.library.map { Station(it.id, it.station.name, it.position) }.toSet(), phone.stations())
            assertEquals(account.tracks.map { Song(it.track.stationId, it.track.rawTitle, it.track.title) }.toSet(), phone.savedSongs())
            val before = phones.requests.size
            phone.sync()
            assertEquals("one request without changes", 1, phones.requests.size - before)
            assertEquals(emptyList<Any>(), SyncJson.changesOf(phones.requests.last()))
        }
    }

    @Test
    fun `what only one phone touches is never changed by a sync, and reaches the others`() {
        val own = all.zip((1..STATIONS).chunked(STATIONS / all.size)).toMap()
        // No two stations get the same position, as the app would correct that.
        val positions = Positions.spread(3 * STATIONS)
        fun Phone.mine(): Pair<Set<Station>, Set<Song>> {
            val ids = own.getValue(this).map { id(it) }
            return stations().filter { it.id in ids }.toSet() to savedSongs().filter { it.stationId in ids }.toSet()
        }
        all.forEach { it.sync() } // The first sync puts a phone's stations after the account's.
        repeat(60) {
            val phone = all.random(random)
            repeat(random.nextInt(1, 4)) {
                val n = own.getValue(phone).random(random)
                phone.change(n, positions[n - 1 + STATIONS * random.nextInt(3)])
            }
            val before = phone.mine()
            phone.syncSometimes()
            assertEquals(before, phone.mine())
            if (runBlocking { phone.db.syncDao.getState(STATION_KIND) } != null) assertEquals(0, phone.state().conflicts)
        }
        val mine = all.map { it.mine() }
        syncAll()

        for (phone in all) {
            assertEquals(mine.flatMap { it.first }.toSet(), phone.stations())
            assertEquals(mine.flatMap { it.second }.toSet(), phone.savedSongs())
        }
    }

    companion object {
        private const val STATIONS = 6
        private const val SEEDS = 25

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "seed {0}")
        fun seeds() = (1..SEEDS).toList()
    }
}
