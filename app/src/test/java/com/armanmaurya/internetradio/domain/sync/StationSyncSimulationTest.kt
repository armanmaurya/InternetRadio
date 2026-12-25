package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.random.Random

/** Phones make random changes and sync in random order; in the end every phone has the account's library. */
class StationSyncSimulationTest {

    private class Phone(val name: String) {
        val library = linkedMapOf<String, SyncItem>()
        var copy = mapOf<String, SyncItem?>()
        var since = 0L
        var started = false
        val refused = mutableMapOf<String, RefusedChange>()

        val ordered get() = library.values.sortedWith(compareBy({ it.position }, { it.id }))

        fun write(item: SyncItem) {
            library[item.id] = library[item.id]?.copy(station = item.station, position = item.position) ?: item
        }

        fun sync(server: FakeSyncServer, choice: FirstSyncChoice = FirstSyncChoice.ADD) {
            if (!started) {
                val account = server.sync(0, emptyList())
                val first = StationSyncRules.firstSync(library.values.toList(), account, choice)
                first.libraryWrites.forEach(::write)
                first.libraryDeletes.forEach(library::remove)
                copy = first.copy
                since = first.since
                started = true
            }
            repeat(20) {
                StationSyncRules.positionFixes(library.values.toList()).forEach { (id, position) ->
                    library[id] = library.getValue(id).copy(position = position)
                }
                val batch = StationSyncRules.nextBatch(
                    StationSyncRules.changes(library.values.toList(), copy), refused.values, size = { 1 }
                )
                val response = server.sync(since, batch)
                val merge = StationSyncRules.merge(library.values.toList(), copy, batch, response, since)
                merge.libraryWrites.forEach(::write)
                merge.libraryDeletes.forEach(library::remove)
                copy = if (merge.replaceCopy) merge.copy else copy + merge.copy
                since = merge.since
                merge.clearRefused.forEach(refused::remove)
                if (merge.clearLibraryFull) refused.values.removeAll { it.reason == "library_full" }
                merge.refused.forEach { refused[it.id] = it }
                if (batch.isEmpty()) return
            }
            error("$name kept sending changes")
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
                val others = stations - station
                val at = random.nextInt(others.size + 1)
                val position = Positions.between(others.getOrNull(at - 1)?.position, others.getOrNull(at)?.position)
                phone.library[station.id] = station.copy(position = position)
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
                if (random.nextBoolean()) phone.sync(server)
            }
            repeat(2) { phones.forEach { it.sync(server) } }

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
