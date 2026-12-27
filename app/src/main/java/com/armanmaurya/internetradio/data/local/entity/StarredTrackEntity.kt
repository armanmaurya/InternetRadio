package com.armanmaurya.internetradio.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "starred_tracks",
    indices = [
        Index(value = ["stationUuid", "trackTitle"], unique = true),
        Index(value = ["stationUuid", "starredAt"]),
        Index(value = ["syncId"], unique = true)
    ]
)
data class StarredTrackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val stationUuid: String,
    val trackTitle: String,
    @ColumnInfo(defaultValue = "")
    val rawTrackTitle: String = "",
    @ColumnInfo(defaultValue = "NULL")
    val artist: String? = null,
    @ColumnInfo(defaultValue = "NULL")
    val coverArtUrl: String? = null,
    @ColumnInfo(defaultValue = "0")
    val starredAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "NULL")
    val lyricsLocator: String? = null,
    /** The same on every device, unlike [id]. Null until the song is first synced. */
    @ColumnInfo(defaultValue = "NULL")
    val syncId: String? = null
)

fun StarredTrackEntity.toTrackHistoryEntity(): TrackHistoryEntity {
    return TrackHistoryEntity(
        id = id,
        stationUuid = stationUuid,
        trackTitle = trackTitle,
        timestamp = starredAt,
        coverArtUrl = coverArtUrl,
        rawTrackTitle = rawTrackTitle,
        isStarred = true,
        artist = artist,
        endTimestamp = starredAt,
        durationMs = 0L,
        lyricsLocator = lyricsLocator
    )
}
