package com.armanmaurya.internetradio.domain.model

import android.net.Uri
import kotlinx.coroutines.flow.StateFlow
import java.io.File

data class RecordingFolder(
    val stationName: String,
    val recordings: List<RecordingFile>,
    val artworkUri: Uri? = null
) {
    val isRecording: Boolean get() = recordings.any { it.isRecording }
}

data class RecordingTrack(
    val title: String,
    val artist: String? = null,
    val rawTitle: String = title,
    val coverArtUrl: String? = null,
    val offsetMs: Long,
    val timestampMs: Long
)

data class RecordingFile(
    val fileName: String,
    val file: File,
    val uri: Uri,
    val lastModified: Long,
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val stationName: String = file.parentFile?.name ?: "",
    val tracks: List<RecordingTrack> = emptyList(),
    val note: String? = null,
    /** Set while this file is still being recorded; it can't be played or deleted until then. */
    val activeSession: RecordingSession? = null
) {
    val isRecording: Boolean get() = activeSession != null
}

data class RecordingSession(
    val station: RadioStation,
    val startTimeMs: Long = System.currentTimeMillis(),
    val durationSeconds: StateFlow<Long>,
    val isReconnecting: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false),
    @Volatile var bytesWritten: Long = 0L,
    val fileNamePrefix: String = ""
) {
    /** The file it saves to, or null until the stream has answered. */
    @Volatile var file: RecordingFilePath? = null
}

/** Where a recording is, inside Music/InternetRadio. */
data class RecordingFilePath(val stationFolder: String, val fileName: String)

/** A recording that ended although nobody stopped it. */
data class RecordingFailure(val station: RadioStation, val reason: Reason) {
    enum class Reason {
        /** The user deleted the file from another app, such as a file manager. */
        FILE_DELETED,
        /** Writing failed, for example because the storage is full. */
        CANT_SAVE,
        /** The station was gone for longer than the user wants to wait. */
        CANT_CONNECT,
        /** What the station sends isn't audio, or a kind that can't be recorded. */
        UNSUPPORTED
    }
}
