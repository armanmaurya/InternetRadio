package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.OpenConflict
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.random.Random

/**
 * Phones make random changes, sync in random order and choose at random where they clash; in the end
 * every phone has the account's library.
 */
class StationSyncSimulationTest {

    private class Phone(val name: String) {
        val library = linkedMapOf<String, SyncItem>()
        var copy = mapOf<String, SyncItem?>()
        var since = 0L
        var started = false
        val refused = mutableMapOf<String, RefusedChange>()
        var conflicts = mapOf<String, OpenConflict>()

        val ordered get() = library.values.sortedWith(compareBy({ it.position }, { it.id }))

        fun write(item: SyncItem) {
            library[item.id] = library[item.id]?.copy(station = item.station, position = item.position) ?: item
        }

        fun sync(server: FakeSyncServer) {
            if (!started) {
                val account = server.sync(0, emptyList())
                val first = StationSyncRules.firstSync(library.values.toList(), account)
                first.libraryWrites.forEach(::write)
                first.libraryDeletes.forEach(library::remove)
                copy = first.copy
                conflicts = first.conflicts
                since = account.version
                started = true
            }
            repeat(20) {
                StationSyncRules.positionFixes(library.values.toList()).forEach { (id, position) ->
                    library[id] = library.getValue(id).copy(position = position)
                }
                conflicts = StationSyncRules.stillOpen(library.values, copy, conflicts)
                // Nothing is sent while the user has something to review.
                val batch = if (conflicts.isNotEmpty()) emptyList() else StationSyncRules.nextBatch(
                    StationSyncRules.changes(library.values.toList(), copy), refused.values, size = { 1 }
                )
                val response = server.sync(since, batch)
                val merge = StationSyncRules.merge(library.values.toList(), copy, batch, response, since, conflicts)
                merge.libraryWrites.forEach(::write)
                merge.libraryDeletes.forEach(library::remove)
                copy = if (merge.replaceCopy) merge.copy else copy + merge.copy
                conflicts = merge.conflicts
                since = response.version
                val refusals = StationSyncRules.refusals(batch, response)
                refusals.cleared.forEach(refused::remove)
                if (response.removed.isNotEmpty()) refused.values.removeAll { it.reason == "library_full" }
                refusals.refused.forEach { refused[it.id] = it }
                if (batch.isEmpty()) return
            }
            error("$name kept sending changes")
        }

        /** Syncs, and checks that nothing the user changed since the last time is lost. */
        fun syncAndCheck(server: FakeSyncServer) {
            val changed = library.values.filter { mine -> copy[mine.id]?.station?.name != mine.station.name }
            sync(server)
            changed.forEach { assertEquals("$name lost a change", it.station.name, library[it.id]?.station?.name) }
        }

        fun choose(random: Random) {
            val shown = StationSyncRules.describe(library.values.toList(), copy, conflicts, songs = emptyMap())
            val choices = shown.map { conflict ->
                val account = random.nextBoolean()
                ConflictChoice(conflict, if (account) StationField.entries.toSet() else emptySet(), remove = account)
            }
            val settled = StationSyncRules.resolve(library.values.toList(), copy, conflicts, choices)
            settled.writes.forEach(::write)
            settled.removes.forEach(library::remove)
            conflicts = settled.conflicts
            assertTrue(conflicts.isEmpty())
        }
    }

    private fun randomChange(phone: Phone, random: Random) {
        val stations = phone.ordered
        when (if (stations.isEmpty()) 0 else random.nextInt(4)) {
            0 -> {
                val id = UUID(random.nextLong(), random.nextLong()).toString()
                val position = Positions.between(stations.lastOrNull()?.position, null)
                phone.library[id] = SyncItem(id, SyncStation("New ${random.nextInt(100)}", SyncStream("http://$id")), position, 1L)
            }
            1 -> {
                val station = stations.random(random)
                phone.library[station.id] = station.copy(
                    station = station.station.copy(name = "${phone.name} ${random.nextInt(100)}")
                )
            }
            2 -> {
                if (stations.size < 2) return
                val station = stations.random(random)
                val order = (stations - station).toMutableList().apply { add(random.nextInt(size + 1), station) }
                // As the app does it. Two stations can have the same position until the next sync.
                Positions.reassign(order.map { it.id }, stations.associate { it.id to it.position }).forEach { (id, position) ->
                    phone.library[id] = phone.library.getValue(id).copy(position = position)
                }
            }
            else -> phone.library.remove(stations.random(random).id)
        }
    }

    @Test
    fun `phones end up with the same library`() {
        repeat(30) { seed ->
            val random = Random(seed)
            val server = FakeSyncServer()
            val phones = listOf(Phone("A"), Phone("B"), Phone("C"))
            repeat(5) { randomChange(phones[0], random) }
            repeat(60) {
                val phone = phones.random(random)
                repeat(random.nextInt(1, 4)) { randomChange(phone, random) }
                if (random.nextBoolean()) phone.syncAndCheck(server)
                if (random.nextInt(4) == 0) phone.choose(random)
            }
            repeat(3) { phones.forEach { it.syncAndCheck(server); it.choose(random); it.sync(server) } }

            phones.forEach { phone ->
                assertEquals("seed $seed, phone ${phone.name}", server.library, phone.ordered)
            }
        }
    }

    @Test
    fun `a full account refuses adds without blocking the rest, and they go through once there is room`() {
        val server = FakeSyncServer(maxStations = 2)
        val phone = Phone("A")
        repeat(3) { randomChange(phone, Random(it)) }
        phone.library.clear()
        val ids = (1..3).map { UUID(0, it.toLong()).toString() }
        ids.forEachIndexed { index, id ->
            phone.library[id] = SyncItem(id, SyncStation("S$index", SyncStream("http://$index")), Positions.spread(3)[index], 1L)
        }
        phone.sync(server)
        assertEquals(2, server.library.size)
        assertEquals(1, phone.refused.size)

        phone.library.remove(ids[0])
        phone.sync(server)
        phone.sync(server)
        assertTrue(phone.refused.isEmpty())
        assertEquals(phone.ordered, server.library)
    }
}
