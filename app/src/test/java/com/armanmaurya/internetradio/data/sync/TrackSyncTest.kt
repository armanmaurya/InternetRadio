package com.armanmaurya.internetradio.data.sync

import android.app.Application
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.TrackSyncId
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Saved songs, synced together with the stations. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TrackSyncTest {

    @get:Rule
    val phones = SyncPhones()

    private val rules get() = phones.rules

    @Test
    fun `songs reach the other phone with everything but the lyrics, newest first`() {
        val a = phones.phone("a")
        a.add(1)
        a.star(1, "Old", at = 1_000)
        a.star(1, "New", raw = "NEW (live)", at = 2_000)
        runBlocking {
            a.db.starredTrackDao.updateCoverArt(id(1), "New", "http://cover")
            a.db.starredTrackDao.updateLyricsLocator(id(1), "New", "lyrics")
        }
        assertEquals(StationSyncResult.Synced, a.sync())

        val b = phones.phone("b")
        b.sync()
        assertEquals(listOf("New", "Old"), b.titles(1))
        val song = b.songs(1).first()
        assertEquals("NEW (live)", song.rawTrackTitle)
        assertEquals("http://cover", song.coverArtUrl)
        assertEquals(2_000L, song.starredAt)
        assertNull(song.artist)
        assertNull(song.lyricsLocator)
    }

    @Test
    fun `saving, correcting and removing a song reach the other phone, which keeps its lyrics`() {
        val a = phones.phone("a")
        a.star(1, "RAW TITLE")
        a.star(1, "Gone")
        a.sync()
        val b = phones.phone("b")
        b.sync()
        runBlocking { b.db.starredTrackDao.updateLyricsLocator(id(1), "RAW TITLE", "lyrics") }

        runBlocking { a.db.starredTrackDao.update(a.songs(1).single { it.trackTitle == "RAW TITLE" }.copy(trackTitle = "Clean")) }
        a.unstar(1, "Gone")
        a.star(1, "Added")
        a.sync()
        b.sync()

        assertEquals(setOf("Clean", "Added"), b.titles(1).toSet())
        assertEquals("lyrics", b.songs(1).single { it.trackTitle == "Clean" }.lyricsLocator)
    }

    @Test
    fun `both phones saved the same song before syncing, and end up with it once`() {
        val a = phones.phone("a")
        a.star(1, "Song", at = 1_000)
        a.sync()
        val b = phones.phone("b")
        b.star(1, "song", at = 5_000)
        b.sync()
        a.sync()

        assertEquals(1, rules.tracks.size)
        assertEquals(listOf("Song"), b.titles(1))
        assertEquals(1_000L, b.songs(1).single().starredAt)
    }

    @Test
    fun `an old database with the same song twice syncs it once`() {
        val a = phones.phone("a")
        a.star(1, "Song", raw = "Artist - Song", at = 1_000)
        a.star(1, "Artist - Song", raw = "", at = 2_000)
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(1, rules.tracks.size)
        assertEquals(listOf("Song"), a.titles(1))
    }

    @Test
    fun `titles that swap places on another phone arrive`() {
        val a = phones.phone("a")
        a.star(1, "One", raw = "1")
        a.star(1, "Two", raw = "2")
        a.sync()
        val b = phones.phone("b")
        b.sync()

        fun retitle(from: String, to: String) =
            runBlocking { a.db.starredTrackDao.update(a.songs(1).single { it.trackTitle == from }.copy(trackTitle = to)) }
        retitle("One", "Three")
        retitle("Two", "One")
        retitle("Three", "Two")
        a.sync()
        b.sync()
        assertEquals(mapOf("1" to "Two", "2" to "One"), b.songs(1).associate { it.rawTrackTitle to it.trackTitle })
    }

    @Test
    fun `a song whose answer never arrives is sent again unchanged`() {
        val a = phones.phone("a")
        a.star(1, "Song")
        phones.loseAnswerTo = 2
        assertEquals(StationSyncResult.Failed(CloudError.Server), a.sync())
        val lost = phones.requests.last()

        a.unstar(1, "Song")
        a.sync()
        assertEquals(2, phones.requests.count { it == lost })
        assertTrue(rules.tracks.isEmpty())
        assertTrue(a.titles(1).isEmpty())
    }

    @Test
    fun `the first sync joins the songs of both sides`() {
        val a = phones.phone("a")
        a.add(1)
        a.star(1, "From a")
        a.sync()
        val b = phones.phone("b")
        b.add(2)
        b.star(1, "Also from b") // Not in its library
        b.star(2, "From b")
        assertEquals(StationSyncResult.Synced, b.sync())

        assertEquals(setOf("From a", "Also from b"), b.titles(1).toSet())
        assertEquals(listOf("From b"), b.titles(2))
        assertEquals(setOf("From a", "Also from b", "From b"), rules.tracks.map { it.track.title }.toSet())
    }

    @Test
    fun `songs saved while signed out reach the account after signing in, and ones removed there come back`() {
        val a = phones.phone("a")
        val b = phones.phone("b")
        a.star(1, "Kept")
        a.star(1, "Removed")
        a.sync()
        b.sync()

        a.signOut()
        a.star(1, "New", at = 3_000)
        b.unstar(1, "Removed")
        b.sync()
        a.signIn()
        a.sync()
        assertEquals(setOf("Kept", "New", "Removed"), a.titles(1).toSet())
        assertEquals(setOf("Kept", "New", "Removed"), rules.tracks.map { it.track.title }.toSet())
    }

    @Test
    fun `removing a station while sync is on removes its songs on every device`() {
        val a = phones.phone("a")
        val b = phones.phone("b")
        a.add(1)
        a.add(2)
        a.star(1, "Gone")
        a.star(2, "Stays")
        a.sync()
        b.sync()

        b.remove(1)
        assertTrue(b.titles(1).isEmpty())
        b.sync()
        a.sync()
        assertEquals(listOf(id(2)), a.order())
        assertTrue(a.titles(1).isEmpty())
        assertEquals(listOf("Stays"), a.titles(2))
        assertEquals(listOf("Stays"), rules.tracks.map { it.track.title })
    }

    @Test
    fun `removing a station sends only its ID, and nothing for each of its songs`() {
        val a = phones.phone("a")
        a.add(1)
        a.star(1, "One")
        a.star(1, "Two")
        a.sync()
        a.remove(1)
        a.sync()
        val changes = JsonParser.parseString(phones.requests.last()).asJsonObject.getAsJsonArray("changes")
        assertEquals("""[{"id":"${id(1)}","op":"remove"}]""", changes.toString())
        assertTrue(rules.tracks.isEmpty())
    }

    @Test
    fun `a song saved again after its station was removed is kept`() {
        val a = phones.phone("a")
        val b = phones.phone("b")
        a.add(1)
        a.star(1, "Song")
        a.star(1, "Other")
        a.sync()
        b.sync()

        a.remove(1)
        a.star(1, "Song", at = 2_000) // The station still plays
        a.sync()
        b.sync()
        assertEquals(listOf("Song"), a.titles(1))
        assertEquals(listOf("Song"), b.titles(1))
        assertTrue(b.order().isEmpty())
    }

    @Test
    fun `removing a station also removes songs from it that this device hasn't seen`() {
        val a = phones.phone("a")
        val b = phones.phone("b")
        a.add(1)
        a.sync()
        b.sync()
        b.star(1, "Only b knows it")
        b.sync()

        a.remove(1)
        a.sync()
        b.sync()
        assertTrue(rules.tracks.isEmpty())
        assertTrue(a.titles(1).isEmpty())
        assertTrue(b.titles(1).isEmpty())
    }

    @Test
    fun `a song saved before the removal of its station was known goes too`() {
        val a = phones.phone("a")
        val b = phones.phone("b")
        a.add(1)
        a.sync()
        b.sync()

        a.remove(1)
        a.sync()
        b.star(1, "Too late")
        b.sync()
        assertTrue(rules.tracks.isEmpty())
        assertTrue(b.titles(1).isEmpty())
    }

    @Test
    fun `removing a station while sync is off keeps its songs, here and on the account`() {
        val a = phones.phone("a")
        a.add(1)
        a.star(1, "Song")
        a.sync()
        runBlocking { a.sync.setEnabled(false) }

        a.remove(1)
        assertEquals(listOf("Song"), a.titles(1))
        assertEquals(1, rules.tracks.size)
    }

    @Test
    fun `a long first sync goes on after the server asks to wait`() {
        val a = phones.phone("a")
        repeat(1_200) { a.star(1, "Song $it") }
        phones.waitAt[3] = 1
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(1_200, rules.tracks.size)
        // The request that was turned down is sent again unchanged.
        assertEquals(phones.requests[2], phones.requests[3])
        assertNull(a.state().error)
        assertFalse(a.state().syncing)
    }

    @Test
    fun `a long wait ends the sync and says so`() {
        val a = phones.phone("a")
        phones.waitAt[1] = 3_000
        assertEquals(StationSyncResult.Failed(CloudError.TooManyRequests(3_000)), a.sync())
        assertEquals(CloudError.TooManyRequests(3_000), a.state().error)
    }

    @Test
    fun `thousands of songs upload in one sync`() {
        val a = phones.phone("a")
        runBlocking {
            a.db.starredTrackDao.insertAll(List(6_000) {
                StarredTrackEntity(stationUuid = id(it % 40), trackTitle = "Song $it", rawTrackTitle = "Song $it")
            })
        }
        assertEquals(StationSyncResult.Synced, a.sync())
        assertEquals(6_000, rules.tracks.size)
        val b = phones.phone("b")
        b.sync()
        assertEquals(150, b.titles(1).size)
    }

    @Test
    fun `songs of a station with an old ID wait until it is fixed`() {
        val a = phones.phone("a")
        runBlocking {
            a.db.stationDao.insertStation(
                StationEntity("old-station", "Old", "http://o", isFavorite = true, position = "V")
            )
        }
        a.star(0, "Song", stationId = "old-station")
        a.sync()
        assertTrue(rules.tracks.isEmpty())

        runBlocking { a.sync.fixIds() }
        val song = rules.tracks.single()
        assertEquals(rules.library.single().id, song.track.stationId)
        assertEquals(TrackSyncId.of(song.track.stationId, "Song", ""), song.id)
    }

    @Test
    fun `signing out forgets the songs' place with the account`() {
        val a = phones.phone("a")
        a.star(1, "Song")
        a.sync()
        runBlocking { a.sync.setEnabled(false) }
        a.unstar(1, "Song")
        runBlocking { a.sync.setEnabled(true) }
        a.sync()
        assertEquals(listOf("Song"), a.titles(1))
        assertEquals(1, rules.tracks.size)
    }
}
