package com.armanmaurya.internetradio.core.media.recorder.testutil

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec

/** Gives [data] without a network. */
internal class FakeDataSource(private val data: ByteArray, private val headers: Map<String, String> = emptyMap()) : DataSource {
    private var position = 0
    var isClosed = false
        private set
    var dataSpec: DataSpec? = null
        private set

    override val url: String get() = dataSpec?.url ?: "http://station/"
    override fun open(dataSpec: DataSpec) { this.dataSpec = dataSpec }
    override fun responseHeader(name: String) = headers.entries.find { it.key.equals(name, ignoreCase = true) }?.value
    override fun peek(length: Int) = data.copyOfRange(position, minOf(position + length, data.size))

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (position == data.size) return -1
        val count = minOf(length, data.size - position)
        data.copyInto(buffer, offset, position, position + count)
        position += count
        return count
    }

    override fun close() { isClosed = true }
}
