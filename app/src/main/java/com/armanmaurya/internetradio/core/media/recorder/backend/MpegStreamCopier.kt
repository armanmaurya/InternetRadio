package com.armanmaurya.internetradio.core.media.recorder.backend

import java.io.InputStream
import java.io.OutputStream

/** Saves an MP3, MP2 or AAC stream, or anything else that is only audio. */
internal class MpegStreamCopier(
    private val output: OutputStream,
    private val overwrite: (position: Long, bytes: ByteArray) -> Unit
) : StreamCopier {
    override val positionMs: Long? get() = null

    override fun copy(input: InputStream, isActive: () -> Boolean, onWritten: (bytes: Int) -> Unit) {
        val buffer = ByteArray(BUFFER_SIZE)
        while (isActive()) {
            val count = input.read(buffer)
            if (count == -1) return
            output.write(buffer, 0, count)
            onWritten(count)
        }
    }

    private companion object {
        const val BUFFER_SIZE = 8192
    }
}
