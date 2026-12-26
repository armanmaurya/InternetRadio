package com.armanmaurya.internetradio.data.recording

import android.content.Context
import com.armanmaurya.internetradio.core.media.recorder.RecordingConfig
import com.armanmaurya.internetradio.core.media.recorder.StreamRecorder
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toDomain
import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingFolder
import com.armanmaurya.internetradio.domain.model.TrackMetadata
import com.armanmaurya.internetradio.domain.repository.CoverArtRepository
import com.armanmaurya.internetradio.domain.repository.RecordingRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Android can close the app while it is recording, for example when memory runs short. */
@RunWith(RobolectricTestRunner::class)
class RecordingResumeTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    /** Records until it is stopped. */
    private val recorder = object : StreamRecorder {
        override suspend fun record(
            config: RecordingConfig,
            onBytesWritten: (bytes: Long) -> Unit,
            onFileOpened: (stationFolderName: String, fileName: String) -> Unit,
            onTrackMetadata: (rawTrack: String, audioOffsetMs: Long) -> Unit,
            onAudioProgress: (audioDurationMs: Long) -> Unit,
            onReconnectingStateChanged: (Boolean) -> Unit
        ) = awaitCancellation()
    }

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

    /** The controller as it is each time the app starts. */
    private fun startApp(): RecordingControllerImpl {
        val access = RecordingFolderAccess(context)
        return RecordingControllerImpl(
            context, repository, recorder, coverArt, RecordingSidecarStore(context, access),
            RecordingArtworkStore(context, access), FakeSettingsRepository(), RunningRecordingsStore(context)
        )
    }

    private fun station(id: String, name: String) = StationEntity(stationUuid = id, name = name, url = "http://$id").toDomain()

    private fun RecordingControllerImpl.running() =
        activeSessions.value.values.map { it.station to it.fileNamePrefix }.toSet()

    private suspend fun RecordingControllerImpl.stop(id: String) {
        stopRecording(id)
        withTimeout(5_000) { activeSessions.first { id !in it } }
    }

    @Test
    fun `it goes on with what was being recorded, and only that`() = runBlocking {
        val jazz = station("a", "Jazz & \"Blues\" <24/7> 🎷")
        val news = station("b", "News")
        val rock = station("c", "Rock")
        val first = startApp()
        first.startRecordingStream(jazz, "Morning show")
        first.startRecordingStream(news)
        first.startRecordingStream(rock)
        first.stop("b")

        // Closed by Android: nothing gets to stop properly
        val second = startApp()
        second.resumeRecordings()
        assertEquals(setOf(jazz to "Morning show", rock to ""), second.running())

        second.stop("a")
        second.stop("c")
        val third = startApp()
        third.resumeRecordings()
        assertEquals(emptySet<Any>(), third.running())
    }
}
