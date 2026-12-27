package com.armanmaurya.internetradio.core.media.recorder.datasource

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

/**
 * Takes out the song titles that most stations put between the audio, after every [interval] bytes.
 *
 * [upstream] is already open, as only the station's answer tells whether and where there are titles.
 */
@OptIn(UnstableApi::class)
internal class IcyDataSource(
    private val upstream: DataSource,
    private val interval: Int,
    private val onTitle: (String) -> Unit
) : DataSource by upstream {
    private var bytesUntilTitle = interval

    override fun open(dataSpec: DataSpec) = throw UnsupportedOperationException()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (bytesUntilTitle == 0) {
            readTitle()
            bytesUntilTitle = interval
        }
        val count = upstream.read(buffer, offset, minOf(length, bytesUntilTitle))
        if (count > 0) bytesUntilTitle -= count
        return count
    }

    private fun readTitle() {
        val size = readFully(1)?.let { (it[0].toInt() and 0xFF) * BLOCK_SIZE } ?: return
        val text = readFully(size) ?: return
        TITLE.find(decode(text))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let(onTitle)
    }

    /** Null if the stream ends before that. */
    private fun readFully(size: Int): ByteArray? {
        val data = ByteArray(size)
        var position = 0
        while (position < size) {
            val count = upstream.read(data, position, size - position)
            if (count == C.RESULT_END_OF_INPUT) return null
            position += count
        }
        return data
    }

    /** Most stations write UTF-8, and most others ISO 8859-1. */
    private fun decode(text: ByteArray): String =
        text.decodeToString().takeUnless { it.contains('\uFFFD') } ?: text.toString(Charsets.ISO_8859_1)

    private companion object {
        const val BLOCK_SIZE = 16

        /** A title can have quotes in it, so it only ends where the next part starts, or at the last quote. */
        val TITLE = Regex("StreamTitle='(.*?)(?:';|'\\u0000*$)", RegexOption.DOT_MATCHES_ALL)
    }
}
