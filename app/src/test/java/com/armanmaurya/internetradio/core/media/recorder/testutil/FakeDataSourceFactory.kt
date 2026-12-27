package com.armanmaurya.internetradio.core.media.recorder.testutil

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import java.io.IOException

/** Gives what [answer] says for each request, or an error 404 if that is null, without a network. */
internal class FakeDataSourceFactory(private val answer: (DataSpec) -> ByteArray?) : DataSource.Factory {
    /** The names of the files that were asked for. */
    val requests = mutableListOf<String>()
    private val sources = mutableListOf<Source>()

    /** Where a request for an address really ends up. */
    var redirect: (String) -> String = { it }

    val areAllClosed: Boolean get() = sources.all { it.isClosed }

    override fun createDataSource(): DataSource = Source().also { sources += it }

    private inner class Source : DataSource {
        private var source: FakeDataSource? = null
        var isClosed = false
            private set

        override val url: String get() = redirect(checkNotNull(source).url)

        override fun open(dataSpec: DataSpec) {
            requests += dataSpec.url.substringAfterLast("/")
            val data = answer(dataSpec) ?: throw DataSource.InvalidResponseCodeException(404)
            source = FakeDataSource(data).also { it.open(dataSpec) }
        }

        override fun responseHeader(name: String): String? = null
        override fun peek(length: Int): ByteArray = open().peek(length)
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = open().read(buffer, offset, length)
        override fun close() { isClosed = true }

        private fun open(): DataSource = source?.takeUnless { isClosed } ?: throw IOException("It isn't open")
    }
}
