package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange

/**
 * The rules for syncing saved songs, as plain functions. As in [StationSyncRules], the account is
 * right, the device keeps its copy of each song, and what the user changed is the difference to it.
 *
 * The app finds the artist and cover by itself, and devices can find different ones. So only missing
 * ones are filled in; otherwise two devices would overwrite each other forever.
 */
object TrackSyncRules {
    /** What to write after an answer. */
    data class Merge(
        val writes: List<SavedTrack>,
        val deletes: List<String>,
        /** Deleted songs whose title another song has now: the deleted ID, and the one that stays. */
        val duplicates: Map<String, String>,
        /** Copy entries to store; null means the account removed the song. */
        val copy: Map<String, SavedTrack?>,
        /** The copy is the whole account now: drop entries that are not in [copy]. */
        val replaceCopy: Boolean
    )

    /** Stations with songs here that the account doesn't have. */
    fun unsentStations(library: List<SavedTrack>, copy: Map<String, SavedTrack?>): Set<String> =
        library.filter { copy[it.id] == null }.mapTo(HashSet()) { it.track.stationId }

    /**
     * What the user changed since the copy, to send after [stationChanges]. The account removes the
     * songs of a removed station by itself, so of those only one saved again since is sent. Songs of
     * [undecided] stations wait: another device removed the station, and the user has to choose.
     */
    fun changes(
        library: List<SavedTrack>,
        copy: Map<String, SavedTrack?>,
        stationChanges: List<SyncChange>,
        undecided: Set<String> = emptySet()
    ): List<TrackChange> {
        val account = applied(copy, stationChanges)
        val here = library.mapTo(HashSet()) { it.id }
        val removed = account.keys.filter { it !in here }.map { TrackChange.Unstar(it) }
        val saved = library.filter { it.track.stationId !in undecided }.mapNotNull { mine ->
            val known = account[mine.id] ?: return@mapNotNull TrackChange.Star(mine)
            edit(mine, known)
        }
        return removed + saved
    }

    private fun edit(mine: SavedTrack, known: SavedTrack): TrackChange.Edit? {
        fun missing(mine: String, known: String) = if (known.isEmpty()) mine else ""
        val edit = TrackChange.Edit(
            id = mine.id,
            title = if (mine.track.title == known.track.title) "" else mine.track.title,
            artist = missing(mine.track.artist, known.track.artist),
            coverUrl = missing(mine.track.coverUrl, known.track.coverUrl)
        )
        return edit.takeIf { it != TrackChange.Edit(mine.id) }
    }

    /**
     * Saves the answer to [sent] as for stations: the account's version of a song is taken, and what
     * the account removed goes here too. Only what changed here after the request was built stays,
     * and [changes] sends it next. [since] is the version the request was based on.
     *
     * On the first sync with an account there is no copy yet, so both sides are joined and nothing
     * here is deleted. Nor is a song of the [undecided] stations, as in [changes].
     */
    fun merge(
        library: List<SavedTrack>,
        copy: Map<String, SavedTrack?>,
        sent: List<SyncChange>,
        response: SyncResponse,
        since: Long,
        undecided: Set<String> = emptySet()
    ): Merge {
        // As for stations: the server was restored from a backup, so everything here is sent again.
        val restored = response.full && since > 0
        val before = if (restored) emptyMap() else applied(copy, response.accepted(sent))
        val here = library.associateBy { it.id }

        val songs = LinkedHashMap(here)
        for (account in response.tracks) {
            val mine = here[account.id]
            // Not here any more means removed since, which the next request says.
            if (mine != null) songs[account.id] = merged(mine, before[account.id] ?: mine, account)
            else if (account.id !in before) songs[account.id] = account
        }
        // One that wasn't here when the request was built was saved since.
        songs -= response.removedTracks.filter { it in before && here[it]?.track?.stationId !in undecided }
        // A station can't have a title twice, so a song saved here makes room for the account's.
        val taken = response.tracks.mapNotNull { songs[it.id] }.associate { it.place() to it.id }
        songs.values.removeAll { (taken[it.place()] ?: it.id) != it.id }

        val deletes = here.keys.filter { it !in songs }
        return Merge(
            writes = songs.values.filter { it != here[it.id] },
            deletes = deletes,
            duplicates = duplicates(deletes.map { here.getValue(it) }, songs.values),
            copy = response.tracks.associateBy { it.id } + response.removedTracks.associateWith { null },
            replaceCopy = restored
        )
    }

    /** The songs the account has once it took [changes]: those of a removed station go with it. */
    private fun applied(copy: Map<String, SavedTrack?>, changes: List<SyncChange>): Map<String, SavedTrack> {
        val removedStations = changes.filterIsInstance<SyncChange.Remove>().mapTo(HashSet()) { it.id }
        val songs = LinkedHashMap<String, SavedTrack>()
        for ((id, song) in copy) if (song != null && song.track.stationId !in removedStations) songs[id] = song
        for (change in changes) {
            when (change) {
                is TrackChange.Star -> songs[change.id] = change.item
                is TrackChange.Edit -> songs[change.id]?.let { songs[change.id] = it.titled(change.title.ifEmpty { it.track.title }) }
                is TrackChange.Unstar -> songs -= change.id
                else -> Unit
            }
        }
        return songs
    }

    /** The account's version. What it lacks is filled in from here, and a title corrected since [before] stays. */
    private fun merged(mine: SavedTrack, before: SavedTrack, account: SavedTrack): SavedTrack {
        val title = if (mine.track.title == before.track.title) account.track.title else mine.track.title
        return account.copy(
            track = account.track.copy(
                title = title,
                rawTitle = account.track.rawTitle.ifEmpty { mine.track.rawTitle },
                artist = account.track.artist.ifEmpty { mine.track.artist },
                coverUrl = account.track.coverUrl.ifEmpty { mine.track.coverUrl }
            )
        )
    }

    private fun duplicates(deleted: List<SavedTrack>, songs: Collection<SavedTrack>): Map<String, String> {
        if (deleted.isEmpty()) return emptyMap()
        fun SavedTrack.name() = track.stationId to TrackSyncId.normalize(track.title)
        val names = songs.associate { it.name() to it.id }
        return deleted.mapNotNull { song -> names[song.name()]?.let { song.id to it } }.toMap()
    }

    private fun SavedTrack.titled(title: String) = copy(track = track.copy(title = title))

    /** What only one saved song can have. */
    private fun SavedTrack.place() = track.stationId to track.title
}
