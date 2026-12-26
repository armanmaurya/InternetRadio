package com.armanmaurya.internetradio.core.system

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.OutputStream

/** A new recording; [name] is the name it really got, as Android may change the one asked for. */
class AudioRecordingFile(val uri: Uri, val descriptor: ParcelFileDescriptor, val name: String)

interface FileSystemFacade {
    suspend fun createBackupFile(dirUri: Uri, fileName: String): OutputStream?
    
    /** Creates a recording other apps can see right away, so a crash part-way can't hide it. */
    suspend fun createAudioRecordingFile(folderName: String, fileName: String, mimeType: String): AudioRecordingFile?

    /** Has Android read the finished recording's length and size. */
    suspend fun finishAudioRecordingFile(fileUri: Uri)

    /** False only when the file is certainly gone, such as when another app deleted it. */
    fun audioRecordingExists(fileUri: Uri): Boolean
    
    suspend fun deleteAudioRecording(fileUri: Uri): Boolean
    
    suspend fun deleteAudioRecordingFolder(folderName: String): Boolean
    
    suspend fun openOutputStream(fileUri: Uri): OutputStream?
    suspend fun openInputStream(fileUri: Uri): java.io.InputStream?
}
