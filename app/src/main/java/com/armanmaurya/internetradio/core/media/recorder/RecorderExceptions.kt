package com.armanmaurya.internetradio.core.media.recorder

import java.io.InputStream

sealed class RecorderException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class StreamConnectionException(url: String, cause: Throwable? = null) :
        RecorderException("Failed to connect to stream at: $url", cause)

    class StreamReadException(message: String, cause: Throwable? = null) :
        RecorderException("Stream read error: $message", cause)

    class UnsupportedFormatException(contentType: String?) :
        RecorderException("Unsupported stream content type: $contentType")

    class SinkWriteException(message: String, cause: Throwable? = null) :
        RecorderException("Storage sink write error: $message", cause)

    class FileDeletedException : RecorderException("The recording's file was deleted")

    /**
     * The station went over to audio that can't go in the same file, so it has to go on in a new one.
     * What was saved so far is fine. [rest] is the new audio from its start on, if it can still be read.
     */
    class AudioChangedException(change: String, val rest: InputStream? = null) :
        RecorderException("The station changed its audio: $change")

    class PlaylistParseException(message: String, cause: Throwable? = null) :
        RecorderException("HLS playlist parsing failed: $message", cause)
}
