package com.armanmaurya.internetradio.core.media.recorder.datasource

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException

/** Reads data from a station. It waits for the data, and throws an [IOException] when the connection is lost. */
@OptIn(UnstableApi::class)
internal interface DataSource : DataReader, Closeable {
    /** Where the data really comes from, as a station can point to another address. */
    val url: String

    /** It has to be closed after this, also if this fails. */
    fun open(dataSpec: DataSpec)

    /** What the station says about the data, or null if it doesn't say [name]. */
    fun responseHeader(name: String): String?

    /** The next [length] bytes, or fewer if there are no more. They stay there to be read. */
    fun peek(length: Int): ByteArray

    fun interface Factory {
        fun createDataSource(): DataSource
    }

    class InvalidResponseCodeException(val responseCode: Int) : IOException("The answer was $responseCode")
}

/** Everything that is left to read, unless that is more than [maxSize]. */
@OptIn(UnstableApi::class)
internal fun DataSource.readToEnd(maxSize: Int = Int.MAX_VALUE): ByteArray {
    val data = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val count = read(buffer, 0, buffer.size)
        if (count == C.RESULT_END_OF_INPUT) return data.toByteArray()
        if (count > maxSize - data.size()) throw IOException("More than $maxSize bytes")
        data.write(buffer, 0, count)
    }
}
