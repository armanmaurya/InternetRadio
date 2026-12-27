package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.SyncCopyEntity
import com.armanmaurya.internetradio.domain.sync.model.SavedTrack
import com.armanmaurya.internetradio.domain.sync.model.SyncTrack

internal const val TRACK_KIND = "track"

/** Only for songs that have their sync ID. */
internal fun StarredTrackEntity.toSavedTrack() = SavedTrack(
    id = requireNotNull(syncId),
    track = SyncTrack(
        stationId = stationUuid,
        title = trackTitle,
        rawTitle = rawTrackTitle,
        artist = artist.orEmpty(),
        coverUrl = coverArtUrl.orEmpty()
    ),
    starredAt = starredAt
)

/** The row to store. It keeps what only [old], the row of the same song, has: the lyrics don't sync. */
internal fun SavedTrack.toEntity(old: StarredTrackEntity? = null) = StarredTrackEntity(
    id = old?.id ?: 0,
    stationUuid = track.stationId,
    trackTitle = track.title,
    rawTrackTitle = track.rawTitle,
    artist = track.artist.ifEmpty { null },
    coverArtUrl = track.coverUrl.ifEmpty { null },
    starredAt = starredAt,
    lyricsLocator = old?.lyricsLocator,
    syncId = id
)

/** The copy entry, or null when the account removed the song. */
internal fun SyncCopyEntity.toSavedTrack(): SavedTrack? {
    if (removed) return null
    val track = SyncJson.trackFromData(data) ?: return null
    return SavedTrack(id, track, addedAt ?: 0L)
}

/** Songs have no position. */
internal fun trackCopyEntity(id: String, song: SavedTrack?) =
    if (song == null) SyncCopyEntity(TRACK_KIND, id, data = "", position = "", addedAt = null, removed = true)
    else SyncCopyEntity(TRACK_KIND, id, SyncJson.data(song.track), position = "", song.starredAt, removed = false)
