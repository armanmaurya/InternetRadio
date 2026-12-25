package com.armanmaurya.internetradio.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The account's copy of one synced item, as the device last knew it: what the library and the
 * account last agreed on. Comparing it with the library shows what changed on this device.
 * [kind] says what the item is ("station" for now), so other data can sync without new tables.
 */
@Entity(tableName = "sync_copy", primaryKeys = ["kind", "id"])
data class SyncCopyEntity(
    val kind: String,
    /** Lowercase, as the server returns IDs. */
    val id: String,
    /** The synced fields as the server's JSON; empty when [removed]. */
    val data: String,
    /** Empty when [removed]. */
    val position: String,
    /** Milliseconds since the epoch. */
    val addedAt: Long?,
    @ColumnInfo(defaultValue = "0")
    val removed: Boolean = false
)

/** Where syncing one kind of item stands. A row exists only while it syncs with an account. */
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

/** A change the server refused, so it is not sent again until the item changes. */
@Entity(tableName = "sync_refused", primaryKeys = ["kind", "id"])
data class SyncRefusedEntity(
    val kind: String,
    val id: String,
    /** add, edit, move or remove. */
    val op: String,
    /** invalid or library_full. */
    val reason: String,
    /** Fingerprint of the item when it was refused. */
    val dataHash: String
)

/**
 * An item the user keeps on this device only: it is never sent and never changed by sync.
 * [removeFromAccount] is true while the account still holds a copy that has to be removed.
 */
@Entity(tableName = "sync_excluded", primaryKeys = ["kind", "id"])
data class SyncExcludedEntity(
    val kind: String,
    val id: String,
    @ColumnInfo(defaultValue = "0")
    val removeFromAccount: Boolean = false
)
