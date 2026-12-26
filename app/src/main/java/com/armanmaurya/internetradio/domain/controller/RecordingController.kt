package com.armanmaurya.internetradio.domain.controller

import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFailure
import com.armanmaurya.internetradio.domain.model.RecordingSession
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface RecordingController {
    val activeSessions: StateFlow<Map<String, RecordingSession>>
    val recordingSavedEvent: SharedFlow<Unit>
    val recordingFailedEvent: SharedFlow<RecordingFailure>

    fun startRecording(station: RadioStation, fileNamePrefix: String = "")
    fun startRecordingStream(station: RadioStation, fileNamePrefix: String = ""): Boolean
    /** Goes on, in new files, with what was being recorded when Android closed the app. */
    fun resumeRecordings()
    fun stopRecording(uuid: String)
    fun stopAllRecordings()
}
