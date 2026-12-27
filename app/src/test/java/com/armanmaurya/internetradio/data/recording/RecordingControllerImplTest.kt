package com.armanmaurya.internetradio.data.recording

import android.content.Context
import com.armanmaurya.internetradio.core.media.recorder.RecordingException
import com.armanmaurya.internetradio.core.media.recorder.RecordingException.ErrorCode
import com.armanmaurya.internetradio.core.media.recorder.RecordingRequest
import com.armanmaurya.internetradio.core.media.recorder.StreamRecorder
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toDomain
import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import com.armanmaurya.internetradio.domain.model.RecordingFailure
import com.armanmaurya.internetradio.domain.model.RecordingFailure.Reason
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingFolder
import com.armanmaurya.internetradio.domain.model.TrackMetadata
import com.armanmaurya.internetradio.domain.repository.CoverArtRepository
import com.armanmaurya.internetradio.domain.repository.RecordingRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RecordingControllerImplTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val station = StationEntity(stationUuid = "a", name = "Jazz", url = "http://a").toDomain()

    private val repository = object : RecordingRepository {
        override val recordingsChangedEvent = MutableSharedFlow<Unit>()
        override suspend fun getRecordingFolders(): List<RecordingFolder> = emptyList()
        override suspend fun getRecordingsForStation(stationName: String): List<RecordingFile> = emptyList()
        override fun notifyRecordingsChanged() {}
        override suspend fun deleteRecording(recording: RecordingFile) = false
        override suspend fun deleteRecordings(recordings: List<RecordingFile>) = false
        override suspend fun deleteRecordingFolders(stationNames: List<String>) = false
        override suspend fun updateRecordingNote(recording: RecordingFile, note: String?) {}
    }

    private val coverArt = object : CoverArtRepository {
        override suspend fun getTrackMetadata(trackName: String): TrackMetadata? = null
    }

    /** What the app tells the user when a recording ends with [error] after [bytesWritten]. */
    private fun failure(error: Exception, bytesWritten: Long): RecordingFailure = runBlocking {
        val recorder = object : StreamRecorder {
            override suspend fun record(request: RecordingRequest, listener: StreamRecorder.Listener) {
                if (bytesWritten > 0) listener.onProgress(1_000, bytesWritten)
                throw error
            }
        }
        val access = RecordingFolderAccess(context)
        val controller = RecordingControllerImpl(
            context, repository, recorder, coverArt, RecordingSidecarStore(context, access),
            RecordingArtworkStore(context, access), FakeSettingsRepository()
        )
        val failure = async(start = CoroutineStart.UNDISPATCHED) { controller.recordingFailedEvent.first() }
        controller.startRecordingStream(station)
        withTimeout(5_000) {
            controller.activeSessions.first { it.isEmpty() }
            failure.await()
        }
    }

    private fun failure(errorCode: ErrorCode, bytesWritten: Long = 0) = failure(RecordingException(errorCode, IOException()), bytesWritten)

    @Test
    fun `it always says why a recording ended by itself`() {
        assertEquals(RecordingFailure(station, Reason.FILE_DELETED), failure(ErrorCode.FILE_DELETED))
        assertEquals(RecordingFailure(station, Reason.CANT_SAVE), failure(ErrorCode.WRITE_FAILED))
        assertEquals(RecordingFailure(station, Reason.CANT_CONNECT), failure(ErrorCode.CONNECTION_FAILED))
        assertEquals(RecordingFailure(station, Reason.UNSUPPORTED), failure(ErrorCode.UNSUPPORTED_STREAM))
        assertEquals(RecordingFailure(station, Reason.CANT_CONNECT), failure(IllegalStateException(), bytesWritten = 0))
    }

    @Test
    fun `a station that could be recorded before isn't said to be unsupported`() {
        // It sends a web page now
        assertEquals(Reason.CANT_CONNECT, failure(ErrorCode.UNSUPPORTED_STREAM, bytesWritten = 1_000).reason)
    }
}
