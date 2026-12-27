package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange

/**
 * The server's sync rules from InternetRadio-cloud internal/library, apply.go and track.go, in
 * memory. The first change to arrive wins, and one that no longer fits what the account has is left
 * out. What the user adds always counts. The answer always has the account's side of everything in
 * the request.
 */
class FakeSyncServer(var maxStations: Int = 2_000, var maxTracks: Int = 15_000) {
    /** A station or song. Without an item it marks a removed one. */
    private class Row<T>(val item: T?, val version: Long)

    private var stations = LinkedHashMap<String, Row<SyncItem>>()
    private var songs = LinkedHashMap<String, Row<SavedTrack>>()
    private var version = 0L

    /** The number of the last request taken from each login. */
    private val lastBatch = HashMap<String, Long>()

    /** In the user's order. */
    val library: List<SyncItem>
        get() = stations.values.mapNotNull { it.item }.sortedWith(compareBy({ it.position }, { it.id }))

    /** Sorted by ID. */
    val tracks: List<SavedTrack>
        get() = songs.values.mapNotNull { it.item }.sortedBy { it.id }

    /** As when the oldest markers of removed songs made room for new ones. */
    fun forgetRemovedTracks() {
        songs.values.removeAll { it.item == null }
    }

    /** Each [login] numbers its requests with [batch]. One that was taken before only gets its answer again. */
    fun sync(since: Long, changes: List<SyncChange>, login: String = "", batch: Long = Long.MAX_VALUE): SyncResponse {
        val from = if (since > version) 0 else since // the server was restored from a backup
        val request = Request(from, repeat = batch <= (lastBatch[login] ?: 0))
        changes.forEachIndexed(request::apply)
        if (changes.isNotEmpty() && !request.repeat) request.save(login, batch)

        val refused = request.refused.mapTo(HashSet()) { it.id }
        val (sentSongs, sentStations) = changes.partition { it is TrackChange }
        val (liveStations, removedStations) = answer(stations, from, sentStations, refused)
        val (liveSongs, removedSongs) = answer(songs, from, sentSongs, refused)
        return SyncResponse(
            version = version,
            full = from == 0L,
            stations = liveStations,
            removed = removedStations,
            refused = request.refused,
            tracks = liveSongs.sortedByDescending { it.starredAt },
            removedTracks = removedSongs
        )
    }

    /** What changed after [from], and the account's side of all that was sent, known or not. */
    private fun <T> answer(
        rows: Map<String, Row<T>>, from: Long, sent: List<SyncChange>, refused: Set<String>
    ): Pair<List<T>, List<String>> {
        val ids = sent.mapTo(HashSet()) { it.id }
        val listed = rows.filter { (id, row) ->
            when {
                row.item != null -> row.version > from || id in ids
                id in ids -> row.version > from || id !in refused
                // A device that is signing in isn't told, or it would lose the user's own.
                else -> row.version > from && from > 0
            }
        }
        val unknown = ids.filter { it !in rows && it !in refused }
        return listed.values.mapNotNull { it.item } to (listed.filterValues { it.item == null }.keys + unknown).sorted()
    }

