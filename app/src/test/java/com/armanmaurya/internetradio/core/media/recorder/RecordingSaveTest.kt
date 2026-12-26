package com.armanmaurya.internetradio.core.media.recorder

import android.net.Uri
import android.os.ParcelFileDescriptor
import com.armanmaurya.internetradio.core.media.recorder.backend.DirectStreamRecorder
import com.armanmaurya.internetradio.core.system.AudioRecordingFile
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

/** What happens to the file while recording and however it ends. */
@RunWith(RobolectricTestRunner::class)
class RecordingSaveTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** Sends [body] to whoever connects, then hangs up, like a stream that drops. */
    private val server = ServerSocket(0)
    @Volatile private var connections = 0
    @Volatile private var goesSilent = false
    private var body = "ID3".toByteArray() + ByteArray(100_000) { 0x55 }
    private val files = Files()

    init {
        thread(isDaemon = true) {
            try {
                while (true) server.accept().use { socket ->
                    connections++
                    val request = socket.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) Unit
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\nConnection: close\r\n\r\n".toByteArray())
                    try { out.write(body) } catch (_: IOException) {} // The recorder may hang up first.
                    while (goesSilent) Thread.sleep(50)
                }
            } catch (_: IOException) {
                // Closed by tearDown
            }
        }
    }

    @After
    fun tearDown() {
        goesSilent = false
        server.close()
    }

    private inner class Files : FileSystemFacade {
        var writable = true
        var deletedElsewhere = false
        var file: File? = null
        var finished = 0

        override suspend fun createAudioRecordingFile(folderName: String, fileName: String, mimeType: String): AudioRecordingFile {
            // Android may add a number when the name is taken.
            val name = fileName.replace(".mp3", " (1).mp3")
            val created = folder.newFile(name).also { file = it }
            val mode = if (writable) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY
            return AudioRecordingFile(Uri.fromFile(created), ParcelFileDescriptor.open(created, mode), name)
        }
        override suspend fun finishAudioRecordingFile(fileUri: Uri) { finished++ }
        override fun audioRecordingExists(fileUri: Uri) = !deletedElsewhere
        override suspend fun deleteAudioRecording(fileUri: Uri) = File(fileUri.path!!).delete()
        override suspend fun createBackupFile(dirUri: Uri, fileName: String): OutputStream? = null
        override suspend fun deleteAudioRecordingFolder(folderName: String) = false
        override suspend fun openOutputStream(fileUri: Uri): OutputStream? = null
        override suspend fun openInputStream(fileUri: Uri) = null
    }

    private fun record(onFileOpened: (String) -> Unit = {}, onBytes: () -> Unit = {}) = runBlocking {
        val sink = RecordingSink(files, "Station", RuntimeEnvironment.getApplication(), deletionCheckMs = 0)
        withTimeout(20_000) {
            DirectStreamRecorder(OkHttpClient(), onHlsDetected = null).record(
                config = RecordingConfig("http://127.0.0.1:${server.localPort}/stream", "Station", maxRetryDurationMs = 0),
                sink = sink,
                onBytesWritten = { onBytes() },
                onFileOpened = { _, name -> onFileOpened(name) }
            )
        }
    }

    @Test
    fun `the file has its real name from the start, and is there if the app dies part-way`() {
        var seenWhileRecording = 0L
        var name = ""
        record(onFileOpened = { name = it }, onBytes = { seenWhileRecording = files.file!!.length() })
        assertEquals(files.file!!.name, name)
        assertTrue(name, name.endsWith(" (1).mp3"))
        assertTrue(seenWhileRecording > 0)
        assertArrayEquals(body, files.file!!.readBytes())
        assertEquals(1, files.finished)
    }

    @Test
    fun `nothing is left behind when nothing was recorded`() {
        body = ByteArray(0)
        record()
        assertFalse(files.file!!.exists())
        assertEquals(0, files.finished)
    }

    @Test
    fun `it stops when the file is deleted from another app`() {
        assertThrows(RecorderException.FileDeletedException::class.java) {
            record(onBytes = { files.deletedElsewhere = true })
        }
        assertEquals(1, connections) // It didn't take this for a lost connection.
    }

    @Test
    fun `it stops when the file can't be written`() {
        files.writable = false
        assertThrows(RecorderException.SinkWriteException::class.java) { record() }
        assertEquals(1, connections)
    }

    @Test
    fun `stopping doesn't wait for a station that has gone silent`() = runBlocking {
        goesSilent = true
        val recorder = DefaultStreamRecorder(OkHttpClient(), files, RuntimeEnvironment.getApplication(), FakeSettingsRepository())
        val allThere = CompletableDeferred<Unit>()
        val recording = launch(Dispatchers.IO) {
            recorder.record(
                config = RecordingConfig("http://127.0.0.1:${server.localPort}/stream", "Station"),
                onBytesWritten = { if (files.file!!.length() >= body.size) allThere.complete(Unit) }
            )
        }
        withTimeout(10_000) { allThere.await() }
        delay(500) // Now it waits for more
        withTimeout(5_000) { recording.cancelAndJoin() }
        assertArrayEquals(body, files.file!!.readBytes())
        assertEquals(1, files.finished)
    }
}
