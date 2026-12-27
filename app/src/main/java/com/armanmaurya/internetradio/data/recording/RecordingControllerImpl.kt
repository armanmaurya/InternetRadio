package com.armanmaurya.internetradio.data.recording

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.armanmaurya.internetradio.core.media.recorder.RecordingException
import com.armanmaurya.internetradio.core.media.recorder.RecordingException.ErrorCode
import com.armanmaurya.internetradio.core.media.recorder.RecordingRequest
import com.armanmaurya.internetradio.core.media.recorder.StreamRecorder
import com.armanmaurya.internetradio.core.utils.TrackSanitizer
import com.armanmaurya.internetradio.domain.controller.RecordingController
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFailure
import com.armanmaurya.internetradio.domain.model.RecordingFilePath
import com.armanmaurya.internetradio.domain.model.RecordingSession
import com.armanmaurya.internetradio.domain.model.RecordingTrack
import com.armanmaurya.internetradio.domain.repository.CoverArtRepository
import com.armanmaurya.internetradio.domain.repository.RecordingRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import com.armanmaurya.internetradio.service.RecordingService
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class RecordingControllerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recordingRepository: RecordingRepository,
    private val streamRecorder: StreamRecorder,
    private val coverArtRepository: CoverArtRepository,
    private val sidecarStore: RecordingSidecarStore,
    private val artworkStore: RecordingArtworkStore,
    private val settingsRepository: SettingsRepository
) : RecordingController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _activeSessions = MutableStateFlow<Map<String, RecordingSession>>(emptyMap())
    override val activeSessions: StateFlow<Map<String, RecordingSession>> = _activeSessions.asStateFlow()

    private val _recordingSavedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val recordingSavedEvent: SharedFlow<Unit> = _recordingSavedEvent.asSharedFlow()

    private val _recordingFailedEvent = MutableSharedFlow<RecordingFailure>(extraBufferCapacity = 8)
    override val recordingFailedEvent: SharedFlow<RecordingFailure> = _recordingFailedEvent.asSharedFlow()

    override fun startRecording(station: RadioStation, fileNamePrefix: String) {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START
            putExtra("STATION_JSON", Gson().toJson(station))
            putExtra(RecordingService.EXTRA_FILE_NAME_PREFIX, fileNamePrefix)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    }

    override fun startRecordingStream(station: RadioStation, fileNamePrefix: String): Boolean {
        if (station.stationUuid in activeSessions.value) return false

        val durationSeconds = MutableStateFlow(0L)
        val isReconnecting = MutableStateFlow(false)
        val session = RecordingSession(
            station = station,
            durationSeconds = durationSeconds.asStateFlow(),
            isReconnecting = isReconnecting.asStateFlow(),
            fileNamePrefix = fileNamePrefix
        )
        _activeSessions.update { it + (station.stationUuid to session) }

        val listener = RecordingListener(session, durationSeconds, isReconnecting)
        activeJobs[station.stationUuid] = scope.launch {
            var isFileDeleted = false
            try {
                record(station, fileNamePrefix, listener)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "The recording of ${station.name} ended", e)
                val reason = when ((e as? RecordingException)?.errorCode) {
                    ErrorCode.FILE_DELETED -> RecordingFailure.Reason.FILE_DELETED
                    ErrorCode.WRITE_FAILED -> RecordingFailure.Reason.CANT_SAVE
                    // A station that could be recorded until now only has a problem, such as an error page
                    ErrorCode.UNSUPPORTED_STREAM if session.bytesWritten == 0L -> RecordingFailure.Reason.UNSUPPORTED
                    else -> RecordingFailure.Reason.CANT_CONNECT
                }
                if (reason == RecordingFailure.Reason.FILE_DELETED) {
                    isFileDeleted = true
                    listener.forgetFile()
                }
                _recordingFailedEvent.tryEmit(RecordingFailure(station, reason))
            } finally {
                onRecordingStopped(station.stationUuid, saved = session.bytesWritten > 0 && !isFileDeleted)
            }
        }
        return true
    }

    private suspend fun record(station: RadioStation, fileNamePrefix: String, listener: StreamRecorder.Listener) = coroutineScope {
        val preferences = settingsRepository.appPreferencesFlow
        val timeFormat = preferences.first().recordingTimeFormat
        var maxRetryDurationMs = preferences.first().maxRetryDuration
        val updates = launch { preferences.collect { maxRetryDurationMs = it.maxRetryDuration } }
        streamRecorder.record(RecordingRequest(station.urlResolved, station.name, fileNamePrefix, timeFormat) { maxRetryDurationMs }, listener)
        updates.cancel()
    }

    override fun stopRecording(uuid: String) {
        activeJobs.remove(uuid)?.cancel()
    }

    override fun stopAllRecordings() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
    }

    private fun onRecordingStopped(uuid: String, saved: Boolean) {
        activeJobs.remove(uuid)
        _activeSessions.update { it - uuid }
        if (saved) {
            _recordingSavedEvent.tryEmit(Unit)
        }
        recordingRepository.notifyRecordingsChanged()
    }

    /** Keeps what the app shows of one recording up to date, and saves its songs next to the file they are in. */
    private inner class RecordingListener(
        private val session: RecordingSession,
        private val durationSeconds: MutableStateFlow<Long>,
        private val isReconnecting: MutableStateFlow<Boolean>
    ) : StreamRecorder.Listener {
        /** The songs in each file. */
        private val tracks = mutableMapOf<RecordingFilePath, List<RecordingTrack>>()
        private var isArtworkRequested = false

        override fun onFileOpened(folderName: String, fileName: String) {
            session.file = RecordingFilePath(folderName, fileName)
            recordingRepository.notifyRecordingsChanged()
            if (isArtworkRequested) return
            isArtworkRequested = true
            scope.launch {
                if (artworkStore.saveStationArtwork(folderName, session.station)) recordingRepository.notifyRecordingsChanged()
            }
        }

        override fun onProgress(durationMs: Long, bytesWritten: Long) {
            session.bytesWritten = bytesWritten
            durationSeconds.value = durationMs / 1000L
        }

        override fun onIsReconnectingChanged(isReconnecting: Boolean) {
            this.isReconnecting.value = isReconnecting
        }

        override fun onTitleChanged(title: String, positionMs: Long) {
            val file = session.file ?: return
            val track = RecordingTrack(
                title = TrackSanitizer.sanitize(title),
                rawTitle = title,
                offsetMs = positionMs,
                timestampMs = System.currentTimeMillis()
            )
            if (track.title.isBlank() || !add(track, file)) return
            scope.launch {
                val details = withTimeoutOrNull(4000L.milliseconds) {
                    runCatching { coverArtRepository.getTrackMetadata(track.title) }.getOrNull()
                } ?: return@launch
                replace(track, file, track.copy(
                    title = details.trackName?.takeIf { it.isNotBlank() } ?: track.title,
                    artist = details.artistName?.takeIf { it.isNotBlank() },
                    coverArtUrl = details.coverArtUrl?.takeIf { it.isNotBlank() }
                ))
            }
        }

        /** For when the current file is gone, so that nothing is saved for it any more. */
        @Synchronized
        fun forgetFile() {
            val file = session.file ?: return
            tracks -= file
            sidecarStore.deleteSidecar(file.stationFolder, file.fileName)
        }

        /** False if [track] is the song that was playing already. */
        @Synchronized
        private fun add(track: RecordingTrack, file: RecordingFilePath): Boolean {
            val last = tracks[file]?.lastOrNull()
            if (last?.rawTitle == track.rawTitle || last?.title.equals(track.title, ignoreCase = true)) return false
            save(file, tracks[file].orEmpty() + track)
            return true
        }

        @Synchronized
        private fun replace(track: RecordingTrack, file: RecordingFilePath, newTrack: RecordingTrack) {
            val current = tracks[file] ?: return
            save(file, current.map { if (it === track) newTrack else it })
            recordingRepository.notifyRecordingsChanged()
        }

        private fun save(file: RecordingFilePath, newTracks: List<RecordingTrack>) {
            tracks[file] = newTracks
            sidecarStore.saveTracks(file.stationFolder, file.fileName, newTracks)
        }
    }

    private companion object {
        const val TAG = "RecordingController"
    }
}
