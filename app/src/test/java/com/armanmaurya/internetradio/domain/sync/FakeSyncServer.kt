package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange

/**
 * The server's sync rules from InternetRadio-cloud internal/library, apply.go and track.go, in
 * memory. The first change to arrive wins. One that no longer fits what the account has is left
 * out, and the answer always has the account's side of everything in the request.
 */
class FakeSyncServer(private val maxStations: Int = 2_000, private val maxTracks: Int = 15_000) {
    /** A station or song. Without an item it marks a removed one. */
    private class Row<T>(val item: T?, val version: Long)

    private val stations = linkedMapOf<String, Row<SyncItem>>()
    private val songs = linkedMapOf<String, Row<SavedTrack>>()
    private var version = 0L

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

    fun sync(since: Long, changes: List<SyncChange>): SyncResponse {
        val batch = Batch(since)
        changes.forEachIndexed(batch::apply)
        batch.removeEqualTitles()
        if (batch.changed) version++

        val from = if (since > version) 0 else since // the server was restored from a backup
        val refused = batch.refused.mapTo(HashSet()) { it.id }
        val (sentSongs, sentStations) = changes.partition { it is TrackChange }
        val (liveStations, removedStations) = answer(stations, from, sentStations, refused)
        val (liveSongs, removedSongs) = answer(songs, from, sentSongs, refused)
        return SyncResponse(
            version = version,
            full = from == 0L,
            stations = liveStations,
            removed = removedStations,
            refused = batch.refused,
            tracks = liveSongs.sortedByDescending { it.starredAt },
            removedTracks = removedSongs
        )
    }

    /** What changed after [from], and the account's side of all that was sent, known or not. */
    private fun <T> answer(
        rows: Map<String, Row<T>>, from: Long, sent: List<SyncChange>, refused: Set<String>
    ): Pair<List<T>, List<String>> {
        val ids = sent.mapTo(HashSet()) { it.id }
        val listed = rows.filter { (id, row) -> row.version > from || (id in ids && (row.item != null || id !in refused)) }
        val unknown = ids.filter { it !in rows && it !in refused }
        return listed.values.mapNotNull { it.item } to (listed.filterValues { it.item == null }.keys + unknown).sorted()
    }

    private inner class Batch(private val since: Long) {
        val refused = mutableListOf<SyncRefusal>()
        val changed get() = changedStations.isNotEmpty() || changedSongs.isNotEmpty()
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

        private fun add(item: SyncItem): Boolean {
            if (stations[item.id]?.item != null || removedElsewhere(item.id)) return true
            if (stations.values.count { it.item != null } >= maxStations) return false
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
            val current = row?.item
            return when {
                current != null -> writeSong(song.id, current.filled(song.track.artist, song.track.coverUrl))
                // Removed elsewhere, and the device did not know.
                row != null && song.id !in changedSongs && row.version > since -> true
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
         * A station can't have a song twice. The one that had the title before this batch stays, or
         * the first in the batch if none did.
         */
        fun removeEqualTitles() {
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

        /** Another device removed the station, and this one did not know. */
        private fun removedElsewhere(id: String): Boolean {
            val row = stations[id] ?: return false
            return row.item == null && id !in changedStations && row.version > since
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
