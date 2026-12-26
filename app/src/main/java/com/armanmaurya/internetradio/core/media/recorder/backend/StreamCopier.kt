package com.armanmaurya.internetradio.core.media.recorder.backend

import java.io.InputStream

/** Saves a station's audio so that it stays one good file, however often the connection drops. */
internal interface StreamCopier {
    /** How much audio is in the file, or null while the audio itself doesn't tell. */
    val positionMs: Long?

    /**
     * Copies [input] until it ends. [onWritten] gets the number of bytes each time some are saved.
     * Can be called again with a new connection, which may begin anywhere in the audio.
     */
    fun copy(input: InputStream, isActive: () -> Boolean, onWritten: (bytes: Int) -> Unit)
}
