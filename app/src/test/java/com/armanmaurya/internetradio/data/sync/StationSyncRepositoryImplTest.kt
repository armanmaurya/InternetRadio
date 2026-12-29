package com.armanmaurya.internetradio.data.sync

import android.app.Application
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.model.Schedule
import com.armanmaurya.internetradio.domain.model.ScheduleType
import com.armanmaurya.internetradio.data.local.entity.toEntity
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real sync, database and JSON on two phones, against a server that follows the real rules. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StationSyncRepositoryImplTest {

    @get:Rule
    val phones = SyncPhones()

    private val rules get() = phones.rules
    private val requests get() = phones.requests

    private fun Phone(name: String) = phones.phone(name)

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
    fun `when both rename a station, the later phone keeps its name and asks`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()

        a.rename(1, "From A")
        a.sync()
        b.rename(1, "From B")
        assertEquals(StationSyncResult.NeedsReview, b.sync())

        assertEquals("From B", b.station(1)?.name)
        assertEquals("From A", rules.library.single().station.name)
        assertEquals(1, b.state().conflicts)
        assertEquals(StationSyncStatus.CONFLICT, runBlocking { b.sync.stationStatuses.first() }[id(1)])
        val conflict = b.conflicts().single() as SyncConflict.Changed
        assertEquals(listOf(StationField.NAME), conflict.fields)
        assertEquals("From B" to "From A", conflict.mine.name to conflict.account.name)
        // It waits without asking the server again and again.
        val before = requests.size
        runBlocking { b.sync.sync(onlyIfChanged = true) }
        assertEquals(before, requests.size)
    }

    @Test
    fun `keeping this device's version brings it to the account and the other phone`() {
        val (a, b) = bothRenamed()
        b.choose(account = false)
        assertEquals(0, b.state().conflicts)
        b.sync()
        a.sync()
        assertEquals("From B", rules.library.single().station.name)
        assertEquals("From B", a.station(1)?.name)
        // The other phone had nothing unsent, so it isn't asked.
        assertEquals(0, a.state().conflicts)
    }

    @Test
    fun `taking the account's version replaces this device's`() {
        val (_, b) = bothRenamed()
        b.choose(account = true)
        assertEquals("From A", b.station(1)?.name)
        assertEquals(0, b.state().conflicts)
        b.sync()
        assertEquals("From A", rules.library.single().station.name)
        assertEquals(StationSyncStatus.SYNCED, runBlocking { b.sync.stationStatuses.first() }[id(1)])
    }

    @Test
    fun `nothing is sent while a conflict waits, but what others change still arrives`() {
        val (a, b) = bothRenamed()
        b.add(2)
        b.move(1, "x")
        b.star(1, "Song")
        a.add(3)
        a.sync()
        val before = requests.size
        assertEquals(StationSyncResult.NeedsReview, b.sync())
        assertEquals(listOf(emptyList<Any>()), requests.drop(before).map { SyncJson.changesOf(it) })
        assertNotNull(b.station(3))
        assertEquals("From B" to "x", b.station(1)?.let { it.name to it.position })
        assertEquals(StationSyncStatus.WAITING, runBlocking { b.sync.stationStatuses.first() }[id(2)])

        // Once the user chose, everything that waited goes out.
        b.choose(account = true)
        assertEquals(StationSyncResult.Synced, b.sync())
        assertEquals(setOf(id(1), id(2), id(3)), rules.library.map { it.id }.toSet())
        assertEquals("From A" to "x", rules.library.first { it.id == id(1) }.let { it.station.name to it.position })
        assertEquals(listOf("Song"), rules.tracks.map { it.track.title })
    }

    @Test
    fun `nothing is sent until the last conflict is settled`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()
        val b = Phone("b")
        b.sync()
        for (n in 1..2) a.rename(n, "From A")
        a.sync()
        for (n in 1..2) b.rename(n, "From B")
        b.sync()

        b.choose(mapOf(b.conflicts().first() to false))
        assertEquals(StationSyncResult.NeedsReview, b.sync())
        assertEquals(listOf("From A", "From A"), rules.library.map { it.station.name })
        b.choose(account = false)
        assertEquals(StationSyncResult.Synced, b.sync())
        assertEquals(listOf("From B", "From B"), rules.library.map { it.station.name })
    }

    @Test
    fun `sending goes on if the user ends the conflict without the review`() {
        val (_, b) = bothRenamed()
        b.add(2)
        b.rename(1, "From A")
        runBlocking { assertEquals(StationSyncResult.Synced, b.sync.sync(onlyIfChanged = true)) }
        assertEquals(listOf(id(1), id(2)), rules.library.map { it.id })
    }

    @Test
    fun `what the server refused before a conflict isn't sent again after it`() {
        rules.maxStations = 1
        val (a, b) = bothRenamed()
        b.choose(account = true)
        b.add(2)
        b.sync()
        assertEquals(1, b.state().notSynced)

        a.rename(1, "Newer from A")
        a.sync()
        b.rename(1, "Newer from B")
        b.sync()
        b.sync()
        assertEquals(1, b.state().notSynced)
        b.choose(account = true)
        val before = requests.size
        b.sync()
        assertEquals(emptyList<Any>(), requests.drop(before).flatMap { SyncJson.changesOf(it) })
    }

    @Test
    fun `it asks again if the account changed before the choice arrived`() {
        val (a, b) = bothRenamed()
        b.choose(account = false)
        a.rename(1, "Newer from A")
        a.sync()
        b.sync()
        assertEquals("From B", b.station(1)?.name)
        assertEquals("Newer from A", (b.conflicts().single() as SyncConflict.Changed).account.name)
    }

    /** Phone b renamed a station that a had renamed first, and has to choose. */
    private fun bothRenamed(): Pair<SyncPhones.Phone, SyncPhones.Phone> {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        a.rename(1, "From A")
        a.sync()
        b.rename(1, "From B")
        b.sync()
        return a to b
    }

    /** Phone a removed a station with a song, while b renamed it and saved another song. */
    private fun removedWhileChanged(): Pair<SyncPhones.Phone, SyncPhones.Phone> {
        val a = Phone("a")
        a.add(1)
        a.star(1, "Old")
        a.sync()
        val b = Phone("b")
        b.sync()
        b.schedule(1)
        a.remove(1)
        a.sync()
        b.rename(1, "From B")
        b.star(1, "New", at = 2_000)
        assertEquals(StationSyncResult.NeedsReview, b.sync())
        return a to b
    }

    @Test
    fun `a station removed elsewhere stays with all its songs while this phone has unsent changes`() {
        val (_, b) = removedWhileChanged()
        assertEquals("From B", b.station(1)?.name)
        assertEquals(listOf("New", "Old"), b.titles(1))
        val conflict = b.conflicts().single() as SyncConflict.Removed
        assertEquals("S1", conflict.before.name)
        assertEquals(listOf(StationField.NAME), conflict.unsent)
        assertEquals(2, conflict.songs)

        // Nothing of it reaches the account until the user chooses.
        b.sync()
        assertTrue(rules.library.isEmpty())
        assertTrue(rules.tracks.isEmpty())
        assertEquals(1, b.state().conflicts)
    }

    @Test
    fun `keeping a station removed elsewhere brings it back everywhere with its songs`() {
        val (a, b) = removedWhileChanged()
        b.choose(account = false)
        b.sync()
        a.sync()
        assertEquals("From B", a.station(1)?.name)
        assertEquals(listOf("New", "Old"), a.titles(1))
        assertEquals(0, b.state().conflicts)
        assertEquals(1, runBlocking { b.db.scheduleDao.getSchedulesForStation(id(1)) }.size)
    }

    @Test
    fun `if the other phone adds the station again, its waiting songs are sent in the same sync`() {
        val (a, b) = removedWhileChanged()
        a.add(1, name = "From B")
        a.sync()
        b.sync()
        assertEquals(0, b.state().conflicts)
        assertEquals(setOf("New", "Old"), rules.tracks.map { it.track.title }.toSet())
    }

    @Test
    fun `agreeing to the removal removes the station here with its songs and schedules`() {
        val (_, b) = removedWhileChanged()
        b.choose(account = true)
        assertNull(b.station(1))
        assertTrue(b.titles(1).isEmpty())
        assertEquals(1, b.alarms.cancelledIds.size)
        assertEquals(emptyList<Any>(), runBlocking { b.db.scheduleDao.getSchedulesForStation(id(1)) })
        b.sync()
        assertTrue(rules.library.isEmpty())
        assertTrue(rules.tracks.isEmpty())
    }

    @Test
    fun `a new song alone is enough to ask about a removed station`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        a.remove(1)
        a.sync()
        b.star(1, "New")
        b.sync()
        assertEquals(listOf("New"), b.titles(1))
        assertEquals(emptyList<StationField>(), (b.conflicts().single() as SyncConflict.Removed).unsent)
    }

    @Test
    fun `a removed station stays removed if the other phone changed it before the removal`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        a.rename(1, "From A")
        a.sync()
        b.remove(1)
        b.sync()
        a.sync()

        assertTrue(rules.library.isEmpty())
        assertTrue(a.order().isEmpty())
        assertTrue(b.order().isEmpty())
    }

    @Test
    fun `signing out with an open conflict keeps this device's version, and signing in asks again`() {
        val (_, b) = bothRenamed()
        val never = phones.phone("never", signedIn = false)
        never.add(1, name = "From B", position = b.station(1)!!.position)
        never.add(2)
        b.add(2)
        b.signOut()
        assertEquals("not sent on the way out", listOf(id(1)), rules.library.map { it.id })
        assertEquals(never.stored(), b.stored())
        assertTrue(b.conflicts().isEmpty())

        b.signIn()
        b.sync()
        assertEquals("From B", b.station(1)?.name)
        assertEquals(1, b.state().conflicts)
    }

    @Test
    fun `only a first sync that finds conflicts asks right away, and once`() {
        fun SyncPhones.Phone.asksNow() = runBlocking { withTimeoutOrNull(100) { sync.reviewNow.first() } } != null
        val (a, b) = bothRenamed()
        assertFalse("found later", b.asksNow())

        val c = Phone("c")
        c.add(1, name = "From C")
        c.sync()
        assertTrue(c.asksNow())
        assertFalse(c.asksNow())

        // One nobody took is dropped with the account.
        c.signOut()
        c.signIn()
        c.sync()
        c.signOut()
        assertFalse(c.asksNow())
        a.sync()
        assertFalse(a.asksNow())
    }

    @Test
    fun `a station removed and added again on one phone comes back everywhere`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        a.remove(1)
        a.sync()
        b.sync()
        assertNull(b.station(1))

        b.add(1, name = "Again")
        b.sync()
        a.sync()
        assertEquals("Again", a.station(1)?.name)
    }

    @Test
    fun `the first sync joins both sides and asks only about a station that differs`() {
        val a = Phone("a")
        a.add(1, name = "Account's")
        a.add(2)
        a.sync()

        val b = Phone("b")
        b.add(1, name = "Phone's")
        b.add(2)
        b.add(5)
        assertEquals(StationSyncResult.NeedsReview, b.sync())
        assertEquals("Phone's", b.station(1)?.name)
        assertEquals("Account's", rules.library.first().station.name)
        assertEquals(listOf(id(1)), b.conflicts().map { it.id })
        assertEquals(listOf(id(1), id(2), id(5)), b.order())
        a.sync()
        assertEquals("not sent before the review", listOf(id(1), id(2)), a.order())

        b.choose(account = false)
        b.sync()
        a.sync()
        assertEquals("Phone's", a.station(1)?.name)
        assertEquals(listOf(id(1), id(2), id(5)), a.order())
    }

    @Test
    fun `an answer that never arrives is sent again unchanged`() {
        val a = Phone("a")
        a.add(1)
        // The first request only fetches; the second carries the add and loses its answer.
        phones.loseAnswerTo = 2
        assertEquals(StationSyncResult.Failed(CloudError.Server), a.sync())
        val lost = requests.last()
        assertNotNull(runBlocking { a.db.syncDao.getState(STATION_KIND)?.pendingRequest })

        a.rename(1, "Changed meanwhile")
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

        a.signOut()
        a.remove(1)
        a.remove(2)
        assertEquals(StationSyncResult.Off, a.sync())

        a.signIn()
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(listOf(id(1), id(2)), rules.library.map { it.id })
        assertEquals(listOf(id(1), id(2)), a.order())
    }

    @Test
    fun `what changed right before signing out still reaches the account`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.sync()
        a.remove(1)
        a.star(2, "Song")
        a.signOut()
        assertEquals(listOf(id(2)), rules.library.map { it.id })
        assertEquals(listOf("Song"), rules.tracks.map { it.track.title })

        // Changes from here on stay on the phone.
        a.remove(2)
        assertEquals(StationSyncResult.Off, a.sync())
        assertEquals(listOf(id(2)), rules.library.map { it.id })
    }

    @Test
    fun `stations added while signed out reach the account after signing in`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        a.signOut()
        a.add(2)
        a.signIn()
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(listOf(id(1), id(2)), a.order())
        assertEquals(listOf(id(1), id(2)), rules.library.map { it.id })
    }

    @Test
    fun `what didn't fit on the account no longer counts as not synced once it is removed here`() {
        rules.maxStations = 1
        rules.maxTracks = 1
        val a = Phone("a")
        (1..3).forEach { a.add(it) }
        listOf("One", "Two", "Three").forEach { a.star(9, it) } // Not in its library
        a.sync()
        assertEquals(2, a.state().notSynced)
        assertEquals(2, a.state().songsNotSynced)

        a.remove((1..3).first { n -> rules.library.none { it.id == id(n) } })
        a.unstar(9, a.titles(9).first { title -> rules.tracks.none { it.track.title == title } })
        val before = requests.size
        runBlocking { a.sync.sync(onlyIfChanged = true) }
        assertEquals(1, a.state().notSynced)
        assertEquals(1, a.state().songsNotSynced)
        assertEquals("nothing to send", before, requests.size)
    }

    @Test
    fun `after signing out a phone is like one that never signed in`() {
        val a = Phone("a")
        val never = phones.phone("never", signedIn = false)
        for (phone in listOf(a, never)) {
            phone.add(1)
            phone.add(2)
            phone.star(1, "Song")
        }
        a.sync()
        assertNotEquals(never.stored(), a.stored())
        a.signOut()
        assertEquals(never.stored(), a.stored())

        // Nothing is recorded from here on either.
        for (phone in listOf(a, never)) {
            phone.add(3)
            phone.rename(1, "Renamed")
            phone.star(3, "Other")
            phone.unstar(1, "Song")
            phone.remove(2)
            assertEquals(StationSyncResult.Off, phone.sync())
        }
        assertEquals(never.stored(), a.stored())
    }

    @Test
    fun `a station added here counts, even if another phone had it and removed it meanwhile`() {
        val a = Phone("a")
        val b = Phone("b")
        a.add(5)
        a.sync()
        b.sync()
        a.add(1, name = "A's")
        a.sync()
        a.remove(1)
        a.sync()

        b.add(1, name = "B's")
        b.sync()
        assertEquals("B's", b.station(1)?.name)
        a.sync()
        assertEquals("B's", a.station(1)?.name)
    }

    @Test
    fun `signing in deletes nothing here, even if the account removed it meanwhile`() {
        val a = Phone("a")
        a.add(1)
        a.add(2)
        a.star(1, "Song")
        a.sync()
        val b = Phone("b")
        b.sync()
        val scheduleId = b.schedule(1)

        b.signOut()
        a.remove(1)
        a.sync()
        b.signIn()
        b.sync()
        assertEquals(setOf(id(1), id(2)), b.order().toSet())
        assertEquals(listOf("Song"), b.titles(1))
        assertEquals(listOf(scheduleId), runBlocking { b.db.scheduleDao.getSchedulesForStation(id(1)) }.map { it.id })

        // What this phone has is the user's, so the account and the other phone get it again.
        a.sync()
        assertEquals(b.order(), a.order())
        assertEquals(listOf("Song"), a.titles(1))
    }

    @Test
    fun `a request left before signing in again after an expired login is numbered for the new login`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        a.add(2)
        phones.loseAnswerTo = requests.size + 1
        a.sync()
        val lost = requests.last()
        assertEquals(2L, SyncJson.batchOf(lost))
        runBlocking { a.store.save(SyncPhones.ACCOUNT, "me@example.com", "token-new") }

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
        val before = requests.size
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(0L, SyncJson.sinceOf(requests[before]))
        assertEquals("other-account", runBlocking { a.db.syncDao.getState(STATION_KIND) }?.accountId)
    }

    @Test
    fun `a station removed on another phone loses its schedules here too`() {
        val a = Phone("a")
        a.add(1)
        a.sync()
        val b = Phone("b")
        b.sync()
        val scheduleId = b.schedule(1)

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
    fun `sync does nothing when it is off`() {
        val a = Phone("a")
        runBlocking { a.store.setStationSync(false) }
        assertEquals(StationSyncResult.Off, a.sync())
        assertEquals(0, requests.size)
    }

    private companion object {
        fun SyncUpdate(entity: StationEntity, name: String) =
            entity.toSyncItem().let { it.copy(station = it.station.copy(name = name)) }.toSyncUpdate()
    }
}
