package com.armanmaurya.internetradio.domain.sync

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/** Gives a saved song the same ID on every device, so devices that save the same song agree on it. */
object TrackSyncId {
    /**
     * A version 5 UUID of the title within the station. It uses the title as the station sent it,
     * because the app corrects the other one later. Null when the station's ID can't sync.
     */
    fun of(stationId: String, rawTitle: String, title: String): String? {
        val name = normalize(rawTitle.ifBlank { title })
        if (!StationSyncRules.isSyncable(stationId) || name.isEmpty()) return null
        val station = UUID.fromString(stationId)
        val hash = ByteBuffer.wrap(
            MessageDigest.getInstance("SHA-1").run {
                update(ByteBuffer.allocate(16).putLong(station.mostSignificantBits).putLong(station.leastSignificantBits).array())
                digest(name.toByteArray())
            }
        )
        val version5 = hash.long and 0xF000L.inv() or 0x5000L
        val variant = hash.long and (3L shl 62).inv() or (1L shl 63)
        return UUID(version5, variant).toString()
    }

    /** How the app compares titles everywhere. */
    fun normalize(title: String): String = title.trim().lowercase(Locale.ROOT)
}
