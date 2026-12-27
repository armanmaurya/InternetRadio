package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.random.Random

/** Phones save, correct and remove songs and sync in random order; in the end all have the account's songs. */
class TrackSyncSimulationTest {

    private class Phone(val name: String) {
        val songs = linkedMapOf<String, SavedTrack>()
        var copy = mapOf<String, SavedTrack?>()
        var since = 0L
        var started = false
        val refused = mutableMapOf<String, RefusedChange>()
        var requests = 0

        fun save(station: String, raw: String, at: Long) {
            val id = TrackSyncId.of(station, raw, raw)!!
            if (songs.values.any { it.id == id || (it.track.stationId == station && it.track.title == raw) }) return
            songs[id] = SavedTrack(id, SyncTrack(station, raw, raw), at)
        }

        /** The app corrects a title some time after the song started; two can end up the same. */
        fun correct(id: String, title: String) {
            val song = songs.getValue(id)
            val same = songs.values.find { it.id != id && it.track.stationId == song.track.stationId && it.track.title == title }
            if (same != null && same.id < id) {
                songs -= id
                return
            }
            if (same != null) songs -= same.id
            songs[id] = song.copy(track = song.track.copy(title = title))
        }

        private fun write(merge: TrackSyncRules.Merge) {
            merge.deletes.forEach(songs::remove)
            merge.writes.forEach { songs[it.id] = it }
            copy = if (merge.replaceCopy) merge.copy else copy + merge.copy
        }

        fun sync(server: FakeSyncServer) {
            if (!started) {
                val account = server.sync(0, emptyList())
                write(TrackSyncRules.firstSync(songs.values.toList(), account))
                since = account.version
                started = true
            }
            repeat(20) {
                val batch = StationSyncRules.nextBatch(
                    TrackSyncRules.changes(songs.values.toList(), copy, emptyList()), refused.values, size = { 1 }
                )
                val response = server.sync(since, batch)
                requests++
                write(TrackSyncRules.merge(songs.values.toList(), copy, batch, response, since))
                since = response.version
                val answer = StationSyncRules.refusals(batch, response)
                answer.cleared.forEach(refused::remove)
                if (response.removedTracks.isNotEmpty()) refused.clear()
                answer.refused.forEach { refused[it.id] = it }
                if (batch.isEmpty()) return
            }
            error("$name kept sending changes")
        }
    }

    private val stations = List(2) { UUID(0, it.toLong()).toString() }

    private fun randomChange(phone: Phone, random: Random, time: Long) {
        val song = phone.songs.values.randomOrNull(random)
        when (if (song == null) 0 else random.nextInt(4)) {
            0, 1 -> phone.save(stations.random(random), "raw ${random.nextInt(12)}", time)
            // Few titles, so that different songs often end up with the same one.
            2 -> phone.correct(song!!.id, "Title ${random.nextInt(6)}")
            else -> phone.songs -= song!!.id
        }
    }

    private fun Phone.sorted() = songs.values.sortedBy { it.id }

    /** Without the date: a song removed and saved again between two syncs is no change for the account. */
    private fun List<SavedTrack>.songs() = map { it.id to it.track }

    @Test
    fun `phones end up with the same songs`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val server = FakeSyncServer()
            val phones = listOf(Phone("A"), Phone("B"), Phone("C"))
            repeat(80) { step ->
                val phone = phones.random(random)
                repeat(random.nextInt(1, 4)) { randomChange(phone, random, time = step * 10L + it) }
                if (random.nextBoolean()) phone.sync(server)
            }
            repeat(3) { phones.forEach { it.sync(server) } }

            phones.forEach { phone -> assertEquals("seed $seed, phone ${phone.name}", server.tracks.songs(), phone.sorted().songs()) }
            val titles = server.tracks.map { it.track.stationId to it.track.title }
            assertEquals("seed $seed: no song twice", titles.distinct(), titles)
        }
    }

    @Test
    fun `two phones that correct a title differently while offline both keep the song`() {
        val server = FakeSyncServer()
        val a = Phone("A")
        a.save(stations[0], "raw 1", 1)
        a.save(stations[0], "raw 2", 2)
        a.sync(server)
        val b = Phone("B")
        b.sync(server)
        val (one, two) = a.songs.keys.toList()

        a.correct(one, "raw 2")
        b.correct(two, "raw 1")
        repeat(2) { listOf(a, b).forEach { it.sync(server) } }

        assertTrue(server.tracks.isNotEmpty())
        assertEquals(server.tracks, a.sorted())
        assertEquals(server.tracks, b.sorted())
    }

    @Test
    fun `a removal the account has forgotten stops an edit instead of repeating it`() {
        val server = FakeSyncServer()
        val a = Phone("A")
        a.save(stations[0], "raw 1", 1)
        a.sync(server)
        val b = Phone("B")
        b.sync(server)
        b.songs.clear()
        b.sync(server)
        server.forgetRemovedTracks()

        a.correct(a.songs.keys.single(), "Clean")
        a.sync(server)
        assertTrue(a.songs.isEmpty())
        val before = a.requests
        a.sync(server)
        assertEquals(before + 1, a.requests)
    }

    @Test
    fun `a full account refuses songs once, and takes them when there is room`() {
        val server = FakeSyncServer(maxTracks = 2)
        val phone = Phone("A")
        repeat(3) { phone.save(stations[0], "raw $it", it.toLong()) }
        phone.sync(server)
        assertEquals(2, server.tracks.size)
        assertEquals(1, phone.refused.size)

        phone.songs -= server.tracks.first().id
        repeat(2) { phone.sync(server) }
        assertTrue(phone.refused.isEmpty())
        assertEquals(phone.sorted(), server.tracks)
    }
}
