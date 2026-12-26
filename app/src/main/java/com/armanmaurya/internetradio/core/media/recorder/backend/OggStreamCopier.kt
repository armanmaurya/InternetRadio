package com.armanmaurya.internetradio.core.media.recorder.backend

import kotlinx.coroutines.CoroutineScope
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.EmptyCoroutineContext

/** Saves an OGG stream, whose song titles are among the audio. */
internal class OggStreamCopier(
    private val output: OutputStream,
    private val onTitle: (String) -> Unit
) : StreamCopier {
    private val state = OggRemuxState()

    override val positionMs: Long get() = state.positionMs

    override fun copy(input: InputStream, isActive: () -> Boolean, onWritten: (bytes: Int) -> Unit) =
        OggRewriter.remuxStream(
            input, output, CoroutineScope(EmptyCoroutineContext), null, state, onTrackMetadata = onTitle, onBytesWritten = onWritten
        )
}
