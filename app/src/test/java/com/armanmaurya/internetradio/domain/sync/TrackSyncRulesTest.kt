package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.SyncTrack
import com.armanmaurya.internetradio.domain.sync.model.TrackChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSyncRulesTest {
    private fun song(
        id: String, title: String = "Song $id", artist: String = "", cover: String = "", station: String = "s", at: Long = 1_000
    ) = SavedTrack(id, SyncTrack(station, title, "raw $id", artist, cover), at)

    private fun answer(
        tracks: List<SavedTrack> = emptyList(), removed: List<String> = emptyList(), full: Boolean = false,
        refused: List<SyncRefusal> = emptyList()
    ) = SyncResponse(9, full, stations = emptyList(), removed = emptyList(), refused, tracks, removed)

    private fun copyOf(vararg songs: SavedTrack) = songs.associateBy { it.id }

    /** What is sent when no station changed. */
    private fun changes(library: List<SavedTrack>, copy: Map<String, SavedTrack?>) =
        TrackSyncRules.changes(library, copy, stationChanges = emptyList())

    @Test
    fun `it sends songs saved and removed here`() {
        val changes = changes(
            library = listOf(song("new"), song("same"), song("again")),
            copy = copyOf(song("same"), song("gone")) + ("again" to null)
        )
        assertEquals(
            setOf(TrackChange.Unstar("gone"), TrackChange.Star(song("new")), TrackChange.Star(song("again"))),
            changes.toSet()
        )
    }

    @Test
    fun `an edit holds only what is new, and never replaces an artist or cover the account has`() {
        val changes = changes(
            library = listOf(
                song("title", title = "Clean"),
                song("details", artist = "Artist", cover = "http://c"),
                song("other", artist = "B", cover = "http://b")
            ),
            copy = copyOf(song("title"), song("details"), song("other", artist = "A", cover = "http://a"))
        )
        assertEquals(
            listOf(
                TrackChange.Edit("title", title = "Clean"),
                TrackChange.Edit("details", artist = "Artist", coverUrl = "http://c")
            ),
            changes
        )
    }

    @Test
    fun `the songs of a removed station go with it, so only one saved again since is sent`() {
        val again = song("again", at = 2_000)
        val changes = TrackSyncRules.changes(
            library = listOf(again),
            copy = copyOf(song("gone"), song("again"), song("other", station = "t")),
            stationChanges = listOf(SyncChange.Remove("s"))
        )
        assertEquals(listOf(TrackChange.Unstar("other"), TrackChange.Star(again)), changes)
    }

    @Test
    fun `songs of a station the user has to decide about are neither removed nor sent`() {
        val library = listOf(song("old"), song("new"), song("other", station = "t"))
        val copy = copyOf(song("old"), song("other", station = "t"))
        assertEquals(setOf("s"), TrackSyncRules.unsentStations(library, copy))

        val merge = TrackSyncRules.merge(
            library, copy, sent = emptyList(), answer(removed = listOf("old", "other")), since = 5, undecided = setOf("s")
        )
        assertEquals(listOf("other"), merge.deletes)
        val here = library.take(2)
        assertTrue(TrackSyncRules.changes(here, merge.copy, emptyList(), undecided = setOf("s")).isEmpty())
        // Once the station is added again, all of its songs go with it.
        assertEquals(here.map { TrackChange.Star(it) }, TrackSyncRules.changes(here, merge.copy, emptyList()))
    }

    @Test
    fun `songs saved and removed on another device arrive here`() {
        val merge = TrackSyncRules.merge(
            library = listOf(song("old")), copy = copyOf(song("old")), sent = emptyList(),
            response = answer(tracks = listOf(song("new")), removed = listOf("old")), since = 5
        )
        assertEquals(listOf(song("new")), merge.writes)
        assertEquals(listOf("old"), merge.deletes)
        assertEquals(mapOf("new" to song("new"), "old" to null), merge.copy)
    }

    @Test
    fun `the account's version of a song is taken, and only what it lacks is filled in from here`() {
        val mine = song("a", artist = "Found here", cover = "http://mine")
        val merge = TrackSyncRules.merge(
            listOf(mine), copyOf(song("a")), emptyList(),
            answer(listOf(song("a", title = "Clean", cover = "http://account"))), since = 5
        )
        assertEquals(listOf(song("a", title = "Clean", artist = "Found here", cover = "http://account")), merge.writes)
        assertEquals(listOf(TrackChange.Edit("a", artist = "Found here")), changes(merge.writes, merge.copy))
    }

    @Test
    fun `when both corrected a title, the account's version is taken and nothing is sent again`() {
        val theirs = song("a", title = "Theirs")
        val sent = listOf(TrackChange.Edit("a", title = "Mine"))
        val merge = TrackSyncRules.merge(listOf(song("a", title = "Mine")), copyOf(song("a")), sent, answer(listOf(theirs)), since = 5)
        assertEquals(listOf(theirs), merge.writes)
        assertTrue(changes(merge.writes, merge.copy).isEmpty())
    }

    @Test
    fun `a title corrected while the song was on its way stays, and is sent next`() {
        val sent = listOf(TrackChange.Star(song("a", title = "RAW TITLE")))
        val library = listOf(song("a", title = "Clean"))
        val merge = TrackSyncRules.merge(library, emptyMap(), sent, answer(listOf(song("a", title = "RAW TITLE"))), since = 5)

        assertTrue(merge.writes.isEmpty())
        assertEquals(listOf(TrackChange.Edit("a", title = "Clean")), changes(library, merge.copy))
    }

    @Test
    fun `a song removed while it was on its way doesn't come back`() {
        val sent = listOf(TrackChange.Star(song("a")))
        val merge = TrackSyncRules.merge(emptyList(), emptyMap(), sent, answer(listOf(song("a"))), since = 5)

        assertTrue(merge.writes.isEmpty())
        assertEquals(listOf(TrackChange.Unstar("a")), changes(emptyList(), merge.copy))
    }

    @Test
    fun `a song saved here and since removed elsewhere is removed here, even if the first answer was lost`() {
        val sent = listOf(TrackChange.Star(song("a")))
        val merge = TrackSyncRules.merge(listOf(song("a")), emptyMap(), sent, answer(removed = listOf("a")), since = 5)
        assertEquals(listOf("a"), merge.deletes)
    }

    @Test
    fun `a song saved again while the request was on its way outlives its removal`() {
        val again = song("a", at = 2_000)
        for (sent in listOf(TrackChange.Unstar("a"), SyncChange.Remove("s"))) {
            val merge = TrackSyncRules.merge(listOf(again), copyOf(song("a")), listOf(sent), answer(removed = listOf("a")), since = 5)
            assertTrue(merge.deletes.isEmpty())
            assertEquals(listOf(TrackChange.Star(again)), changes(listOf(again), merge.copy))
        }
    }

    @Test
    fun `a song removed elsewhere is removed here, even if it was corrected here`() {
        val sent = listOf(TrackChange.Edit("a", title = "Clean"))
        val merge = TrackSyncRules.merge(
            listOf(song("a", title = "Clean")), copyOf(song("a")), sent, answer(removed = listOf("a")), since = 5
        )
        assertEquals(listOf("a"), merge.deletes)
        assertEquals(mapOf("a" to null), merge.copy)
    }

    @Test
    fun `a song the server refused stays here`() {
        val merge = TrackSyncRules.merge(
            listOf(song("a")), emptyMap(), listOf(TrackChange.Star(song("a"))),
            answer(removed = listOf("a"), refused = listOf(SyncRefusal(0, "a", "library_full"))), since = 5
        )
        assertTrue(merge.deletes.isEmpty())
    }

    @Test
    fun `when the server was restored from a backup, songs it lost are sent again`() {
        val library = listOf(song("a", title = "Clean"))
        val sent = listOf(TrackChange.Edit("a", title = "Clean"))
        val merge = TrackSyncRules.merge(library, copyOf(song("a")), sent, answer(full = true), since = 50)

        assertTrue(merge.deletes.isEmpty())
        assertTrue(merge.replaceCopy)
        assertEquals(listOf(TrackChange.Star(library.single())), changes(library, merge.copy))
    }

    @Test
    fun `a song from the account takes the place of one saved here with the same title`() {
        val account = song("1", title = "Same")
        val here = song("2", title = "Same")
        val merge = TrackSyncRules.merge(listOf(here), emptyMap(), emptyList(), answer(listOf(account)), since = 5)
        assertEquals(listOf(account), merge.writes)
        assertEquals(listOf("2"), merge.deletes)
        assertEquals(mapOf("2" to "1"), merge.duplicates)
        assertTrue(changes(merge.writes, merge.copy).isEmpty())
    }

    @Test
    fun `when the account keeps one of two songs with the same title, the other one is known as its duplicate`() {
        val kept = song("1", title = "Same")
        val merge = TrackSyncRules.merge(
            listOf(song("2", title = "same ")), emptyMap(), listOf(TrackChange.Star(song("2", title = "same "))),
            answer(listOf(kept), removed = listOf("2")), since = 5
        )
        assertEquals(listOf("2"), merge.deletes)
        assertEquals(mapOf("2" to "1"), merge.duplicates)
    }

    @Test
    fun `two songs can swap their titles`() {
        val before = listOf(song("1", title = "One"), song("2", title = "Two"))
        val after = listOf(song("1", title = "Two"), song("2", title = "One"))
        val merge = TrackSyncRules.merge(before, before.associateBy { it.id }, emptyList(), answer(after), since = 5)
        assertEquals(after, merge.writes)
        assertTrue(merge.deletes.isEmpty())
    }

    @Test
    fun `the same title at another station is another song`() {
        val here = song("1", title = "Same")
        val there = song("2", title = "Same", station = "other")
        val merge = TrackSyncRules.merge(listOf(here), copyOf(here), emptyList(), answer(listOf(there)), since = 5)
        assertEquals(listOf(there), merge.writes)
        assertTrue(merge.deletes.isEmpty())
    }

    @Test
    fun `the first sync joins both sides, takes the account's version and deletes nothing here`() {
        val library = listOf(song("both", title = "Mine", at = 5), song("here"), song("removed"))
        val account = answer(
            tracks = listOf(song("both", title = "Account's"), song("there")), removed = listOf("removed"), full = true
        )
        val first = TrackSyncRules.merge(library, copy = emptyMap(), sent = emptyList(), account, since = 0)

        assertEquals(setOf(song("both", title = "Account's"), song("there")), first.writes.toSet())
        assertTrue(first.deletes.isEmpty())
        val after = listOf(song("both", title = "Account's"), song("there"), song("here"), song("removed"))
        assertEquals(listOf(TrackChange.Star(song("here")), TrackChange.Star(song("removed"))), changes(after, first.copy))
    }
}
