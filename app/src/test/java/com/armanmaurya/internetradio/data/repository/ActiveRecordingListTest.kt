package com.armanmaurya.internetradio.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.armanmaurya.internetradio.core.system.AudioRecordingFile
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toDomain
import com.armanmaurya.internetradio.data.recording.RecordingArtworkStore
import com.armanmaurya.internetradio.data.recording.RecordingDurationCache
import com.armanmaurya.internetradio.data.recording.RecordingFolderAccess
import com.armanmaurya.internetradio.data.recording.RecordingSidecarStore
import com.armanmaurya.internetradio.domain.controller.RecordingController
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFailure
import com.armanmaurya.internetradio.domain.model.RecordingFilePath
import com.armanmaurya.internetradio.domain.model.RecordingSession
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
class ActiveRecordingListTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val root = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "InternetRadio")
    private val station = StationEntity(stationUuid = "a", name = "Station", url = "http://a").toDomain()

    private val controller = object : RecordingController {
        override val activeSessions = MutableStateFlow<Map<String, RecordingSession>>(emptyMap())
        override val recordingSavedEvent = MutableSharedFlow<Unit>()
        override val recordingFailedEvent = MutableSharedFlow<RecordingFailure>()
        override fun startRecording(station: RadioStation, fileNamePrefix: String) {}
        override fun startRecordingStream(station: RadioStation, fileNamePrefix: String) = true
        override fun resumeRecordings() {}
        override fun stopRecording(uuid: String) {}
        override fun stopAllRecordings() {}
    }

    private val files = object : FileSystemFacade {
        override suspend fun deleteAudioRecording(fileUri: Uri) = File(fileUri.path!!).delete()
        override suspend fun deleteAudioRecordingFolder(folderName: String) = File(root, folderName).deleteRecursively()
        override suspend fun createAudioRecordingFile(folderName: String, fileName: String, mimeType: String): AudioRecordingFile? = null
        override suspend fun finishAudioRecordingFile(fileUri: Uri) {}
        override fun audioRecordingExists(fileUri: Uri) = true
        override suspend fun createBackupFile(dirUri: Uri, fileName: String): OutputStream? = null
        override suspend fun openOutputStream(fileUri: Uri): OutputStream? = null
        override suspend fun openInputStream(fileUri: Uri) = null
    }

    private val access = RecordingFolderAccess(context)
    private val repository = RecordingRepositoryImpl(
        context, files, RecordingSidecarStore(context, access), access, RecordingArtworkStore(context, access),
        RecordingDurationCache(context), { controller }
    )

    @Before
    fun setUp() {
        for ((name, time) in listOf("old.mp3" to 1_000_000L, "live.mp3" to 2_000_000L, "newer.mp3" to 3_000_000L)) {
            File(root, "Station").mkdirs()
            File(root, "Station/$name").apply { writeText("audio"); setLastModified(time) }
        }
        val session = RecordingSession(station, durationSeconds = MutableStateFlow(5L))
        session.file = RecordingFilePath("Station", "live.mp3")
        controller.activeSessions.value = mapOf("a" to session)
    }

    @Test
    fun `the file being recorded is marked and first, and a plain recording once it stops`() = runBlocking {
        val folder = repository.getRecordingFolders().single()
        assertTrue(folder.isRecording)
        assertEquals(listOf("live.mp3", "newer.mp3", "old.mp3"), folder.recordings.map { it.fileName })
        assertEquals(listOf(true, false, false), folder.recordings.map { it.isRecording })

        controller.activeSessions.value = emptyMap()
        val stopped = repository.getRecordingsForStation("Station")
        assertEquals(listOf("newer.mp3", "live.mp3", "old.mp3"), stopped.map { it.fileName })
        assertTrue(stopped.none { it.isRecording })
    }

    @Test
    fun `the file being recorded and its folder can't be deleted`() = runBlocking {
        assertFalse(repository.deleteRecordings(repository.getRecordingsForStation("Station")))
        assertEquals(listOf("live.mp3"), repository.getRecordingsForStation("Station").map { it.fileName })

        assertFalse(repository.deleteRecordingFolders(listOf("Station")))
        assertTrue(File(root, "Station/live.mp3").exists())

        controller.activeSessions.value = emptyMap()
        assertTrue(repository.deleteRecordingFolders(listOf("Station")))
        assertFalse(File(root, "Station/live.mp3").exists())
    }
}