    private inner class Request(private val since: Long, val repeat: Boolean) {
        val refused = mutableListOf<SyncRefusal>()
        private val stations = LinkedHashMap(this@FakeSyncServer.stations)
        private val songs = LinkedHashMap(this@FakeSyncServer.songs)
        private val changedStations = HashSet<String>()
        private val changedSongs = LinkedHashSet<String>()
        private val titles = songs.mapNotNull { (id, row) -> row.item?.let { id to it.title() } }.toMap()

        fun apply(index: Int, change: SyncChange) {
            val accepted = when (change) {
                is SyncChange.Add -> add(change.item)
                is SyncChange.Edit -> edit(change)
                is SyncChange.Move -> move(change)
                is SyncChange.Remove -> remove(change.id)
                is TrackChange.Star -> star(change.item)
                is TrackChange.Edit -> correct(change)
                is TrackChange.Unstar -> unstar(change.id)
            }
            if (!accepted) refused += SyncRefusal(index, change.id, "library_full")
        }

        fun save(login: String, batch: Long) {
            removeEqualTitles()
            this@FakeSyncServer.stations = stations
            this@FakeSyncServer.songs = songs
            if (changedStations.isNotEmpty() || changedSongs.isNotEmpty()) version++
            if (batch != Long.MAX_VALUE) lastBatch[login] = batch
        }

        private fun add(item: SyncItem): Boolean {
            val row = stations[item.id]
            if (row?.item != null) return true
            if (repeat && item.id !in changedStations) return takenBefore(row)
            if (!repeat && stations.values.count { it.item != null } >= maxStations) return false
            return write(item.id, item)
        }

        private fun edit(change: SyncChange.Edit): Boolean {
            val item = stations[change.id]?.item ?: return true
            val station = change.fields.filter { it.field.get(item.station) == it.from }
                .fold(item.station) { station, edit -> edit.field.set(station, edit.to) }
            return write(change.id, item.copy(station = station))
        }

        private fun move(change: SyncChange.Move): Boolean {
            val item = stations[change.id]?.item ?: return true
            return if (item.position == change.from) write(change.id, item.copy(position = change.to)) else true
        }

        /** Its songs go with it, also those the device doesn't know. */
        private fun remove(id: String): Boolean {
            if (stations[id]?.item == null) return true
            songs.filterValues { it.item?.track?.stationId == id }.keys.toList().forEach { writeSong(it, null) }
            return write(id, null)
        }

        private fun star(song: SavedTrack): Boolean {
            val row = songs[song.id]
            return when {
                row?.item != null -> writeSong(song.id, row.item.filled(song.track.artist, song.track.coverUrl))
                repeat -> takenBefore(row)
                removedElsewhere(song.track.stationId) -> writeSong(song.id, null)
                songs.values.count { it.item != null } >= maxTracks -> false
                else -> writeSong(song.id, song)
            }
        }

        private fun correct(change: TrackChange.Edit): Boolean {
            val song = songs[change.id]?.item?.filled(change.artist, change.coverUrl) ?: return true
            return writeSong(change.id, song.copy(track = song.track.copy(title = change.title.ifEmpty { song.track.title })))
        }

        private fun unstar(id: String): Boolean = if (songs[id]?.item == null) true else writeSong(id, null)

        /**
         * A station can't have a song twice. The one that had the title before this request stays, or
         * the first in the request if none did.
         */
        private fun removeEqualTitles() {
            for (id in changedSongs.toList()) {
                val title = songs.getValue(id).item?.title() ?: continue
                if (titles[id] == title) continue
                val twice = songs.any { (other, row) ->
                    other != id && row.item?.title() == title &&
                        (titles[other] == title || other !in changedSongs || changedSongs.indexOf(other) < changedSongs.indexOf(id))
                }
                if (twice) writeSong(id, null)
            }
        }

        /** Whether a new item that is missing now was there after the first time, or didn't fit. */
        private fun takenBefore(row: Row<*>?) = row != null && row.version > since

        /** Another device removed the station, and this one did not know. */
        private fun removedElsewhere(id: String): Boolean {
            val row = stations[id] ?: return false
            return row.item == null && id !in changedStations && since > 0 && row.version > since
        }

        private fun write(id: String, item: SyncItem?): Boolean {
            if (id !in stations || stations.getValue(id).item != item) {
                stations[id] = Row(item, version + 1)
                changedStations += id
            }
            return true
        }

        private fun writeSong(id: String, song: SavedTrack?): Boolean {
            // A marker is written again even if there is one, so the device hears of it.
            if (song == null || songs[id]?.item != song) {
                songs[id] = Row(song, version + 1)
                changedSongs += id
            }
            return true
        }
    }

    private fun SavedTrack.title() = track.stationId to TrackSyncId.normalize(track.title)

    private fun SavedTrack.filled(artist: String, coverUrl: String) = copy(
        track = track.copy(artist = track.artist.ifEmpty { artist }, coverUrl = track.coverUrl.ifEmpty { coverUrl })
    )
}
