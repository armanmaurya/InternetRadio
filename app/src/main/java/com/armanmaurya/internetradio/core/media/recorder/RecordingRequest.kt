package com.armanmaurya.internetradio.core.media.recorder

import com.armanmaurya.internetradio.domain.model.RecordingTimeFormat

/** What to record, and what to call it. */
class RecordingRequest(
    /** The address of the station, or of a list that leads to it. */
    val url: String,
    /** The name of the station, which its files and their folder get. */
    val title: String,
    /** What the names of the files start with. */
    val fileNamePrefix: String = "",
    val timeFormat: RecordingTimeFormat,
    /**
     * How long to go on trying while there is no audio, or a negative number for no limit. It's asked
     * for each time, as the user can change it while recording.
     */
    val maxRetryDurationMs: () -> Long
)
