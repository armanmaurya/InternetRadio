package com.armanmaurya.internetradio.core.media.recorder.testutil

import android.net.Uri
import android.os.ParcelFileDescriptor
import com.armanmaurya.internetradio.core.system.AudioRecordingFile
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import kotlinx.coroutines.yield
import java.io.File
import java.io.OutputStream

/** Real files in [folder], like Android's shared storage gives them. As there, nothing works in a coroutine that was cancelled. */
internal class FakeFileSystem(private val folder: File) : FileSystemFacade {
    var isWritable = true
    var canCreate = true
    var createError: Exception? = null
    @Volatile var isDeletedElsewhere = false
    val files = mutableListOf<File>()
    val descriptors = mutableListOf<ParcelFileDescriptor>()
    val finished = mutableListOf<File>()
    val folderNames = mutableListOf<String>()
    val mimeTypes = mutableListOf<String>()

    override suspend fun createAudioRecordingFile(folderName: String, fileName: String, mimeType: String): AudioRecordingFile? {
        yield()
        createError?.let { throw it }
        if (!canCreate) return null
        folderNames += folderName
        mimeTypes += mimeType
        // Android adds a number when the name is taken
        val name = fileName.substringBeforeLast(".") + " (${files.size + 1})." + fileName.substringAfterLast(".")
        val file = File(folder, name).also { it.createNewFile() }
        files += file
        val mode = if (isWritable) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY
        val descriptor = ParcelFileDescriptor.open(file, mode).also { descriptors += it }
        return AudioRecordingFile(Uri.fromFile(file), descriptor, name)
    }

    override suspend fun finishAudioRecordingFile(fileUri: Uri) {
        yield()
        finished += File(fileUri.path!!)
    }

    override fun audioRecordingExists(fileUri: Uri) = !isDeletedElsewhere
    override suspend fun deleteAudioRecording(fileUri: Uri): Boolean {
        yield()
        return File(fileUri.path!!).delete()
    }

    override suspend fun createBackupFile(dirUri: Uri, fileName: String): OutputStream? = null
    override suspend fun deleteAudioRecordingFolder(folderName: String) = false
    override suspend fun openOutputStream(fileUri: Uri): OutputStream? = null
    override suspend fun openInputStream(fileUri: Uri) = null
}
