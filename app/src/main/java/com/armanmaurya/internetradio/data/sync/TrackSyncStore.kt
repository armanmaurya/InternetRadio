package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.domain.sync.TrackSyncId
import com.armanmaurya.internetradio.domain.sync.TrackSyncRules
import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange

/**
 * The saved songs as sync sees them, and the account's copy of them. Its functions belong in the
 * same transaction as what happens to the stations.
 */
internal class TrackSyncStore(database: RadioDatabase) {
    private val songs = database.starredTrackDao
    private val sync = database.syncDao

    /** What changed here since the last sync, to send after [stationChanges]. */
    suspend fun changes(stationChanges: List<SyncChange>, undecided: Set<String>): List<TrackChange> =
        TrackSyncRules.changes(library(), copy(), stationChanges, undecided)

    /** Stations with songs here that the account doesn't have. */
    suspend fun unsentStations(): Set<String> = TrackSyncRules.unsentStations(library(), copy())

    /** Saves the answer to a request that was based on version [since]. */
    suspend fun save(sent: List<SyncChange>, response: SyncResponse, since: Long, undecided: Set<String>) =
        write(TrackSyncRules.merge(library(), copy(), sent, response, since, undecided))

    private suspend fun library(): List<SavedTrack> {
        giveIds()
        return songs.getAllWithSyncId().map { it.toSavedTrack() }
    }

    /** Songs get their ID here, so it doesn't matter how they were saved. The same song twice becomes one. */
    private suspend fun giveIds() {
        val new = songs.getAllWithoutSyncId()
        if (new.isEmpty()) return
        val known = rows()
        val changed = LinkedHashMap<String, StarredTrackEntity>()
        for (song in new) {
            val id = TrackSyncId.of(song.stationUuid, song.rawTrackTitle, song.trackTitle) ?: continue
            val same = changed[id] ?: known[id]
            if (same == null) {
                changed[id] = song.copy(syncId = id)
            } else {
                songs.deleteStarredTrackById(song.id)
                changed[id] = same.copy(
                    artist = same.artist ?: song.artist,
                    coverArtUrl = same.coverArtUrl ?: song.coverArtUrl,
                    lyricsLocator = same.lyricsLocator ?: song.lyricsLocator
                )
            }
        }
        songs.updateAll(changed.values.toList())
    }

    private suspend fun rows(): Map<String?, StarredTrackEntity> = songs.getAllWithSyncId().associateBy { it.syncId }

    private suspend fun copy(): Map<String, SavedTrack?> =
        sync.getCopy(TRACK_KIND).associate { it.id to it.toSavedTrack() }

    private suspend fun write(merge: TrackSyncRules.Merge) {
        val before = if (merge.writes.isEmpty() && merge.duplicates.isEmpty()) emptyMap() else rows()
        val lyrics = merge.duplicates.mapNotNull { (id, kept) -> before[id]?.lyricsLocator?.let { kept to it } }
        merge.deletes.forEach { songs.deleteBySyncId(it) }

        // Two songs may have swapped titles, and a station can't have one twice even for a moment.
        for (song in merge.writes) {
            val old = before[song.id] ?: continue
            if (old.trackTitle != song.track.title) songs.update(old.copy(trackTitle = song.id))
        }
        // All at once: an account can bring thousands.
        val (updates, inserts) = merge.writes.partition { it.id in before }
        songs.updateAll(updates.map { it.toEntity(before[it.id]) })
        songs.insertAll(inserts.map { it.toEntity() })
        for ((kept, locator) in lyrics) {
            songs.findBySyncId(kept)?.let { if (it.lyricsLocator == null) songs.update(it.copy(lyricsLocator = locator)) }
        }

        if (merge.replaceCopy) sync.clearCopy(TRACK_KIND)
        sync.upsertCopy(merge.copy.map { (id, song) -> trackCopyEntity(id, song) })
    }
}
