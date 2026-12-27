package com.armanmaurya.internetradio.core.media.recorder.testutil

import org.junit.Assert.assertEquals
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Takes an OGG file apart. */
internal class OggFile(file: ByteArray) {
    class Page(val start: Int, val flags: Int, val granule: Long, val serial: Int, val sequence: Int, val table: List<Int>, val data: ByteArray) {
        val end get() = start + 27 + table.size + data.size
    }

    val pages = mutableListOf<Page>()
    val packets = mutableListOf<List<Byte>>()

    init {
        val buffer = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        var start = 0
        while (start + 27 <= file.size) {
            assertEquals("OggS", String(file, start, 4))
            val table = List(file[start + 26].toInt() and 0xFF) { file[start + 27 + it].toInt() and 0xFF }
            val data = start + 27 + table.size
            if (data + table.sum() > file.size) break
            pages += Page(
                start, file[start + 5].toInt(), buffer.getLong(start + 6), buffer.getInt(start + 14), buffer.getInt(start + 18),
                table, file.copyOfRange(data, data + table.sum())
            )
            start = data + table.sum()
        }
        var packet = emptyList<Byte>()
        for (page in pages) {
            if (page.flags and 1 == 0) packet = emptyList()
            var position = 0
            for (length in page.table) {
                packet = packet + page.data.asList().subList(position, position + length)
                position += length
                if (length < 255) {
                    packets += packet
                    packet = emptyList()
                }
            }
        }
    }
}

/**
 * A page with [packets], as a station would send it. With [isOpen] the last one, whose size has to be
 * a multiple of 255, goes on in the next page.
 */
internal fun oggPage(sequence: Int, vararg packets: ByteArray, flags: Int = 0, isOpen: Boolean = false): ByteArray {
    val lengths = packets.flatMap { packet -> List(packet.size / 255) { 255 } + packet.size % 255 }
    val table = (if (isOpen) lengths.dropLast(1) else lengths).map { it.toByte() }.toByteArray()
    val page = ByteBuffer.allocate(27 + table.size + packets.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
    page.put("OggS".toByteArray()).put(0).put(flags.toByte())
    page.putLong(0).putInt(1).putInt(sequence).putInt(0).put(table.size.toByte()).put(table)
    packets.forEach(page::put)
    var checksum = 0
    for (byte in page.array()) {
        checksum = checksum xor (byte.toInt() shl 24)
        repeat(8) { checksum = if (checksum < 0) (checksum shl 1) xor 0x04C11DB7 else checksum shl 1 }
    }
    return page.putInt(22, checksum).array()
}
