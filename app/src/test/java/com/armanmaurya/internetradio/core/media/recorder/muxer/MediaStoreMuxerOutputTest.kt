package com.armanmaurya.internetradio.core.media.recorder.muxer

import com.armanmaurya.internetradio.core.media.recorder.muxer.MuxerException.ErrorCode
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeFileSystem
import com.armanmaurya.internetradio.domain.model.RecordingTimeFormat
import com.armanmaurya.internetradio.domain.model.Schedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class MediaStoreMuxerOutputTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val fileSystem by lazy { FakeFileSystem(folder.root) }

    private fun factory(title: String = "Station", prefix: String = "", deletionCheckMs: Long = 0) =
        MediaStoreMuxerOutput.Factory(
            fileSystem, RuntimeEnvironment.getApplication(), title, prefix, RecordingTimeFormat.SYSTEM, deletionCheckMs
        )

    private fun create(extension: String = "mp3") = runBlocking { factory().create(extension) }
    private fun errorOf(block: () -> Unit) = assertThrows(MuxerException::class.java) { block() }.errorCode

    @Test
    fun `the file has its real name from the start`() {
        val output = create()
        assertEquals("Station", output.folderName)
        assertEquals(fileSystem.files.single().name, output.fileName) // Android may add a number
        assertTrue(output.fileName, output.fileName.startsWith("Station ") && output.fileName.endsWith(" (1).mp3"))
        assertEquals("InternetRadio/Station", fileSystem.folderNames.single())
    }

    @Test
    fun `names get no characters a file can't have, and a prefix of a sensible length`() = runBlocking {
        val output = factory(title = "AC/DC: 24\"7", prefix = "News?".repeat(100)).create("ogg")
        assertEquals("AC_DC_ 24_7", output.folderName)
        val prefix = output.fileName.substringBefore(" AC_DC_ 24_7 ")
        assertEquals("News_".repeat(100).take(Schedule.MAX_NAME_LENGTH), prefix)
    }

    @Test
    fun `a prefix isn't cut in the middle of an emoji`() = runBlocking {
        val output = factory(prefix = "a" + "\uD83C\uDFB5".repeat(100)).create("ogg")
        val prefix = output.fileName.substringBefore(" Station ")
        assertEquals("a" + "\uD83C\uDFB5".repeat((Schedule.MAX_NAME_LENGTH - 1) / 2), prefix)
    }

    @Test
    fun `Android is told what kind of file it is`() {
        listOf("mp3", "aac", "ogg", "flac", "m4a").forEach { create(it) }
        assertEquals(listOf("audio/mpeg", "audio/aac", "audio/ogg", "audio/flac", "audio/mp4"), fileSystem.mimeTypes)
    }

    @Test
    fun `what is written can be changed later`() {
        val output = create()
        output.write("0123456789".toByteArray())
        output.overwrite(2, "ab".toByteArray())
        output.write("!".toByteArray())
        assertEquals(11L, output.size)
        runBlocking { output.finish() }
        assertEquals("01ab456789!", fileSystem.files.single().readText())
        assertEquals(fileSystem.files, fileSystem.finished)
        assertThrows("It's closed", IllegalStateException::class.java) { fileSystem.descriptors.single().fd }
    }

    @Test
    fun `the audio is there if the app dies part-way`() {
        val audio = ByteArray(100_000) { it.toByte() }
        create().write(audio)
        assertArrayEquals(audio, fileSystem.files.single().readBytes())
    }

    @Test
    fun `a file nothing useful got into is removed`() {
        val output = create()
        runBlocking { output.discard() }
        assertFalse(fileSystem.files.single().exists())
        assertEquals(0, fileSystem.finished.size)
    }

    @Test
    fun `it notices when the file is deleted from another app`() {
        val output = create()
        output.write(ByteArray(10))
        fileSystem.isDeletedElsewhere = true
        assertEquals(ErrorCode.FILE_DELETED, errorOf { output.write(ByteArray(10)) })
    }

    @Test
    fun `it only looks for that from time to time, as it takes long`() {
        val output = runBlocking { factory(deletionCheckMs = 60_000).create("mp3") }
        fileSystem.isDeletedElsewhere = true
        output.write(ByteArray(10))
        assertEquals(10L, output.size)
    }

    @Test
    fun `stopping while the file is created is no problem with the storage`() {
        var error: Throwable? = null
        runBlocking {
            launch(start = CoroutineStart.UNDISPATCHED) {
                cancel()
                error = runCatching { factory().create("mp3") }.exceptionOrNull()
            }
        }
        assertTrue("$error", error is CancellationException)
    }

    @Test
    fun `problems with the storage are reported`() {
        fileSystem.isWritable = false
        val output = create()
        assertEquals(ErrorCode.WRITE_FAILED, errorOf { output.write(ByteArray(100_000)) })
        fileSystem.canCreate = false
        assertEquals(ErrorCode.WRITE_FAILED, errorOf { create() })
        fileSystem.createError = IOException("No space left on device")
        assertEquals(ErrorCode.WRITE_FAILED, errorOf { create() })
    }
}
