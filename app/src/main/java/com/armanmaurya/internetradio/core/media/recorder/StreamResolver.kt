package com.armanmaurya.internetradio.core.media.recorder

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import java.io.EOFException
import java.io.IOException

/** Connects to a station. Its address often only leads to a list that has the address of the stream. */
@OptIn(UnstableApi::class)
internal class StreamResolver(private val dataSourceFactory: DataSource.Factory) {

    /** The [dataSource] is open, and nothing has been read from it yet. */
    class ResolvedStream(@param:C.ContentType val contentType: Int, val dataSource: DataSource)

    fun resolve(url: String): ResolvedStream = resolve(url, MAX_LISTS)

    /** Only looks at what the station sends, as addresses and content types are often wrong. */
    private fun resolve(url: String, listsLeft: Int): ResolvedStream {
        val dataSource = dataSourceFactory.createDataSource()
        val addresses = try {
            dataSource.open(DataSpec(url, headers = HEADERS))
            val start = dataSource.peek(START_SIZE)
            if (start.isEmpty()) throw EOFException("There was no answer")
            if (!isText(start)) return ResolvedStream(C.CONTENT_TYPE_OTHER, dataSource)
            val text = dataSource.peek(MAX_LIST_SIZE).decodeToString().trimStart('\uFEFF', ' ', '\r', '\n')
            if (text.startsWith(M3U_HEADER) && text.contains("#EXT-X-")) return ResolvedStream(C.CONTENT_TYPE_HLS, dataSource)
            addressesIn(text, dataSource.url)
        } catch (e: IOException) {
            dataSource.close()
            throw e
        }
        dataSource.close()

        var error: IOException = ParserException.createForMalformedManifest("There is no audio at $url", null)
        if (listsLeft > 0) {
            for (address in addresses) {
                try {
                    return resolve(address, listsLeft - 1)
                } catch (e: IOException) {
                    error = e
                }
            }
        }
        throw error
    }

    /** Silence in MP3 looks like text too, except for the 0xFF that each frame starts with. Text never has that. */
    private fun isText(data: ByteArray): Boolean =
        data.none { it == 0xFF.toByte() || (it in 0..31 && it.toInt().toChar() !in "\t\n\r") }

    /** The addresses in a list that was found at [url]. */
    private fun addressesIn(text: String, url: String): List<String> {
        val pattern = when {
            text.contains("<MPD") -> throw ParserException.createForManifestWithUnsupportedFeature("It's a DASH stream", null)
            text.startsWith("<") -> XML_ADDRESS
            PLS_ADDRESS.containsMatchIn(text) -> PLS_ADDRESS
            text.startsWith(M3U_HEADER) -> LINE
            else -> ADDRESS
        }
        return pattern.findAll(text)
            .map { UriUtil.resolve(url, it.groupValues[1].replace("&amp;", "&")) }
            .take(MAX_ADDRESSES)
            .toList()
    }

    private companion object {
        /** So that it sends song titles, and doesn't wait for more requests. */
        val HEADERS = mapOf("Icy-MetaData" to "1", "Connection" to "close")

        /** More than the largest MP3 frame, which is 1441 bytes. */
        const val START_SIZE = 2048
        const val MAX_LIST_SIZE = 1024 * 1024
        const val MAX_LISTS = 3
        const val MAX_ADDRESSES = 3
        const val M3U_HEADER = "#EXTM3U"

        val PLS_ADDRESS = Regex("""^(?:File|Ref)\d+\s*=\s*(\S+)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
        /** Of ASX and XSPF. */
        val XML_ADDRESS = Regex("""<(?:ref\s+href\s*=|location>)\s*["']?([^\s"'<]+)""", RegexOption.IGNORE_CASE)
        val LINE = Regex("""^([^#\s]\S*)\s*$""", RegexOption.MULTILINE)
        val ADDRESS = Regex("""^(https?://\S+)\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    }
}
