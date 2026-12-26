package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse

/** The server's sync rules from InternetRadio-cloud internal/library/apply.go, in memory. */
class FakeSyncServer(private val maxStations: Int = 2_000) {
    private class Row(var item: SyncItem?, var version: Long, var ownGone: Boolean = false)

    private val rows = linkedMapOf<String, Row>()
    private var version = 0L

    val library: List<SyncItem>
        get() = rows.values.mapNotNull { it.item }.sortedWith(compareBy({ it.position }, { it.id }))

    fun sync(since: Long, changes: List<SyncChange>): SyncResponse {
        rows.values.forEach { it.ownGone = false }
        val conflicts = mutableMapOf<Pair<String, String>, Boolean?>() // value: account removed it
        val refused = mutableListOf<SyncRefusal>()
        val changed = mutableSetOf<String>()
        fun settle(id: String, field: String, agreed: Boolean, accountRemoved: Boolean? = null) {
            if (agreed) conflicts.remove(id to field) else conflicts[id to field] = accountRemoved
        }
        fun forget(id: String) = conflicts.keys.removeAll { it.first == id }

        changes.forEachIndexed { index, change ->
            val row = rows[change.id]
            when (change) {
                is SyncChange.Add -> {
                    val current = row?.item
                    if (current != null) {
                        forget(change.id)
                        StationField.entries.forEach {
                            settle(change.id, it.wireName, it.get(current.station) == it.get(change.item.station))
                        }
                        settle(change.id, "position", current.position == change.item.position)
                    } else if (row != null && !row.ownGone && row.version > since) {
                        settle(change.id, "removed", false, accountRemoved = true)
                    } else if (rows.values.count { it.item != null } >= maxStations) {
                        refused += SyncRefusal(index, change.id, "library_full")
                    } else {
                        rows[change.id] = Row(change.item, row?.version ?: 0)
                        changed += change.id
                        forget(change.id)
                    }
                }
                is SyncChange.Edit -> {
                    val current = row?.item
                    if (current == null) {
                        settle(change.id, "removed", false, accountRemoved = true)
                    } else {
                        var station = current.station
                        for (edit in change.fields) {
                            val account = edit.field.get(current.station)
                            if (account == edit.from) station = edit.field.set(station, edit.to)
                            settle(change.id, edit.field.wireName, account == edit.from || account == edit.to)
                        }
                        if (station != current.station) {
                            row.item = current.copy(station = station)
                            changed += change.id
                        }
                    }
                }
                is SyncChange.Move -> {
                    val current = row?.item
                    if (current == null) {
                        settle(change.id, "removed", false, accountRemoved = true)
                    } else {
                        settle(change.id, "position", current.position == change.from || current.position == change.to)
                        if (current.position == change.from && change.from != change.to) {
                            row.item = current.copy(position = change.to)
                            changed += change.id
                        }
                    }
                }
                is SyncChange.Remove -> {
                    forget(change.id)
                    val current = row?.item ?: return@forEachIndexed
                    val unchanged = current.position == change.position &&
                        StationField.entries.all { it.get(current.station) == it.get(change.station) }
                    if (!unchanged) {
                        settle(change.id, "removed", false, accountRemoved = false)
                    } else {
                        row.item = null
                        row.ownGone = true
                        changed += change.id
                    }
                }
            }
        }
        if (changed.isNotEmpty()) {
            version++
            changed.forEach { rows.getValue(it).version = version }
        }
        val inConflict = conflicts.keys.map { it.first }.toSet()
        val accountRemoved = conflicts.filter { it.value == true }.keys.map { it.first }.toSet()
        val full = since == 0L || since > version
        val from = if (since > version) 0 else since
        val listed = rows.filter { (id, row) -> row.version > from || id in inConflict }
        return SyncResponse(
            version = version,
            full = full,
            stations = listed.values.mapNotNull { it.item },
            removed = (listed.filter { it.value.item == null }.keys + accountRemoved).toSortedSet().toList(),
            refused = refused
        )
    }
}
