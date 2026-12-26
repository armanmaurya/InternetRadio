package com.armanmaurya.internetradio.core.media.recorder

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.core.utils.FormatUtils
import com.armanmaurya.internetradio.core.utils.FormatUtils.is24Hour
import com.armanmaurya.internetradio.domain.model.RecordingTimeFormat
import com.armanmaurya.internetradio.domain.model.Schedule
import java.io.Closeable
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

private fun String.sanitizeForFileName(): String =
    replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()

open class RecordingSink(
    private val fileSystemFacade: FileSystemFacade? = null,
    private val title: String,
    private val context: Context? = null,
    private val timeFormat: RecordingTimeFormat = RecordingTimeFormat.SYSTEM,
    fileNamePrefix: String = "",
    private val deletionCheckMs: Long = 10_000L
) : Closeable {

    val safeStationName: String = title.sanitizeForFileName()
    // Schedules saved before the input limit can have longer names
    private val safeFileNamePrefix: String = fileNamePrefix.sanitizeForFileName()
        .take(Schedule.MAX_NAME_LENGTH)
        .dropLastWhile { it.isHighSurrogate() }
        .trim()
    var outputStream: OutputStream? = null
        private set
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    var fileName: String? = null
        private set

    open suspend fun open(ext: String): OutputStream? {
        val ctx = context ?: return null
        val fs = fileSystemFacade ?: return null
        val safeTitle = safeStationName
        val timestamp = FormatUtils.getRecordingTimestamp(ctx, is24Hour = timeFormat.is24Hour(ctx))
        val wantedName = listOf(safeFileNamePrefix, safeTitle, timestamp)
            .filter { it.isNotEmpty() }
            .joinToString(" ") + ".$ext"
        val folderName = "InternetRadio/$safeTitle"
        val mimeType = when (ext) {
            "mp3" -> "audio/mpeg"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "flac" -> "audio/flac"
            else  -> "audio/mpeg"
        }

        val file = fs.createAudioRecordingFile(folderName, wantedName, mimeType) ?: return null
        uri = file.uri
        pfd = file.descriptor
        fileName = file.name
        // Some storage doesn't count names, and says 0 for every file
        val countsNames = linkCount(file.descriptor) > 0
        outputStream = SavingStream(FileOutputStream(file.descriptor.fileDescriptor), deletionCheckMs) {
            (countsNames && linkCount(file.descriptor) == 0L) || !fs.audioRecordingExists(file.uri)
        }
        return outputStream
    }

    /** Replaces bytes already written at [position], such as a length in the file's header. */
    open fun overwrite(position: Long, bytes: ByteArray) {
        try {
            pfd?.let { Os.pwrite(it.fileDescriptor, bytes, 0, bytes.size, position) }
        } catch (_: Exception) {
            // The audio is safe either way; adding to the file reports any real problem
        }
    }

    /** How many names the open file has on the storage: 0 once it is deleted, or -1 if unknown. */
    private fun linkCount(descriptor: ParcelFileDescriptor): Long = try {
        Os.fstat(descriptor.fileDescriptor).st_nlink
    } catch (_: Exception) {
        -1L
    }

    /** Closes the finished recording. It has had its real name all along. */
    suspend fun finishFile() {
        try { outputStream?.flush() } catch (_: Exception) {}
        close()
        uri?.let { target ->
            try { fileSystemFacade?.finishAudioRecordingFile(target) } catch (_: Exception) {}
        }
    }

    /** Removes the file, for when nothing was recorded. */
    suspend fun discardFile() {
        close()
        uri?.let { target ->
            try { fileSystemFacade?.deleteAudioRecording(target) } catch (_: Exception) {}
        }
    }

    override fun close() {
        try { outputStream?.close() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
    }
}

/**
 * Tells problems with saving apart from the stream dropping, which is worth reconnecting for.
 * Android lets an app go on writing to a file that was deleted, so that has to be looked for.
 */
internal class SavingStream(
    private val file: OutputStream,
    private val deletionCheckMs: Long,
    private val isDeleted: () -> Boolean
) : OutputStream() {
    private var lastCheck = System.nanoTime()

    override fun write(b: Int) = write(byteArrayOf(b.toByte()))

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (System.nanoTime() - lastCheck >= deletionCheckMs * 1_000_000) {
            lastCheck = System.nanoTime()
            if (isDeleted()) throw RecorderException.FileDeletedException()
        }
        try {
            file.write(b, off, len)
        } catch (e: IOException) {
            throw RecorderException.SinkWriteException(e.message.orEmpty(), e)
        }
    }

    override fun flush() = file.flush()

    override fun close() = file.close()
}
