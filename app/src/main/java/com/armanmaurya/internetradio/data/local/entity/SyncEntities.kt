package com.armanmaurya.internetradio.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The account's copy of one synced item, as the device last knew it: what the library and the
 * account last agreed on. Comparing it with the library shows what changed on this device.
 * [kind] says what the item is ("station" or "track"), so other data can sync without new tables.
 */
@Entity(tableName = "sync_copy", primaryKeys = ["kind", "id"])
data class SyncCopyEntity(
    val kind: String,
    /** Lowercase, as the server returns IDs. */
    val id: String,
    /** The synced fields as the server's JSON; empty when [removed]. */
    val data: String,
    /** Empty when [removed], and for songs. */
    val position: String,
    /** Milliseconds since the epoch. */
    val addedAt: Long?,
    @ColumnInfo(defaultValue = "0")
    val removed: Boolean = false
)

/**
 * Where syncing stands. A row exists only while the device syncs with an account. Stations and
 * saved songs share the row of kind "station", as the server answers both together.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val kind: String,
    val accountId: String,
    /** The last version received from the server; 0 before the first sync. */
    @ColumnInfo(defaultValue = "0")
    val since: Long = 0,
    /**
     * The exact request sent but not answered yet. It is sent again unchanged until an answer
     * comes, so a lost answer neither loses nor repeats a change.
     */
    val pendingRequest: String? = null,
    val lastSyncedAt: Long? = null
)

/**
 * A station that changed here and on the account, until the user chooses. It keeps this device's
 * version. While there is one, nothing is sent to the account.
 */
@Entity(tableName = "sync_conflict")
data class SyncConflictEntity(
    @PrimaryKey val id: String,
    /** Whether another device removed the station; otherwise [fields] differ. */
    val removed: Boolean,
    /** The server's names of the details to choose, separated by commas. */
    val fields: String,
    /** For a removed station, its last details on the account, as in [SyncCopyEntity.data]. */
    val data: String
)

/** A change the server refused, so it is not sent again until the item changes. */
@Entity(tableName = "sync_refused", primaryKeys = ["kind", "id"])
data class SyncRefusedEntity(
    val kind: String,
    val id: String,
    /** add, edit, move or remove, and for songs star, edit_track or unstar. */
    val op: String,
    /** invalid or library_full. */
    val reason: String,
    /** Fingerprint of the item when it was refused. */
    val dataHash: String
)
