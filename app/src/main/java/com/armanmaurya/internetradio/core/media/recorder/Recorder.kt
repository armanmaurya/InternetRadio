package com.armanmaurya.internetradio.core.media.recorder

import com.armanmaurya.internetradio.core.media.recorder.StreamResolver.ResolvedStream
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput

/** Gets the audio out of one kind of stream. */
internal interface Recorder {
    /**
     * Gives the audio of [stream] to [listener], until the station has ended for good.
     *
     * It throws an IOException when the connection is lost. Then it can be called again with a new
     * connection to the station, and goes on from there.
     */
    suspend fun record(stream: ResolvedStream, listener: AudioTrackOutput.Listener)
}
