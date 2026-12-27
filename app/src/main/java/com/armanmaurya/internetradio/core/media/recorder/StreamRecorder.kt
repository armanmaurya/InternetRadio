package com.armanmaurya.internetradio.core.media.recorder

/** Saves what a station sends, without encoding it again. */
interface StreamRecorder {

    /** Is told how a recording goes, from the thread that records. */
    interface Listener {
        /** The audio goes into this file from now on. It can also be one from before. */
        fun onFileOpened(folderName: String, fileName: String)

        /** A song starts at [positionMs] in the current file, or was already playing when the file began. */
        fun onTitleChanged(title: String, positionMs: Long)

        /** How much there is in all files together. */
        fun onProgress(durationMs: Long, bytesWritten: Long)

        /** Whether there is no audio at the moment, because the station can't be reached. */
        fun onIsReconnectingChanged(isReconnecting: Boolean)
    }

    /**
     * Records until it is cancelled or the station has ended for good, and throws a
     * [RecordingException] when it can't go on.
     */
    suspend fun record(request: RecordingRequest, listener: Listener)
}
